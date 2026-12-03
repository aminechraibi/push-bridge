import {
  generatePairingCode,
  hashSecret,
  protectFcmToken,
  randomToken,
} from '../auth/crypto';
import { getClientIp, requireAdminAuth } from '../auth/middleware';
import { PushBridgeStore } from '../storage/repositories';
import { ApiHttpError, Env, jsonResponse } from '../types';
import { parseJsonBody } from '../validation/schemas';

export async function handleCreatePairingCode(
  request: Request,
  env: Env,
  store: PushBridgeStore,
): Promise<Response> {
  requireAdminAuth(request, env);
  const body = await parseJsonBody(request, 2048);
  const label = typeof body.name === 'string' && body.name.trim().length > 0
    ? body.name.trim().slice(0, 80)
    : 'Android Device';

  const code = generatePairingCode();
  const codeHash = await hashSecret(code, env.TOKEN_PEPPER);
  const now = new Date();
  const expiresAt = new Date(now.getTime() + 10 * 60 * 1000).toISOString();

  await store.createPairingCode({
    codeHash,
    label,
    expiresAt,
    createdAt: now.toISOString(),
  });

  return jsonResponse({ code, expires_at: expiresAt }, 201);
}

export async function handlePairDevice(
  request: Request,
  env: Env,
  store: PushBridgeStore,
): Promise<Response> {
  const ip = getClientIp(request);
  const rate = await store.consumeRateLimit(`pair:${ip}`, 10, 60);
  if (!rate.allowed) {
    throw new ApiHttpError(
      429,
      'RATE_LIMITED',
      'Too many pairing attempts; try again later',
      rate.retryAfterSeconds,
    );
  }

  const body = await parseJsonBody(request, 4096);
  const code = typeof body.code === 'string' ? body.code.trim() : '';
  const installationId = typeof body.installation_id === 'string' ? body.installation_id.trim() : '';
  const fcmToken = typeof body.fcm_token === 'string' ? body.fcm_token.trim() : '';
  const name = typeof body.name === 'string' ? body.name.trim() : '';

  if (!code || !installationId || !fcmToken || !name) {
    throw new ApiHttpError(
      400,
      'INVALID_PAIR_REQUEST',
      'code, installation_id, fcm_token, and name are required',
    );
  }
  if (name.length > 100 || installationId.length > 100 || fcmToken.length > 4096) {
    throw new ApiHttpError(400, 'INVALID_PAIR_REQUEST', 'Pairing field exceeds length limit');
  }

  const codeHash = await hashSecret(code, env.TOKEN_PEPPER);
  const deviceId = crypto.randomUUID();
  const managementToken = randomToken('mg_', 32);
  const managementTokenHash = await hashSecret(managementToken, env.TOKEN_PEPPER);
  const fcmProtected = await protectFcmToken(fcmToken, env.DEVICE_DATA_KEY);
  const nowIso = new Date().toISOString();

  const consumed = await store.consumePairingCodeAndCreateDevice({
    codeHash,
    nowIso,
    deviceId,
    installationId,
    name,
    fcmTokenProtected: fcmProtected,
    managementTokenHash,
  });

  if (!consumed) {
    throw new ApiHttpError(401, 'INVALID_PAIRING_CODE', 'Pairing code is invalid, expired, or already used');
  }

  return jsonResponse({ device_id: deviceId, management_token: managementToken }, 200);
}
