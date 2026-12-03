import { unprotectFcmToken } from '../auth/crypto';
import { sendFcmDataMessage } from '../fcm/client';
import { parseServiceAccount } from '../fcm/oauth';
import { PushBridgeStore } from '../storage/repositories';
import { Env, PublishRequest } from '../types';

export async function runScheduledMaintenance(
  env: Env,
  fetchFn: typeof fetch = fetch,
): Promise<{ retried: number; prunedMessages: number; prunedFiles: number }> {
  const store = new PushBridgeStore(env.DB);
  const now = new Date();
  const nowIso = now.toISOString();
  let retried = 0;

  // 1. Bounded FCM retry for transient failures
  if (env.FCM_SERVICE_ACCOUNT_JSON) {
    let sa;
    try {
      sa = parseServiceAccount(env.FCM_SERVICE_ACCOUNT_JSON);
    } catch {
      sa = null;
    }
    if (sa) {
      const due = await store.findDueRetryMessages(nowIso, 10);
      for (const msg of due) {
        const leaseUntil = new Date(Date.now() + 60_000).toISOString();
        const leased = await store.leaseMessage(msg.id, nowIso, leaseUntil);
        if (!leased) continue;

        const device = await store.findDeviceById(msg.device_id);
        if (!device || device.fcm_token_valid !== 1) {
          await store.updateMessageFcmStatus({
            messageId: msg.id,
            status: 'fcm_failed',
            fcmError: 'DEVICE_UNAVAILABLE',
            nextRetryAt: null,
          });
          continue;
        }

        const fcmToken = await unprotectFcmToken(device.fcm_token_protected, env.DEVICE_DATA_KEY);
        const payload = JSON.parse(msg.payload_json) as PublishRequest;
        const outcome = await sendFcmDataMessage({
          serviceAccount: sa,
          fcmToken,
          messageId: msg.id,
          payload,
          fetchFn,
        });
        retried++;

        if (outcome.ok) {
          await store.updateMessageFcmStatus({
            messageId: msg.id,
            status: 'fcm_accepted',
            fcmError: null,
            nextRetryAt: null,
          });
        } else if (outcome.unregistered) {
          await store.markFcmTokenInvalid(device.id, new Date().toISOString());
          await store.updateMessageFcmStatus({
            messageId: msg.id,
            status: 'fcm_failed',
            fcmError: 'UNREGISTERED',
            nextRetryAt: null,
          });
        } else if (outcome.transient && msg.retry_count + 1 < 5) {
          const baseDelaySec = outcome.retryAfterSeconds ?? Math.pow(2, msg.retry_count + 1) * 30;
          const jitterSec = Math.floor(Math.random() * 15);
          const nextRetry = new Date(Date.now() + (baseDelaySec + jitterSec) * 1000).toISOString();
          await store.updateMessageFcmStatus({
            messageId: msg.id,
            status: 'fcm_failed',
            fcmError: outcome.errorCode,
            retryCount: msg.retry_count + 1,
            nextRetryAt: nextRetry,
          });
        } else {
          await store.updateMessageFcmStatus({
            messageId: msg.id,
            status: 'fcm_failed',
            fcmError: outcome.errorCode,
            retryCount: msg.retry_count + 1,
            nextRetryAt: null,
          });
        }
      }
    }
  }

  // 2. Cleanup expired R2 objects & file rows
  let prunedFiles = 0;
  const expiredFiles = await store.listExpiredFiles(nowIso, 50);
  if (expiredFiles.length > 0) {
    if (env.FILES) {
      for (const f of expiredFiles) {
        await env.FILES.delete(f.object_key).catch(() => undefined);
      }
    }
    await store.deleteFileRows(expiredFiles.map((f) => f.id));
    prunedFiles = expiredFiles.length;
  }

  // 3. Prune expired message history (default 30 days)
  const retentionDays = Math.max(1, Number(env.RETENTION_DAYS ?? 30) || 30);
  const cutoffIso = new Date(Date.now() - retentionDays * 86_400_000).toISOString();
  const prunedMessages = await store.pruneExpiredMessages(cutoffIso, 200);

  // 4. Prune old rate limit windows
  await store.pruneOldRateWindows(Math.floor(Date.now() / 1000));

  return { retried, prunedMessages, prunedFiles };
}
