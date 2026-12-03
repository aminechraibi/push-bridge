import { sha256Hex, unprotectFcmToken } from '../auth/crypto';
import { requirePublishingAuth } from '../auth/middleware';
import { sendFcmDataMessage } from '../fcm/client';
import { parseServiceAccount, ServiceAccount } from '../fcm/oauth';
import { isAttachmentsEnabled, uploadFilesToR2 } from '../storage/r2';
import { PushBridgeStore } from '../storage/repositories';
import { ApiHttpError, Env, jsonResponse, PublishRequest } from '../types';
import {
  MAX_JSON_BYTES,
  ParsedFileUpload,
  parseGetSendParams,
  parseJsonBody,
  parseMultipartSend,
  validatePublishPayload,
} from '../validation/schemas';

export async function handleSend(params: {
  request: Request;
  url: URL;
  env: Env;
  store: PushBridgeStore;
  fetchFn?: typeof fetch;
}): Promise<Response> {
  const isGet = params.request.method === 'GET';
  const { tokenRow, device } = await requirePublishingAuth({
    request: params.request,
    url: params.url,
    env: params.env,
    store: params.store,
    isGet,
  });

  let rawFields: Record<string, unknown>;
  let files: ParsedFileUpload[] = [];

  if (isGet) {
    rawFields = parseGetSendParams(params.url);
  } else {
    const contentType = (params.request.headers.get('Content-Type') ?? '').toLowerCase();
    if (contentType.includes('multipart/form-data')) {
      const parsed = await parseMultipartSend(params.request, isAttachmentsEnabled(params.env));
      rawFields = parsed.rawFields;
      files = parsed.files;
    } else if (contentType.includes('application/json') || contentType === '') {
      rawFields = await parseJsonBody(params.request, MAX_JSON_BYTES);
    } else {
      throw new ApiHttpError(
        415,
        'UNSUPPORTED_MEDIA_TYPE',
        'Content-Type must be application/json or multipart/form-data',
      );
    }
  }

  const hasImageFile = files.some((f) => f.kind === 'image');
  const hasAttachmentFile = files.some((f) => f.kind === 'attachment');
  const payload: PublishRequest = validatePublishPayload(rawFields, {
    hasImageFile,
    hasAttachmentFile,
  });

  if (payload.device && payload.device !== device.id) {
    throw new ApiHttpError(403, 'DEVICE_MISMATCH', 'Token is not authorized for the specified device');
  }

  const headerIdem = params.request.headers.get('Idempotency-Key')?.trim();
  const idempotencyKey = headerIdem || payload.id || null;
  if (idempotencyKey && idempotencyKey.length > 128) {
    throw new ApiHttpError(400, 'INVALID_IDEMPOTENCY_KEY', 'Idempotency-Key exceeds 128 characters');
  }

  const canonicalPayloadStr = JSON.stringify(payload);
  const payloadHash = await sha256Hex(canonicalPayloadStr);

  if (idempotencyKey) {
    const existing = await params.store.findByIdempotencyKey(tokenRow.id, idempotencyKey);
    if (existing) {
      if (existing.payload_hash !== payloadHash) {
        throw new ApiHttpError(
          409,
          'IDEMPOTENCY_CONFLICT',
          'Idempotency key already used with a different payload',
        );
      }
      return jsonResponse({ id: existing.id, status: 'accepted' }, 202);
    }
  }

  const dailyLimit = Math.max(1, Number(params.env.DAILY_SEND_LIMIT ?? 500) || 500);
  const withinDailyCap = await params.store.consumeDailySendQuota(dailyLimit);
  if (!withinDailyCap) {
    throw new ApiHttpError(429, 'DAILY_QUOTA_EXCEEDED', 'Daily Worker send quota reached', 3600);
  }

  if (device.fcm_token_valid !== 1) {
    throw new ApiHttpError(410, 'DEVICE_UNREGISTERED', 'Device FCM registration is invalid; refresh on device');
  }

  let sa: ServiceAccount;
  try {
    sa = parseServiceAccount(params.env.FCM_SERVICE_ACCOUNT_JSON);
  } catch {
    throw new ApiHttpError(503, 'FCM_NOT_CONFIGURED', 'FCM service account is not configured');
  }

  const messageId = crypto.randomUUID();
  const nowMs = Date.now();
  const nowIso = new Date(nowMs).toISOString();
  const ttlSec = payload.ttl ?? 86400;
  const expiresAtIso = new Date(nowMs + Math.max(ttlSec, 60) * 1000).toISOString();

  await params.store.insertMessage({
    id: messageId,
    deviceId: device.id,
    publisherTokenId: tokenRow.id,
    idempotencyKey,
    payloadHash,
    payloadJson: canonicalPayloadStr,
    ttlSeconds: ttlSec,
    receivedAt: nowIso,
    expiresAt: expiresAtIso,
  });

  if (files.length > 0) {
    await uploadFilesToR2({
      env: params.env,
      store: params.store,
      deviceId: device.id,
      messageId,
      files,
      nowIso,
      expiresAtIso,
    });
  }

  const fcmToken = await unprotectFcmToken(device.fcm_token_protected, params.env.DEVICE_DATA_KEY);
  const outcome = await sendFcmDataMessage({
    serviceAccount: sa,
    fcmToken,
    messageId,
    payload,
    fetchFn: params.fetchFn,
  });

  if (outcome.ok) {
    await params.store.updateMessageFcmStatus({
      messageId,
      status: 'fcm_accepted',
      fcmError: null,
      nextRetryAt: null,
    });
    return jsonResponse({ id: messageId, status: 'accepted' }, 202);
  }

  if (outcome.unregistered) {
    await params.store.markFcmTokenInvalid(device.id, new Date().toISOString());
    await params.store.updateMessageFcmStatus({
      messageId,
      status: 'fcm_failed',
      fcmError: 'UNREGISTERED',
      nextRetryAt: null,
    });
    throw new ApiHttpError(410, 'DEVICE_UNREGISTERED', 'Target FCM token is unregistered');
  }

  if (outcome.transient) {
    const nextRetryAt = new Date(Date.now() + 30_000).toISOString();
    await params.store.updateMessageFcmStatus({
      messageId,
      status: 'fcm_failed',
      fcmError: outcome.errorCode,
      retryCount: 0,
      nextRetryAt,
    });
    throw new ApiHttpError(
      503,
      'FCM_TRANSIENT_FAILURE',
      'Transient push provider error; retry with the same Idempotency-Key',
      outcome.retryAfterSeconds,
    );
  }

  await params.store.updateMessageFcmStatus({
    messageId,
    status: 'fcm_failed',
    fcmError: outcome.errorCode,
    nextRetryAt: null,
  });
  throw new ApiHttpError(502, 'FCM_REJECTED', `Push provider rejected message (${outcome.errorCode})`);
}
