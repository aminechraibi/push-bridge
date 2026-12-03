import { constantTimeEqual, hashSecret } from './crypto';
import { DeviceRow, PublishingTokenRow, PushBridgeStore } from '../storage/repositories';
import { ApiHttpError, Env } from '../types';

export function extractBearerToken(request: Request): string | null {
  const auth = request.headers.get('Authorization');
  if (!auth) return null;
  const match = /^Bearer\s+(.+)$/i.exec(auth.trim());
  return match?.[1]?.trim() || null;
}

export function getClientIp(request: Request): string {
  return (
    request.headers.get('CF-Connecting-IP') ??
    request.headers.get('X-Forwarded-For')?.split(',')[0]?.trim() ??
    'unknown'
  );
}

export function requireAdminAuth(request: Request, env: Env): void {
  const expected = env.ADMIN_TOKEN;
  if (!expected || expected.length < 16) {
    throw new ApiHttpError(503, 'ADMIN_NOT_CONFIGURED', 'Admin authentication is not configured');
  }
  const provided = extractBearerToken(request);
  if (!provided || !constantTimeEqual(provided, expected)) {
    throw new ApiHttpError(401, 'UNAUTHORIZED', 'Missing or invalid admin token');
  }
}

export async function requireManagementAuth(
  request: Request,
  env: Env,
  store: PushBridgeStore,
): Promise<DeviceRow> {
  const token = extractBearerToken(request);
  if (!token || token.startsWith('pb_')) {
    throw new ApiHttpError(401, 'UNAUTHORIZED', 'Missing or invalid management token');
  }
  const tokenHash = await hashSecret(token, env.TOKEN_PEPPER);
  const device = await store.findActiveDeviceByManagementHash(tokenHash);
  if (!device) {
    throw new ApiHttpError(401, 'UNAUTHORIZED', 'Invalid or revoked management token');
  }
  return device;
}

export async function requirePublishingAuth(params: {
  request: Request;
  url: URL;
  env: Env;
  store: PushBridgeStore;
  isGet: boolean;
}): Promise<{ tokenRow: PublishingTokenRow; device: DeviceRow }> {
  let rawToken: string | null = null;
  if (params.isGet) {
    rawToken = params.url.searchParams.get('token');
    if (!rawToken) {
      throw new ApiHttpError(401, 'UNAUTHORIZED', 'Query token is required for GET /v1/send');
    }
  } else {
    rawToken = extractBearerToken(params.request);
    if (!rawToken) {
      throw new ApiHttpError(401, 'UNAUTHORIZED', 'Missing publisher bearer token');
    }
  }

  if (!rawToken.startsWith('pb_')) {
    throw new ApiHttpError(401, 'UNAUTHORIZED', 'Invalid publisher token');
  }

  const tokenHash = await hashSecret(rawToken, params.env.TOKEN_PEPPER);
  const tokenRow = await params.store.findPublishingTokenByHash(tokenHash);
  if (!tokenRow || tokenRow.revoked_at !== null) {
    throw new ApiHttpError(401, 'UNAUTHORIZED', 'Invalid or revoked publisher token');
  }
  if (tokenRow.enabled !== 1) {
    throw new ApiHttpError(403, 'TOKEN_DISABLED', 'Publisher token is disabled');
  }
  if (tokenRow.expires_at && tokenRow.expires_at <= new Date().toISOString()) {
    throw new ApiHttpError(401, 'TOKEN_EXPIRED', 'Publisher token has expired');
  }
  if (params.isGet && tokenRow.allow_get !== 1) {
    throw new ApiHttpError(403, 'GET_DISABLED', 'GET /v1/send is not enabled for this token');
  }

  const device = await params.store.findDeviceById(tokenRow.device_id);
  if (!device) {
    throw new ApiHttpError(401, 'DEVICE_REVOKED', 'Bound device is no longer active');
  }

  const rateLimit = tokenRow.rate_per_minute ?? 60;
  const rateCheck = await params.store.consumeRateLimit(`pub:${tokenRow.id}`, rateLimit, 60);
  if (!rateCheck.allowed) {
    throw new ApiHttpError(
      429,
      'RATE_LIMITED',
      'Publisher token rate limit exceeded',
      rateCheck.retryAfterSeconds,
    );
  }

  return { tokenRow, device };
}
