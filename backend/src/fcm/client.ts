import { PublishRequest } from '../types';
import { getFcmAccessToken, ServiceAccount } from './oauth';

const encoder = new TextEncoder();
export const FCM_TARGET_DATA_BYTES = 3000;

function truncateByCodePoints(input: string, maxUtf8Bytes: number): string {
  if (encoder.encode(input).byteLength <= maxUtf8Bytes) return input;
  const chars = Array.from(input);
  let out = '';
  for (const ch of chars) {
    const candidate = out + ch;
    if (encoder.encode(candidate + '…').byteLength > maxUtf8Bytes) {
      return out + '…';
    }
    out = candidate;
  }
  return out;
}

export function buildFcmDataMap(
  messageId: string,
  payload: PublishRequest,
): Record<string, string> {
  const data: Record<string, string> = {
    v: '1',
    id: messageId,
    title: truncateByCodePoints(payload.title, 450),
    channel: payload.channel ?? 'general',
    priority: payload.priority ?? 'normal',
  };

  if (payload.tag) {
    data.tag = truncateByCodePoints(payload.tag, 256);
  }
  if (payload.subtitle) {
    data.subtitle = truncateByCodePoints(payload.subtitle, 800);
  }

  const preview: Record<string, unknown> = {};
  if (payload.silent !== undefined) preview.silent = payload.silent;
  if (payload.visibility !== undefined) preview.visibility = payload.visibility;
  if (payload.progress !== undefined) preview.progress = payload.progress;
  if (payload.progress_max !== undefined) preview.progress_max = payload.progress_max;
  if (payload.indeterminate !== undefined) preview.indeterminate = payload.indeterminate;
  if (payload.group !== undefined) preview.group = truncateByCodePoints(payload.group, 128);
  if (payload.timeout !== undefined) preview.timeout = payload.timeout;
  if (payload.source !== undefined) preview.source = truncateByCodePoints(payload.source, 128);

  if (Object.keys(preview).length > 0) {
    const serialized = JSON.stringify(preview);
    const totalWithPreview = encoder.encode(JSON.stringify({ ...data, preview: serialized })).byteLength;
    if (totalWithPreview <= FCM_TARGET_DATA_BYTES) {
      data.preview = serialized;
    } else {
      // Drop optional preview source/group first to keep data safely below 3000 bytes
      delete preview.source;
      delete preview.group;
      const compact = JSON.stringify(preview);
      if (encoder.encode(JSON.stringify({ ...data, preview: compact })).byteLength <= FCM_TARGET_DATA_BYTES) {
        data.preview = compact;
      }
    }
  }

  // Final safety pass on subtitle if total exceeds target
  while (encoder.encode(JSON.stringify(data)).byteLength > FCM_TARGET_DATA_BYTES && data.subtitle) {
    const chars = Array.from(data.subtitle);
    if (chars.length <= 20) {
      delete data.subtitle;
      break;
    }
    data.subtitle = chars.slice(0, Math.floor(chars.length * 0.7)).join('') + '…';
  }

  return data;
}

export type FcmSendOutcome =
  | { ok: true; fcmMessageName: string }
  | {
      ok: false;
      transient: boolean;
      unregistered: boolean;
      statusCode: number;
      errorCode: string;
      retryAfterSeconds?: number;
    };

export async function sendFcmDataMessage(params: {
  serviceAccount: ServiceAccount;
  fcmToken: string;
  messageId: string;
  payload: PublishRequest;
  fetchFn?: typeof fetch;
}): Promise<FcmSendOutcome> {
  const fetchFn = params.fetchFn ?? fetch;
  const data = buildFcmDataMap(params.messageId, params.payload);
  const fcmPriority =
    params.payload.priority === 'urgent' && !params.payload.silent ? 'HIGH' : 'NORMAL';
  const ttlSec = params.payload.ttl ?? 86400;

  const body = JSON.stringify({
    message: {
      token: params.fcmToken,
      data,
      android: {
        priority: fcmPriority,
        ttl: `${ttlSec}s`,
      },
    },
  });

  const endpoint = `https://fcm.googleapis.com/v1/projects/${params.serviceAccount.project_id}/messages:send`;

  const attempt = async (forceRefresh: boolean): Promise<Response> => {
    const accessToken = await getFcmAccessToken(params.serviceAccount, fetchFn, forceRefresh);
    return fetchFn(endpoint, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': 'application/json; charset=utf-8',
      },
      body,
    });
  };

  try {
    let res = await attempt(false);
    if (res.status === 401) {
      res = await attempt(true);
    }

    if (res.ok) {
      const json = (await res.json()) as { name?: string };
      return { ok: true, fcmMessageName: json.name ?? '' };
    }

    const retryAfterHeader = res.headers.get('Retry-After');
    const retryAfterSeconds = retryAfterHeader ? Number(retryAfterHeader) : undefined;
    const raw = await res.text().catch(() => '');
    let fcmErrorCode = `HTTP_${res.status}`;
    try {
      const parsed = JSON.parse(raw) as {
        error?: { status?: string; details?: Array<{ errorCode?: string }> };
      };
      fcmErrorCode =
        parsed.error?.details?.find((d) => d.errorCode)?.errorCode ??
        parsed.error?.status ??
        fcmErrorCode;
    } catch {
      // Ignore parse failures on provider body
    }

    const unregistered = fcmErrorCode === 'UNREGISTERED';
    const transient = res.status === 429 || res.status >= 500;
    return {
      ok: false,
      transient,
      unregistered,
      statusCode: res.status,
      errorCode: fcmErrorCode,
      retryAfterSeconds: Number.isFinite(retryAfterSeconds) ? retryAfterSeconds : undefined,
    };
  } catch {
    return {
      ok: false,
      transient: true,
      unregistered: false,
      statusCode: 503,
      errorCode: 'NETWORK_ERROR',
    };
  }
}
