import { requireManagementAuth } from '../auth/middleware';
import { verifyScopedFileToken } from '../storage/r2';
import { PushBridgeStore } from '../storage/repositories';
import { ApiHttpError, Env, SECURITY_HEADERS } from '../types';

export async function handleGetFile(
  request: Request,
  url: URL,
  env: Env,
  store: PushBridgeStore,
  fileId: string,
): Promise<Response> {
  const fileRow = await store.findFileById(fileId);
  if (!fileRow) {
    throw new ApiHttpError(404, 'FILE_NOT_FOUND', 'File not found');
  }
  if (fileRow.expires_at <= new Date().toISOString()) {
    throw new ApiHttpError(404, 'FILE_EXPIRED', 'File has expired');
  }

  const dlToken = url.searchParams.get('dl');
  if (dlToken) {
    const valid = await verifyScopedFileToken({
      fileId,
      tokenParam: dlToken,
      pepper: env.TOKEN_PEPPER,
    });
    if (!valid) {
      throw new ApiHttpError(401, 'INVALID_DOWNLOAD_TOKEN', 'Download token is invalid or expired');
    }
  } else {
    const device = await requireManagementAuth(request, env, store);
    if (fileRow.device_id !== device.id) {
      throw new ApiHttpError(403, 'FORBIDDEN', 'File does not belong to this device');
    }
  }

  if (!env.FILES) {
    throw new ApiHttpError(503, 'attachments_disabled', 'File storage is disabled on this Worker');
  }

  const object = await env.FILES.get(fileRow.object_key);
  if (!object) {
    throw new ApiHttpError(404, 'FILE_NOT_FOUND', 'Stored file object is missing');
  }

  const headers: Record<string, string> = {
    'Content-Type': fileRow.mime,
    'Content-Length': String(fileRow.bytes),
    ...SECURITY_HEADERS,
  };

  if (fileRow.kind !== 'image') {
    const safeName = (fileRow.name ?? 'attachment').replace(/[^a-zA-Z0-9._-]/g, '_');
    headers['Content-Disposition'] = `attachment; filename="${safeName}"`;
  }

  return new Response(object.body, { status: 200, headers });
}
