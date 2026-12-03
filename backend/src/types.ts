export interface Env {
  DB: D1Database;
  FILES?: R2Bucket;
  FCM_PROJECT_ID?: string;
  ATTACHMENTS_ENABLED?: string;
  DAILY_SEND_LIMIT?: string;
  RETENTION_DAYS?: string;
  MAX_MESSAGES_PER_DEVICE?: string;
  FCM_SERVICE_ACCOUNT_JSON?: string;
  ADMIN_TOKEN?: string;
  TOKEN_PEPPER?: string;
  DEVICE_DATA_KEY?: string;
}

export type Priority = 'low' | 'normal' | 'high' | 'urgent';
export type Visibility = 'public' | 'private' | 'secret';
export type ActionType = 'open_url' | 'copy' | 'acknowledge' | 'dismiss';
export type DeliveryState =
  | 'accepted'
  | 'fcm_accepted'
  | 'fcm_failed'
  | 'received'
  | 'opened'
  | 'acknowledged';

export type ReceiptEventType = 'received' | 'opened' | 'acknowledged';

export interface NotificationAction {
  id: string;
  label: string;
  type: ActionType;
  value?: string;
}

export interface PublishRequest {
  title: string;
  subtitle?: string;
  message?: string;
  image?: string;
  icon?: string;
  url?: string;
  priority?: Priority;
  channel?: string;
  category?: string;
  source?: string;
  sound?: string;
  vibration?: boolean;
  color?: string;
  silent?: boolean;
  persistent?: boolean;
  timestamp?: string;
  ttl?: number;
  tag?: string;
  group?: string;
  progress?: number;
  progress_max?: number;
  indeterminate?: boolean;
  timeout?: number;
  visibility?: Visibility;
  attachment?: string;
  actions?: NotificationAction[];
  device?: string;
  metadata?: Record<string, unknown>;
  id?: string;
}

export interface FileDescriptor {
  id: string;
  kind: 'image' | 'attachment';
  name: string | null;
  mime: string;
  bytes: number;
  expires_at: string;
}

export interface MessageRecord {
  id: string;
  device_id: string;
  received_at: string;
  status: DeliveryState;
  payload: PublishRequest;
  files: FileDescriptor[];
}

export interface TokenSummary {
  id: string;
  name: string;
  masked_token: string;
  enabled: boolean;
  allow_get: boolean;
  expires_at: string | null;
  rate_per_minute: number | null;
}

export interface TokenCreated extends TokenSummary {
  token: string;
}

export class ApiHttpError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
    public readonly retryAfterSeconds?: number,
  ) {
    super(message);
  }
}

export const DELIVERY_STATE_RANK: Record<DeliveryState, number> = {
  accepted: 0,
  fcm_accepted: 1,
  fcm_failed: 1,
  received: 2,
  opened: 3,
  acknowledged: 4,
};

export const SECURITY_HEADERS: Record<string, string> = {
  'Cache-Control': 'no-store',
  'Referrer-Policy': 'no-referrer',
  'X-Content-Type-Options': 'nosniff',
};

export function jsonResponse(
  body: unknown,
  status = 200,
  extraHeaders: Record<string, string> = {},
): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      ...SECURITY_HEADERS,
      ...extraHeaders,
    },
  });
}

export function errorResponse(
  err: ApiHttpError | Error,
  requestId: string,
): Response {
  if (err instanceof ApiHttpError) {
    const headers: Record<string, string> = {};
    if (err.retryAfterSeconds !== undefined) {
      headers['Retry-After'] = String(Math.max(1, Math.ceil(err.retryAfterSeconds)));
    }
    return jsonResponse(
      {
        error: { code: err.code, message: err.message },
        request_id: requestId,
      },
      err.status,
      headers,
    );
  }

  return jsonResponse(
    {
      error: { code: 'INTERNAL_ERROR', message: 'Internal server error' },
      request_id: requestId,
    },
    500,
  );
}
