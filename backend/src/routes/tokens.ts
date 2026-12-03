import { hashSecret, maskToken, randomToken } from '../auth/crypto';
import { requireManagementAuth } from '../auth/middleware';
import { PushBridgeStore } from '../storage/repositories';
import { ApiHttpError, Env, jsonResponse } from '../types';
import { isValidIsoUtc, parseJsonBody } from '../validation/schemas';

export async function handleListTokens(
  request: Request,
  env: Env,
  store: PushBridgeStore,
): Promise<Response> {
  const device = await requireManagementAuth(request, env, store);
  const items = await store.listTokens(device.id);
  return jsonResponse({ items }, 200);
}

export async function handleCreateToken(
  request: Request,
  env: Env,
  store: PushBridgeStore,
): Promise<Response> {
  const device = await requireManagementAuth(request, env, store);
  const body = await parseJsonBody(request, 2048);

  for (const key of Object.keys(body)) {
    if (!['name', 'allow_get', 'expires_at', 'rate_per_minute'].includes(key)) {
      throw new ApiHttpError(400, 'UNKNOWN_FIELD', `Unknown field '${key}'`);
    }
  }

  const name = typeof body.name === 'string' ? body.name.trim() : '';
  if (!name || name.length > 80) {
    throw new ApiHttpError(400, 'INVALID_NAME', "'name' must be 1–80 chars");
  }

  let allowGet = false;
  if (body.allow_get !== undefined) {
    if (typeof body.allow_get !== 'boolean') {
      throw new ApiHttpError(400, 'INVALID_FIELD_TYPE', "'allow_get' must be a boolean");
    }
    allowGet = body.allow_get;
  }

  let expiresAt: string | null = null;
  if (body.expires_at !== undefined && body.expires_at !== null) {
    if (!isValidIsoUtc(body.expires_at)) {
      throw new ApiHttpError(400, 'INVALID_TIMESTAMP', "'expires_at' must be ISO 8601 UTC");
    }
    expiresAt = body.expires_at;
  }

  let ratePerMinute: number | null = null;
  if (body.rate_per_minute !== undefined && body.rate_per_minute !== null) {
    if (
      typeof body.rate_per_minute !== 'number' ||
      !Number.isInteger(body.rate_per_minute) ||
      body.rate_per_minute < 1 ||
      body.rate_per_minute > 600
    ) {
      throw new ApiHttpError(400, 'INVALID_RATE_LIMIT', "'rate_per_minute' must be 1–600");
    }
    ratePerMinute = body.rate_per_minute;
  }

  const rawToken = randomToken('pb_', 32);
  const tokenHash = await hashSecret(rawToken, env.TOKEN_PEPPER);
  const summary = await store.createPublishingToken({
    id: crypto.randomUUID(),
    deviceId: device.id,
    name,
    tokenHash,
    maskedToken: maskToken(rawToken),
    allowGet,
    expiresAt,
    ratePerMinute,
    nowIso: new Date().toISOString(),
  });

  return jsonResponse({ ...summary, token: rawToken }, 201);
}

export async function handlePatchToken(
  request: Request,
  env: Env,
  store: PushBridgeStore,
  tokenId: string,
): Promise<Response> {
  const device = await requireManagementAuth(request, env, store);
  const body = await parseJsonBody(request, 2048);

  for (const key of Object.keys(body)) {
    if (!['name', 'enabled', 'expires_at', 'allow_get', 'rate_per_minute'].includes(key)) {
      throw new ApiHttpError(400, 'UNKNOWN_FIELD', `Unknown field '${key}'`);
    }
  }

  let name: string | undefined;
  if (body.name !== undefined) {
    if (typeof body.name !== 'string' || body.name.trim().length === 0 || body.name.trim().length > 80) {
      throw new ApiHttpError(400, 'INVALID_NAME', "'name' must be 1–80 chars");
    }
    name = body.name.trim();
  }

  let enabled: boolean | undefined;
  if (body.enabled !== undefined) {
    if (typeof body.enabled !== 'boolean') {
      throw new ApiHttpError(400, 'INVALID_FIELD_TYPE', "'enabled' must be boolean");
    }
    enabled = body.enabled;
  }

  let allowGet: boolean | undefined;
  if (body.allow_get !== undefined) {
    if (typeof body.allow_get !== 'boolean') {
      throw new ApiHttpError(400, 'INVALID_FIELD_TYPE', "'allow_get' must be boolean");
    }
    allowGet = body.allow_get;
  }

  let expiresAt: string | null | undefined;
  if (body.expires_at !== undefined) {
    if (body.expires_at === null) {
      expiresAt = null;
    } else if (isValidIsoUtc(body.expires_at)) {
      expiresAt = body.expires_at;
    } else {
      throw new ApiHttpError(400, 'INVALID_TIMESTAMP', "'expires_at' must be ISO 8601 UTC or null");
    }
  }

  let ratePerMinute: number | null | undefined;
  if (body.rate_per_minute !== undefined) {
    if (body.rate_per_minute === null) {
      ratePerMinute = null;
    } else if (
      typeof body.rate_per_minute === 'number' &&
      Number.isInteger(body.rate_per_minute) &&
      body.rate_per_minute >= 1 &&
      body.rate_per_minute <= 600
    ) {
      ratePerMinute = body.rate_per_minute;
    } else {
      throw new ApiHttpError(400, 'INVALID_RATE_LIMIT', "'rate_per_minute' must be 1–600 or null");
    }
  }

  const updated = await store.patchPublishingToken({
    tokenId,
    deviceId: device.id,
    name,
    enabled,
    expiresAt,
    allowGet,
    ratePerMinute,
    nowIso: new Date().toISOString(),
  });

  if (!updated) {
    throw new ApiHttpError(404, 'TOKEN_NOT_FOUND', 'Publisher token not found');
  }
  return jsonResponse(updated, 200);
}

export async function handleDeleteToken(
  request: Request,
  env: Env,
  store: PushBridgeStore,
  tokenId: string,
): Promise<Response> {
  const device = await requireManagementAuth(request, env, store);
  const revoked = await store.revokePublishingToken(tokenId, device.id, new Date().toISOString());
  if (!revoked) {
    throw new ApiHttpError(404, 'TOKEN_NOT_FOUND', 'Publisher token not found');
  }
  return jsonResponse({ ok: true }, 200);
}
