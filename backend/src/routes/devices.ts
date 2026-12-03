import { protectFcmToken } from '../auth/crypto';
import { requireManagementAuth } from '../auth/middleware';
import { PushBridgeStore } from '../storage/repositories';
import { ApiHttpError, Env, jsonResponse } from '../types';
import { parseJsonBody } from '../validation/schemas';

export async function handlePatchDeviceMe(
  request: Request,
  env: Env,
  store: PushBridgeStore,
): Promise<Response> {
  const device = await requireManagementAuth(request, env, store);
  const body = await parseJsonBody(request, 8192);

  for (const key of Object.keys(body)) {
    if (key !== 'fcm_token' && key !== 'name') {
      throw new ApiHttpError(400, 'UNKNOWN_FIELD', `Unknown field '${key}'`);
    }
  }

  let name: string | undefined;
  let fcmTokenProtected: string | undefined;

  if (body.name !== undefined) {
    if (typeof body.name !== 'string' || body.name.trim().length === 0 || body.name.trim().length > 100) {
      throw new ApiHttpError(400, 'INVALID_NAME', "'name' must be 1–100 chars");
    }
    name = body.name.trim();
  }

  if (body.fcm_token !== undefined) {
    if (typeof body.fcm_token !== 'string' || body.fcm_token.trim().length === 0 || body.fcm_token.length > 4096) {
      throw new ApiHttpError(400, 'INVALID_FCM_TOKEN', "'fcm_token' must be a valid non-empty token");
    }
    fcmTokenProtected = await protectFcmToken(body.fcm_token.trim(), env.DEVICE_DATA_KEY);
  }

  if (name === undefined && fcmTokenProtected === undefined) {
    throw new ApiHttpError(400, 'EMPTY_PATCH', 'Provide fcm_token and/or name');
  }

  await store.updateDevice({
    deviceId: device.id,
    name,
    fcmTokenProtected,
    nowIso: new Date().toISOString(),
  });

  return jsonResponse({ ok: true }, 200);
}

export async function handleDeleteDeviceMe(
  request: Request,
  env: Env,
  store: PushBridgeStore,
): Promise<Response> {
  const device = await requireManagementAuth(request, env, store);
  await store.revokeDeviceAndTokens(device.id, new Date().toISOString());
  return jsonResponse({ ok: true }, 200);
}
