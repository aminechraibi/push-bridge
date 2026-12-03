import {
  ApiHttpError,
  DELIVERY_STATE_RANK,
  DeliveryState,
  FileDescriptor,
  MessageRecord,
  PublishRequest,
  ReceiptEventType,
  TokenSummary,
} from '../types';

export interface DeviceRow {
  id: string;
  installation_id: string;
  name: string;
  fcm_token_protected: string;
  fcm_token_valid: number;
  management_token_hash: string;
  status: string;
  created_at: string;
  updated_at: string;
  revoked_at: string | null;
}

export interface PublishingTokenRow {
  id: string;
  device_id: string;
  name: string;
  token_hash: string;
  masked_token: string;
  allow_get: number;
  enabled: number;
  expires_at: string | null;
  rate_per_minute: number | null;
  created_at: string;
  updated_at: string;
  revoked_at: string | null;
}

export interface MessageRow {
  id: string;
  device_id: string;
  publisher_token_id: string | null;
  idempotency_key: string | null;
  payload_hash: string | null;
  payload_json: string;
  status: string;
  fcm_error: string | null;
  retry_count: number;
  next_retry_at: string | null;
  lease_until: string | null;
  ttl_seconds: number;
  received_at: string;
  expires_at: string;
  received_event_at: string | null;
  opened_event_at: string | null;
  acknowledged_event_at: string | null;
}

export interface FileRow {
  id: string;
  message_id: string;
  device_id: string;
  kind: 'image' | 'attachment';
  object_key: string;
  name: string | null;
  mime: string;
  bytes: number;
  expires_at: string;
  created_at: string;
}

export function toTokenSummary(row: PublishingTokenRow): TokenSummary {
  return {
    id: row.id,
    name: row.name,
    masked_token: row.masked_token,
    enabled: row.enabled === 1,
    allow_get: row.allow_get === 1,
    expires_at: row.expires_at,
    rate_per_minute: row.rate_per_minute,
  };
}

export function toFileDescriptor(row: FileRow): FileDescriptor {
  return {
    id: row.id,
    kind: row.kind,
    name: row.name,
    mime: row.mime,
    bytes: row.bytes,
    expires_at: row.expires_at,
  };
}

export class PushBridgeStore {
  constructor(private readonly db: D1Database) {}

  async createPairingCode(params: {
    codeHash: string;
    label: string;
    expiresAt: string;
    createdAt: string;
  }): Promise<void> {
    await this.db
      .prepare(
        `INSERT INTO pairing_codes (code_hash, label, expires_at, created_at)
         VALUES (?1, ?2, ?3, ?4)`,
      )
      .bind(params.codeHash, params.label, params.expiresAt, params.createdAt)
      .run();
  }

  /**
   * Atomically consumes a single-use pairing code and inserts the new device.
   */
  async consumePairingCodeAndCreateDevice(params: {
    codeHash: string;
    nowIso: string;
    deviceId: string;
    installationId: string;
    name: string;
    fcmTokenProtected: string;
    managementTokenHash: string;
  }): Promise<boolean> {
    const res = await this.db
      .prepare(
        `UPDATE pairing_codes
         SET consumed_at = ?1, consumed_device_id = ?2
         WHERE code_hash = ?3
           AND consumed_at IS NULL
           AND expires_at > ?1`,
      )
      .bind(params.nowIso, params.deviceId, params.codeHash)
      .run();

    const changes = res.meta?.changes ?? 0;
    if (changes !== 1) {
      return false;
    }

    await this.db
      .prepare(
        `INSERT INTO devices (
           id, installation_id, name, fcm_token_protected, fcm_token_valid,
           management_token_hash, status, created_at, updated_at
         ) VALUES (?1, ?2, ?3, ?4, 1, ?5, 'active', ?6, ?6)`,
      )
      .bind(
        params.deviceId,
        params.installationId,
        params.name,
        params.fcmTokenProtected,
        params.managementTokenHash,
        params.nowIso,
      )
      .run();

    return true;
  }

  async findActiveDeviceByManagementHash(mgmtHash: string): Promise<DeviceRow | null> {
    return this.db
      .prepare(`SELECT * FROM devices WHERE management_token_hash = ?1 AND status = 'active' LIMIT 1`)
      .bind(mgmtHash)
      .first<DeviceRow>();
  }

  async findDeviceById(deviceId: string): Promise<DeviceRow | null> {
    return this.db
      .prepare(`SELECT * FROM devices WHERE id = ?1 AND status = 'active' LIMIT 1`)
      .bind(deviceId)
      .first<DeviceRow>();
  }

  async updateDevice(params: {
    deviceId: string;
    name?: string;
    fcmTokenProtected?: string;
    nowIso: string;
  }): Promise<void> {
    if (params.name !== undefined && params.fcmTokenProtected !== undefined) {
      await this.db
        .prepare(
          `UPDATE devices
           SET name = ?1, fcm_token_protected = ?2, fcm_token_valid = 1, updated_at = ?3
           WHERE id = ?4 AND status = 'active'`,
        )
        .bind(params.name, params.fcmTokenProtected, params.nowIso, params.deviceId)
        .run();
    } else if (params.name !== undefined) {
      await this.db
        .prepare(`UPDATE devices SET name = ?1, updated_at = ?2 WHERE id = ?3 AND status = 'active'`)
        .bind(params.name, params.nowIso, params.deviceId)
        .run();
    } else if (params.fcmTokenProtected !== undefined) {
      await this.db
        .prepare(
          `UPDATE devices
           SET fcm_token_protected = ?1, fcm_token_valid = 1, updated_at = ?2
           WHERE id = ?3 AND status = 'active'`,
        )
        .bind(params.fcmTokenProtected, params.nowIso, params.deviceId)
        .run();
    }
  }

  async markFcmTokenInvalid(deviceId: string, nowIso: string): Promise<void> {
    await this.db
      .prepare(`UPDATE devices SET fcm_token_valid = 0, updated_at = ?1 WHERE id = ?2`)
      .bind(nowIso, deviceId)
      .run();
  }

  async revokeDeviceAndTokens(deviceId: string, nowIso: string): Promise<void> {
    await this.db.batch([
      this.db
        .prepare(`UPDATE devices SET status = 'revoked', revoked_at = ?1, updated_at = ?1 WHERE id = ?2`)
        .bind(nowIso, deviceId),
      this.db
        .prepare(
          `UPDATE publishing_tokens
           SET enabled = 0, revoked_at = ?1, updated_at = ?1
           WHERE device_id = ?2 AND revoked_at IS NULL`,
        )
        .bind(nowIso, deviceId),
    ]);
  }

  async listTokens(deviceId: string): Promise<TokenSummary[]> {
    const res = await this.db
      .prepare(
        `SELECT * FROM publishing_tokens
         WHERE device_id = ?1 AND revoked_at IS NULL
         ORDER BY created_at DESC`,
      )
      .bind(deviceId)
      .all<PublishingTokenRow>();
    return (res.results ?? []).map(toTokenSummary);
  }

  async createPublishingToken(params: {
    id: string;
    deviceId: string;
    name: string;
    tokenHash: string;
    maskedToken: string;
    allowGet: boolean;
    expiresAt: string | null;
    ratePerMinute: number | null;
    nowIso: string;
  }): Promise<TokenSummary> {
    await this.db
      .prepare(
        `INSERT INTO publishing_tokens (
           id, device_id, name, token_hash, masked_token, allow_get, enabled,
           expires_at, rate_per_minute, created_at, updated_at
         ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, 1, ?7, ?8, ?9, ?9)`,
      )
      .bind(
        params.id,
        params.deviceId,
        params.name,
        params.tokenHash,
        params.maskedToken,
        params.allowGet ? 1 : 0,
        params.expiresAt,
        params.ratePerMinute,
        params.nowIso,
      )
      .run();
    const row = await this.findTokenByIdForDevice(params.id, params.deviceId);
    if (!row) throw new ApiHttpError(500, 'TOKEN_CREATE_FAILED', 'Failed to read created token');
    return toTokenSummary(row);
  }

  async findTokenByIdForDevice(tokenId: string, deviceId: string): Promise<PublishingTokenRow | null> {
    return this.db
      .prepare(
        `SELECT * FROM publishing_tokens
         WHERE id = ?1 AND device_id = ?2 AND revoked_at IS NULL
         LIMIT 1`,
      )
      .bind(tokenId, deviceId)
      .first<PublishingTokenRow>();
  }

  async findPublishingTokenByHash(tokenHash: string): Promise<PublishingTokenRow | null> {
    return this.db
      .prepare(`SELECT * FROM publishing_tokens WHERE token_hash = ?1 LIMIT 1`)
      .bind(tokenHash)
      .first<PublishingTokenRow>();
  }

  async patchPublishingToken(params: {
    tokenId: string;
    deviceId: string;
    name?: string;
    enabled?: boolean;
    expiresAt?: string | null;
    allowGet?: boolean;
    ratePerMinute?: number | null;
    nowIso: string;
  }): Promise<TokenSummary | null> {
    const existing = await this.findTokenByIdForDevice(params.tokenId, params.deviceId);
    if (!existing) return null;

    const nextName = params.name ?? existing.name;
    const nextEnabled = params.enabled !== undefined ? (params.enabled ? 1 : 0) : existing.enabled;
    const nextExpires = params.expiresAt !== undefined ? params.expiresAt : existing.expires_at;
    const nextAllowGet =
      params.allowGet !== undefined ? (params.allowGet ? 1 : 0) : existing.allow_get;
    const nextRate =
      params.ratePerMinute !== undefined ? params.ratePerMinute : existing.rate_per_minute;

    await this.db
      .prepare(
        `UPDATE publishing_tokens
         SET name = ?1, enabled = ?2, expires_at = ?3, allow_get = ?4, rate_per_minute = ?5, updated_at = ?6
         WHERE id = ?7 AND device_id = ?8 AND revoked_at IS NULL`,
      )
      .bind(
        nextName,
        nextEnabled,
        nextExpires,
        nextAllowGet,
        nextRate,
        params.nowIso,
        params.tokenId,
        params.deviceId,
      )
      .run();

    const updated = await this.findTokenByIdForDevice(params.tokenId, params.deviceId);
    return updated ? toTokenSummary(updated) : null;
  }

  async revokePublishingToken(tokenId: string, deviceId: string, nowIso: string): Promise<boolean> {
    const res = await this.db
      .prepare(
        `UPDATE publishing_tokens
         SET enabled = 0, revoked_at = ?1, updated_at = ?1
         WHERE id = ?2 AND device_id = ?3 AND revoked_at IS NULL`,
      )
      .bind(nowIso, tokenId, deviceId)
      .run();
    return (res.meta?.changes ?? 0) === 1;
  }

  /**
   * Fixed-window rate limiter using atomic D1 upsert.
   */
  async consumeRateLimit(
    bucketKey: string,
    limit: number,
    windowSeconds = 60,
  ): Promise<{ allowed: boolean; retryAfterSeconds: number }> {
    const nowSec = Math.floor(Date.now() / 1000);
    const windowReset = nowSec - (nowSec % windowSeconds) + windowSeconds;
    const scopedKey = `${bucketKey}:${windowReset}`;

    await this.db
      .prepare(
        `INSERT INTO rate_windows (bucket_key, count, window_reset_epoch)
         VALUES (?1, 1, ?2)
         ON CONFLICT(bucket_key) DO UPDATE SET count = count + 1`,
      )
      .bind(scopedKey, windowReset)
      .run();

    const row = await this.db
      .prepare(`SELECT count FROM rate_windows WHERE bucket_key = ?1`)
      .bind(scopedKey)
      .first<{ count: number }>();

    const count = row?.count ?? 1;
    const retryAfter = Math.max(1, windowReset - nowSec);
    return { allowed: count <= limit, retryAfterSeconds: retryAfter };
  }

  async consumeDailySendQuota(dailyLimit: number): Promise<boolean> {
    const dayUtc = new Date().toISOString().slice(0, 10);
    await this.db
      .prepare(
        `INSERT INTO daily_counters (day_utc, count) VALUES (?1, 1)
         ON CONFLICT(day_utc) DO UPDATE SET count = count + 1`,
      )
      .bind(dayUtc)
      .run();
    const row = await this.db
      .prepare(`SELECT count FROM daily_counters WHERE day_utc = ?1`)
      .bind(dayUtc)
      .first<{ count: number }>();
    return (row?.count ?? 1) <= dailyLimit;
  }

  async findByIdempotencyKey(
    publisherTokenId: string,
    idempotencyKey: string,
  ): Promise<MessageRow | null> {
    return this.db
      .prepare(
        `SELECT * FROM messages
         WHERE publisher_token_id = ?1 AND idempotency_key = ?2
         LIMIT 1`,
      )
      .bind(publisherTokenId, idempotencyKey)
      .first<MessageRow>();
  }

  async insertMessage(params: {
    id: string;
    deviceId: string;
    publisherTokenId: string;
    idempotencyKey: string | null;
    payloadHash: string;
    payloadJson: string;
    ttlSeconds: number;
    receivedAt: string;
    expiresAt: string;
  }): Promise<void> {
    await this.db
      .prepare(
        `INSERT INTO messages (
           id, device_id, publisher_token_id, idempotency_key, payload_hash,
           payload_json, status, ttl_seconds, received_at, expires_at
         ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, 'accepted', ?7, ?8, ?9)`,
      )
      .bind(
        params.id,
        params.deviceId,
        params.publisherTokenId,
        params.idempotencyKey,
        params.payloadHash,
        params.payloadJson,
        params.ttlSeconds,
        params.receivedAt,
        params.expiresAt,
      )
      .run();
  }

  async updateMessageFcmStatus(params: {
    messageId: string;
    status: DeliveryState;
    fcmError?: string | null;
    retryCount?: number;
    nextRetryAt?: string | null;
  }): Promise<void> {
    await this.db
      .prepare(
        `UPDATE messages
         SET status = CASE
           WHEN status IN ('received', 'opened', 'acknowledged') THEN status
           ELSE ?1
         END,
         fcm_error = ?2,
         retry_count = COALESCE(?3, retry_count),
         next_retry_at = ?4,
         lease_until = NULL
         WHERE id = ?5`,
      )
      .bind(
        params.status,
        params.fcmError ?? null,
        params.retryCount ?? null,
        params.nextRetryAt ?? null,
        params.messageId,
      )
      .run();
  }

  async insertFileRecord(row: FileRow): Promise<void> {
    await this.db
      .prepare(
        `INSERT INTO files (id, message_id, device_id, kind, object_key, name, mime, bytes, expires_at, created_at)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10)`,
      )
      .bind(
        row.id,
        row.message_id,
        row.device_id,
        row.kind,
        row.object_key,
        row.name,
        row.mime,
        row.bytes,
        row.expires_at,
        row.created_at,
      )
      .run();
  }

  async getMessageRecord(messageId: string, deviceId: string): Promise<MessageRecord | null> {
    const row = await this.db
      .prepare(`SELECT * FROM messages WHERE id = ?1 AND device_id = ?2 LIMIT 1`)
      .bind(messageId, deviceId)
      .first<MessageRow>();
    if (!row) return null;
    const filesRes = await this.db
      .prepare(`SELECT * FROM files WHERE message_id = ?1`)
      .bind(messageId)
      .all<FileRow>();
    return {
      id: row.id,
      device_id: row.device_id,
      received_at: row.received_at,
      status: row.status as DeliveryState,
      payload: JSON.parse(row.payload_json) as PublishRequest,
      files: (filesRes.results ?? []).map(toFileDescriptor),
    };
  }

  async listMessagePages(params: {
    deviceId: string;
    limit: number;
    cursor?: string | null;
  }): Promise<{ items: MessageRecord[]; next_cursor: string | null }> {
    const safeLimit = Math.min(Math.max(params.limit, 1), 100);
    let cursorTime: string | null = null;
    let cursorId: string | null = null;
    if (params.cursor) {
      try {
        const decoded = JSON.parse(atob(params.cursor)) as { t?: string; id?: string };
        if (decoded.t && decoded.id) {
          cursorTime = decoded.t;
          cursorId = decoded.id;
        }
      } catch {
        throw new ApiHttpError(400, 'INVALID_CURSOR', 'Malformed pagination cursor');
      }
    }

    const query =
      cursorTime && cursorId
        ? this.db
            .prepare(
              `SELECT * FROM messages
               WHERE device_id = ?1 AND (received_at < ?2 OR (received_at = ?2 AND id < ?3))
               ORDER BY received_at DESC, id DESC
               LIMIT ?4`,
            )
            .bind(params.deviceId, cursorTime, cursorId, safeLimit + 1)
        : this.db
            .prepare(
              `SELECT * FROM messages
               WHERE device_id = ?1
               ORDER BY received_at DESC, id DESC
               LIMIT ?2`,
            )
            .bind(params.deviceId, safeLimit + 1);

    const res = await query.all<MessageRow>();
    const rows = res.results ?? [];
    const hasMore = rows.length > safeLimit;
    const pageRows = hasMore ? rows.slice(0, safeLimit) : rows;

    const items: MessageRecord[] = [];
    for (const row of pageRows) {
      const filesRes = await this.db
        .prepare(`SELECT * FROM files WHERE message_id = ?1`)
        .bind(row.id)
        .all<FileRow>();
      items.push({
        id: row.id,
        device_id: row.device_id,
        received_at: row.received_at,
        status: row.status as DeliveryState,
        payload: JSON.parse(row.payload_json) as PublishRequest,
        files: (filesRes.results ?? []).map(toFileDescriptor),
      });
    }

    const last = pageRows[pageRows.length - 1];
    const nextCursor =
      hasMore && last ? btoa(JSON.stringify({ t: last.received_at, id: last.id })) : null;

    return { items, next_cursor: nextCursor };
  }

  async recordMessageEvent(params: {
    deviceId: string;
    messageId: string;
    eventId: string;
    eventType: ReceiptEventType;
    occurredAt: string;
    nowIso: string;
  }): Promise<boolean> {
    const msg = await this.db
      .prepare(`SELECT * FROM messages WHERE id = ?1 AND device_id = ?2 LIMIT 1`)
      .bind(params.messageId, params.deviceId)
      .first<MessageRow>();
    if (!msg) return false;

    await this.db
      .prepare(
        `INSERT OR IGNORE INTO message_events (device_id, event_id, message_id, event_type, occurred_at, created_at)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6)`,
      )
      .bind(
        params.deviceId,
        params.eventId,
        params.messageId,
        params.eventType,
        params.occurredAt,
        params.nowIso,
      )
      .run();

    const currentRank = DELIVERY_STATE_RANK[msg.status as DeliveryState] ?? 0;
    const nextRank = DELIVERY_STATE_RANK[params.eventType];
    const nextStatus = nextRank > currentRank ? params.eventType : msg.status;

    const recAt =
      params.eventType === 'received' && !msg.received_event_at
        ? params.occurredAt
        : msg.received_event_at;
    const openAt =
      params.eventType === 'opened' && !msg.opened_event_at
        ? params.occurredAt
        : msg.opened_event_at;
    const ackAt =
      params.eventType === 'acknowledged' && !msg.acknowledged_event_at
        ? params.occurredAt
        : msg.acknowledged_event_at;

    await this.db
      .prepare(
        `UPDATE messages
         SET status = ?1, received_event_at = ?2, opened_event_at = ?3, acknowledged_event_at = ?4
         WHERE id = ?5`,
      )
      .bind(nextStatus, recAt, openAt, ackAt, params.messageId)
      .run();

    return true;
  }

  async findFileById(fileId: string): Promise<FileRow | null> {
    return this.db
      .prepare(`SELECT * FROM files WHERE id = ?1 LIMIT 1`)
      .bind(fileId)
      .first<FileRow>();
  }

  async findDueRetryMessages(nowIso: string, limit = 10): Promise<MessageRow[]> {
    const res = await this.db
      .prepare(
        `SELECT * FROM messages
         WHERE status IN ('accepted', 'fcm_failed')
           AND next_retry_at IS NOT NULL
           AND next_retry_at <= ?1
           AND (lease_until IS NULL OR lease_until <= ?1)
           AND expires_at > ?1
           AND retry_count < 5
         ORDER BY next_retry_at ASC
         LIMIT ?2`,
      )
      .bind(nowIso, limit)
      .all<MessageRow>();
    return res.results ?? [];
  }

  async leaseMessage(messageId: string, nowIso: string, leaseUntilIso: string): Promise<boolean> {
    const res = await this.db
      .prepare(
        `UPDATE messages SET lease_until = ?1
         WHERE id = ?2 AND (lease_until IS NULL OR lease_until <= ?3)`,
      )
      .bind(leaseUntilIso, messageId, nowIso)
      .run();
    return (res.meta?.changes ?? 0) === 1;
  }

  async listExpiredFiles(nowIso: string, limit = 50): Promise<FileRow[]> {
    const res = await this.db
      .prepare(`SELECT * FROM files WHERE expires_at <= ?1 LIMIT ?2`)
      .bind(nowIso, limit)
      .all<FileRow>();
    return res.results ?? [];
  }

  async deleteFileRows(ids: string[]): Promise<void> {
    for (const id of ids) {
      await this.db.prepare(`DELETE FROM files WHERE id = ?1`).bind(id).run();
    }
  }

  async pruneExpiredMessages(cutoffIso: string, limit = 200): Promise<number> {
    const res = await this.db
      .prepare(
        `DELETE FROM messages
         WHERE id IN (
           SELECT id FROM messages WHERE received_at < ?1 LIMIT ?2
         )`,
      )
      .bind(cutoffIso, limit)
      .run();
    return res.meta?.changes ?? 0;
  }

  async pruneOldRateWindows(nowEpochSec: number): Promise<void> {
    await this.db
      .prepare(`DELETE FROM rate_windows WHERE window_reset_epoch < ?1`)
      .bind(nowEpochSec - 120)
      .run();
  }
}
