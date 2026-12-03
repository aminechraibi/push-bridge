import { hashSecret, constantTimeEqual } from '../auth/crypto';
import { ApiHttpError, Env } from '../types';
import { ParsedFileUpload } from '../validation/schemas';
import { FileRow, PushBridgeStore } from './repositories';

export function isAttachmentsEnabled(env: Env): boolean {
  return env.ATTACHMENTS_ENABLED === 'true' && env.FILES !== undefined;
}

export async function uploadFilesToR2(params: {
  env: Env;
  store: PushBridgeStore;
  deviceId: string;
  messageId: string;
  files: ParsedFileUpload[];
  nowIso: string;
  expiresAtIso: string;
}): Promise<FileRow[]> {
  if (params.files.length === 0) return [];
  const bucket = params.env.FILES;
  if (!bucket || params.env.ATTACHMENTS_ENABLED !== 'true') {
    throw new ApiHttpError(
      503,
      'attachments_disabled',
      'File uploads are disabled on this Worker; provide HTTPS URLs instead',
    );
  }

  const uploadedKeys: string[] = [];
  const rows: FileRow[] = [];

  try {
    for (const f of params.files) {
      const fileId = crypto.randomUUID();
      const objectKey = `devices/${params.deviceId}/messages/${params.messageId}/${fileId}`;
      await bucket.put(objectKey, f.bytes, {
        httpMetadata: { contentType: f.mime },
        customMetadata: {
          device_id: params.deviceId,
          message_id: params.messageId,
          kind: f.kind,
        },
      });
      uploadedKeys.push(objectKey);
      const row: FileRow = {
        id: fileId,
        message_id: params.messageId,
        device_id: params.deviceId,
        kind: f.kind,
        object_key: objectKey,
        name: f.name,
        mime: f.mime,
        bytes: f.bytes.byteLength,
        expires_at: params.expiresAtIso,
        created_at: params.nowIso,
      };
      await params.store.insertFileRecord(row);
      rows.push(row);
    }
    return rows;
  } catch (err) {
    // Cleanup partial R2 objects on failure
    for (const key of uploadedKeys) {
      await bucket.delete(key).catch(() => undefined);
    }
    throw err;
  }
}

export async function verifyScopedFileToken(params: {
  fileId: string;
  tokenParam: string;
  pepper?: string;
}): Promise<boolean> {
  // Format: <expEpochSec>.<hmacHex>
  const parts = params.tokenParam.split('.');
  if (parts.length !== 2) return false;
  const expSec = Number(parts[0]);
  if (!Number.isFinite(expSec) || expSec < Math.floor(Date.now() / 1000)) return false;
  const expected = await hashSecret(`file:${params.fileId}:${expSec}`, params.pepper);
  return constantTimeEqual(expected, parts[1]!);
}
