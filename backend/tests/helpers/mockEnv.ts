import { clearOAuthCacheForTests } from '../../src/fcm/oauth';
import {
  DeviceRow,
  FileRow,
  MessageRow,
  PublishingTokenRow,
} from '../../src/storage/repositories';
import { Env } from '../../src/types';

interface PairingCodeRow {
  code_hash: string;
  label: string;
  expires_at: string;
  consumed_at: string | null;
  consumed_device_id: string | null;
  created_at: string;
}

interface MessageEventRow {
  device_id: string;
  event_id: string;
  message_id: string;
  event_type: string;
  occurred_at: string;
  created_at: string;
}

interface RateWindowRow {
  bucket_key: string;
  count: number;
  window_reset_epoch: number;
}

interface DailyCounterRow {
  day_utc: string;
  count: number;
}

function normSql(sql: string): string {
  return sql.replace(/\s+/g, ' ').trim();
}

function makeMeta(changes: number): D1Response['meta'] {
  return {
    duration: 0,
    size_after: 0,
    rows_read: 0,
    rows_written: changes,
    last_row_id: 0,
    changed_db: changes > 0,
    changes,
  };
}

export class MockD1Database {
  devices: DeviceRow[] = [];
  pairing_codes: PairingCodeRow[] = [];
  publishing_tokens: PublishingTokenRow[] = [];
  messages: MessageRow[] = [];
  message_events: MessageEventRow[] = [];
  files: FileRow[] = [];
  rate_windows: RateWindowRow[] = [];
  daily_counters: DailyCounterRow[] = [];

  prepare(query: string): D1PreparedStatement {
    return new MockPreparedStatement(this, normSql(query), []) as unknown as D1PreparedStatement;
  }

  async batch<T = unknown>(statements: D1PreparedStatement[]): Promise<D1Result<T>[]> {
    const out: D1Result<T>[] = [];
    for (const stmt of statements) {
      out.push((await stmt.all<T>()) as D1Result<T>);
    }
    return out;
  }

  // Internal executor
  async execStatement<T = unknown>(
    sql: string,
    args: unknown[],
  ): Promise<{ results: T[]; changes: number }> {
    // 1. pairing_codes
    if (sql.startsWith('INSERT INTO pairing_codes')) {
      const [code_hash, label, expires_at, created_at] = args as [string, string, string, string];
      this.pairing_codes.push({
        code_hash,
        label,
        expires_at,
        consumed_at: null,
        consumed_device_id: null,
        created_at,
      });
      return { results: [], changes: 1 };
    }

    if (sql.startsWith('UPDATE pairing_codes SET consumed_at = ?1, consumed_device_id = ?2')) {
      const [nowIso, deviceId, codeHash] = args as [string, string, string];
      const row = this.pairing_codes.find(
        (r) => r.code_hash === codeHash && r.consumed_at === null && r.expires_at > nowIso,
      );
      if (!row) return { results: [], changes: 0 };
      row.consumed_at = nowIso;
      row.consumed_device_id = deviceId;
      return { results: [], changes: 1 };
    }

    // 2. devices
    if (sql.startsWith('INSERT INTO devices')) {
      const [id, installation_id, name, fcm_token_protected, management_token_hash, nowIso] =
        args as [string, string, string, string, string, string];
      this.devices.push({
        id,
        installation_id,
        name,
        fcm_token_protected,
        fcm_token_valid: 1,
        management_token_hash,
        status: 'active',
        created_at: nowIso,
        updated_at: nowIso,
        revoked_at: null,
      });
      return { results: [], changes: 1 };
    }

    if (sql === "SELECT * FROM devices WHERE management_token_hash = ?1 AND status = 'active' LIMIT 1") {
      const [hash] = args as [string];
      const row = this.devices.find(
        (d) => d.management_token_hash === hash && d.status === 'active',
      );
      return { results: row ? ([{ ...row }] as T[]) : [], changes: 0 };
    }

    if (sql === "SELECT * FROM devices WHERE id = ?1 AND status = 'active' LIMIT 1") {
      const [id] = args as [string];
      const row = this.devices.find((d) => d.id === id && d.status === 'active');
      return { results: row ? ([{ ...row }] as T[]) : [], changes: 0 };
    }

    if (sql.startsWith('UPDATE devices SET name = ?1, fcm_token_protected = ?2')) {
      const [name, fcm, nowIso, id] = args as [string, string, string, string];
      const d = this.devices.find((r) => r.id === id && r.status === 'active');
      if (!d) return { results: [], changes: 0 };
      d.name = name;
      d.fcm_token_protected = fcm;
      d.fcm_token_valid = 1;
      d.updated_at = nowIso;
      return { results: [], changes: 1 };
    }

    if (sql.startsWith('UPDATE devices SET name = ?1, updated_at = ?2')) {
      const [name, nowIso, id] = args as [string, string, string];
      const d = this.devices.find((r) => r.id === id && r.status === 'active');
      if (!d) return { results: [], changes: 0 };
      d.name = name;
      d.updated_at = nowIso;
      return { results: [], changes: 1 };
    }

    if (sql.startsWith('UPDATE devices SET fcm_token_protected = ?1')) {
      const [fcm, nowIso, id] = args as [string, string, string];
      const d = this.devices.find((r) => r.id === id && r.status === 'active');
      if (!d) return { results: [], changes: 0 };
      d.fcm_token_protected = fcm;
      d.fcm_token_valid = 1;
      d.updated_at = nowIso;
      return { results: [], changes: 1 };
    }

    if (sql === 'UPDATE devices SET fcm_token_valid = 0, updated_at = ?1 WHERE id = ?2') {
      const [nowIso, id] = args as [string, string];
      const d = this.devices.find((r) => r.id === id);
      if (!d) return { results: [], changes: 0 };
      d.fcm_token_valid = 0;
      d.updated_at = nowIso;
      return { results: [], changes: 1 };
    }

    if (sql === "UPDATE devices SET status = 'revoked', revoked_at = ?1, updated_at = ?1 WHERE id = ?2") {
      const [nowIso, id] = args as [string, string];
      const d = this.devices.find((r) => r.id === id);
      if (!d) return { results: [], changes: 0 };
      d.status = 'revoked';
      d.revoked_at = nowIso;
      d.updated_at = nowIso;
      return { results: [], changes: 1 };
    }

    // 3. publishing_tokens
    if (
      sql ===
      'UPDATE publishing_tokens SET enabled = 0, revoked_at = ?1, updated_at = ?1 WHERE device_id = ?2 AND revoked_at IS NULL'
    ) {
      const [nowIso, deviceId] = args as [string, string];
      let changes = 0;
      for (const t of this.publishing_tokens) {
        if (t.device_id === deviceId && t.revoked_at === null) {
          t.enabled = 0;
          t.revoked_at = nowIso;
          t.updated_at = nowIso;
          changes++;
        }
      }
      return { results: [], changes };
    }

    if (sql.startsWith('SELECT * FROM publishing_tokens WHERE device_id = ?1 AND revoked_at IS NULL')) {
      const [deviceId] = args as [string];
      const rows = this.publishing_tokens
        .filter((t) => t.device_id === deviceId && t.revoked_at === null)
        .sort((a, b) => b.created_at.localeCompare(a.created_at));
      return { results: rows.map((r) => ({ ...r })) as T[], changes: 0 };
    }

    if (sql.startsWith('INSERT INTO publishing_tokens')) {
      const [id, device_id, name, token_hash, masked_token, allow_get, expires_at, rate_per_minute, nowIso] =
        args as [string, string, string, string, string, number, string | null, number | null, string];
      this.publishing_tokens.push({
        id,
        device_id,
        name,
        token_hash,
        masked_token,
        allow_get,
        enabled: 1,
        expires_at,
        rate_per_minute,
        created_at: nowIso,
        updated_at: nowIso,
        revoked_at: null,
      });
      return { results: [], changes: 1 };
    }

    if (
      sql ===
      'SELECT * FROM publishing_tokens WHERE id = ?1 AND device_id = ?2 AND revoked_at IS NULL LIMIT 1'
    ) {
      const [id, deviceId] = args as [string, string];
      const row = this.publishing_tokens.find(
        (t) => t.id === id && t.device_id === deviceId && t.revoked_at === null,
      );
      return { results: row ? ([{ ...row }] as T[]) : [], changes: 0 };
    }

    if (sql === 'SELECT * FROM publishing_tokens WHERE token_hash = ?1 LIMIT 1') {
      const [hash] = args as [string];
      const row = this.publishing_tokens.find((t) => t.token_hash === hash);
      return { results: row ? ([{ ...row }] as T[]) : [], changes: 0 };
    }

    if (sql.startsWith('UPDATE publishing_tokens SET name = ?1, enabled = ?2')) {
      const [name, enabled, expires_at, allow_get, rate_per_minute, nowIso, tokenId, deviceId] =
        args as [string, number, string | null, number, number | null, string, string, string];
      const t = this.publishing_tokens.find(
        (r) => r.id === tokenId && r.device_id === deviceId && r.revoked_at === null,
      );
      if (!t) return { results: [], changes: 0 };
      t.name = name;
      t.enabled = enabled;
      t.expires_at = expires_at;
      t.allow_get = allow_get;
      t.rate_per_minute = rate_per_minute;
      t.updated_at = nowIso;
      return { results: [], changes: 1 };
    }

    if (
      sql ===
      'UPDATE publishing_tokens SET enabled = 0, revoked_at = ?1, updated_at = ?1 WHERE id = ?2 AND device_id = ?3 AND revoked_at IS NULL'
    ) {
      const [nowIso, tokenId, deviceId] = args as [string, string, string];
      const t = this.publishing_tokens.find(
        (r) => r.id === tokenId && r.device_id === deviceId && r.revoked_at === null,
      );
      if (!t) return { results: [], changes: 0 };
      t.enabled = 0;
      t.revoked_at = nowIso;
      t.updated_at = nowIso;
      return { results: [], changes: 1 };
    }

    // 4. rate_windows & daily_counters
    if (sql.startsWith('INSERT INTO rate_windows')) {
      const [bucket_key, window_reset_epoch] = args as [string, number];
      const existing = this.rate_windows.find((r) => r.bucket_key === bucket_key);
      if (existing) {
        existing.count += 1;
      } else {
        this.rate_windows.push({ bucket_key, count: 1, window_reset_epoch });
      }
      return { results: [], changes: 1 };
    }

    if (sql === 'SELECT count FROM rate_windows WHERE bucket_key = ?1') {
      const [bucket_key] = args as [string];
      const row = this.rate_windows.find((r) => r.bucket_key === bucket_key);
      return { results: row ? ([{ count: row.count }] as T[]) : [], changes: 0 };
    }

    if (sql === 'DELETE FROM rate_windows WHERE window_reset_epoch < ?1') {
      const [cutoff] = args as [number];
      const before = this.rate_windows.length;
      this.rate_windows = this.rate_windows.filter((r) => r.window_reset_epoch >= cutoff);
      return { results: [], changes: before - this.rate_windows.length };
    }

    if (sql.startsWith('INSERT INTO daily_counters')) {
      const [day_utc] = args as [string];
      const existing = this.daily_counters.find((r) => r.day_utc === day_utc);
      if (existing) {
        existing.count += 1;
      } else {
        this.daily_counters.push({ day_utc, count: 1 });
      }
      return { results: [], changes: 1 };
    }

    if (sql === 'SELECT count FROM daily_counters WHERE day_utc = ?1') {
      const [day_utc] = args as [string];
      const row = this.daily_counters.find((r) => r.day_utc === day_utc);
      return { results: row ? ([{ count: row.count }] as T[]) : [], changes: 0 };
    }

    // 5. messages
    if (sql === 'SELECT * FROM messages WHERE publisher_token_id = ?1 AND idempotency_key = ?2 LIMIT 1') {
      const [tokenId, idemKey] = args as [string, string];
      const row = this.messages.find(
        (m) => m.publisher_token_id === tokenId && m.idempotency_key === idemKey,
      );
      return { results: row ? ([{ ...row }] as T[]) : [], changes: 0 };
    }

    if (sql.startsWith('INSERT INTO messages')) {
      const [
        id,
        device_id,
        publisher_token_id,
        idempotency_key,
        payload_hash,
        payload_json,
        ttl_seconds,
        received_at,
        expires_at,
      ] = args as [string, string, string, string | null, string, string, number, string, string];
      this.messages.push({
        id,
        device_id,
        publisher_token_id,
        idempotency_key,
        payload_hash,
        payload_json,
        status: 'accepted',
        fcm_error: null,
        retry_count: 0,
        next_retry_at: null,
        lease_until: null,
        ttl_seconds,
        received_at,
        expires_at,
        received_event_at: null,
        opened_event_at: null,
        acknowledged_event_at: null,
      });
      return { results: [], changes: 1 };
    }

    if (sql.startsWith('UPDATE messages SET status = CASE')) {
      const [status, fcm_error, retry_count, next_retry_at, messageId] = args as [
        string,
        string | null,
        number | null,
        string | null,
        string,
      ];
      const m = this.messages.find((r) => r.id === messageId);
      if (!m) return { results: [], changes: 0 };
      if (!['received', 'opened', 'acknowledged'].includes(m.status)) {
        m.status = status;
      }
      m.fcm_error = fcm_error;
      if (retry_count !== null) m.retry_count = retry_count;
      m.next_retry_at = next_retry_at;
      m.lease_until = null;
      return { results: [], changes: 1 };
    }

    if (sql === 'SELECT * FROM messages WHERE id = ?1 AND device_id = ?2 LIMIT 1') {
      const [id, deviceId] = args as [string, string];
      const row = this.messages.find((m) => m.id === id && m.device_id === deviceId);
      return { results: row ? ([{ ...row }] as T[]) : [], changes: 0 };
    }

    if (
      sql ===
      'SELECT * FROM messages WHERE device_id = ?1 AND (received_at < ?2 OR (received_at = ?2 AND id < ?3)) ORDER BY received_at DESC, id DESC LIMIT ?4'
    ) {
      const [deviceId, cursorTime, cursorId, limit] = args as [string, string, string, number];
      const rows = this.messages
        .filter(
          (m) =>
            m.device_id === deviceId &&
            (m.received_at < cursorTime || (m.received_at === cursorTime && m.id < cursorId)),
        )
        .sort((a, b) => {
          const cmp = b.received_at.localeCompare(a.received_at);
          return cmp !== 0 ? cmp : b.id.localeCompare(a.id);
        })
        .slice(0, limit);
      return { results: rows.map((r) => ({ ...r })) as T[], changes: 0 };
    }

    if (sql === 'SELECT * FROM messages WHERE device_id = ?1 ORDER BY received_at DESC, id DESC LIMIT ?2') {
      const [deviceId, limit] = args as [string, number];
      const rows = this.messages
        .filter((m) => m.device_id === deviceId)
        .sort((a, b) => {
          const cmp = b.received_at.localeCompare(a.received_at);
          return cmp !== 0 ? cmp : b.id.localeCompare(a.id);
        })
        .slice(0, limit);
      return { results: rows.map((r) => ({ ...r })) as T[], changes: 0 };
    }

    if (
      sql ===
      'UPDATE messages SET status = ?1, received_event_at = ?2, opened_event_at = ?3, acknowledged_event_at = ?4 WHERE id = ?5'
    ) {
      const [status, rec, open, ack, id] = args as [
        string,
        string | null,
        string | null,
        string | null,
        string,
      ];
      const m = this.messages.find((r) => r.id === id);
      if (!m) return { results: [], changes: 0 };
      m.status = status;
      m.received_event_at = rec;
      m.opened_event_at = open;
      m.acknowledged_event_at = ack;
      return { results: [], changes: 1 };
    }

    if (sql.startsWith("SELECT * FROM messages WHERE status IN ('accepted', 'fcm_failed')")) {
      const [nowIso, limit] = args as [string, number];
      const rows = this.messages
        .filter(
          (m) =>
            (m.status === 'accepted' || m.status === 'fcm_failed') &&
            m.next_retry_at !== null &&
            m.next_retry_at <= nowIso &&
            (m.lease_until === null || m.lease_until <= nowIso) &&
            m.expires_at > nowIso &&
            m.retry_count < 5,
        )
        .sort((a, b) => (a.next_retry_at ?? '').localeCompare(b.next_retry_at ?? ''))
        .slice(0, limit);
      return { results: rows.map((r) => ({ ...r })) as T[], changes: 0 };
    }

    if (
      sql ===
      'UPDATE messages SET lease_until = ?1 WHERE id = ?2 AND (lease_until IS NULL OR lease_until <= ?3)'
    ) {
      const [leaseUntil, id, nowIso] = args as [string, string, string];
      const m = this.messages.find(
        (r) => r.id === id && (r.lease_until === null || r.lease_until <= nowIso),
      );
      if (!m) return { results: [], changes: 0 };
      m.lease_until = leaseUntil;
      return { results: [], changes: 1 };
    }

    if (sql.startsWith('DELETE FROM messages WHERE id IN')) {
      const [cutoffIso, limit] = args as [string, number];
      const toDelete = new Set(
        this.messages
          .filter((m) => m.received_at < cutoffIso)
          .slice(0, limit)
          .map((m) => m.id),
      );
      const before = this.messages.length;
      this.messages = this.messages.filter((m) => !toDelete.has(m.id));
      this.files = this.files.filter((f) => !toDelete.has(f.message_id));
      return { results: [], changes: before - this.messages.length };
    }

    // 6. message_events
    if (sql.startsWith('INSERT OR IGNORE INTO message_events')) {
      const [device_id, event_id, message_id, event_type, occurred_at, created_at] = args as [
        string,
        string,
        string,
        string,
        string,
        string,
      ];
      const exists = this.message_events.some(
        (e) => e.device_id === device_id && e.event_id === event_id,
      );
      if (exists) return { results: [], changes: 0 };
      this.message_events.push({
        device_id,
        event_id,
        message_id,
        event_type,
        occurred_at,
        created_at,
      });
      return { results: [], changes: 1 };
    }

    // 7. files
    if (sql.startsWith('INSERT INTO files')) {
      const [id, message_id, device_id, kind, object_key, name, mime, bytes, expires_at, created_at] =
        args as [string, string, string, 'image' | 'attachment', string, string | null, string, number, string, string];
      this.files.push({
        id,
        message_id,
        device_id,
        kind,
        object_key,
        name,
        mime,
        bytes,
        expires_at,
        created_at,
      });
      return { results: [], changes: 1 };
    }

    if (sql === 'SELECT * FROM files WHERE message_id = ?1') {
      const [messageId] = args as [string];
      return {
        results: this.files.filter((f) => f.message_id === messageId).map((r) => ({ ...r })) as T[],
        changes: 0,
      };
    }

    if (sql === 'SELECT * FROM files WHERE id = ?1 LIMIT 1') {
      const [id] = args as [string];
      const row = this.files.find((f) => f.id === id);
      return { results: row ? ([{ ...row }] as T[]) : [], changes: 0 };
    }

    if (sql === 'SELECT * FROM files WHERE expires_at <= ?1 LIMIT ?2') {
      const [nowIso, limit] = args as [string, number];
      return {
        results: this.files
          .filter((f) => f.expires_at <= nowIso)
          .slice(0, limit)
          .map((r) => ({ ...r })) as T[],
        changes: 0,
      };
    }

    if (sql === 'DELETE FROM files WHERE id = ?1') {
      const [id] = args as [string];
      const before = this.files.length;
      this.files = this.files.filter((f) => f.id !== id);
      return { results: [], changes: before - this.files.length };
    }

    throw new Error(`Unhandled MockD1 SQL: ${sql}`);
  }
}

class MockPreparedStatement {
  constructor(
    private readonly db: MockD1Database,
    private readonly sql: string,
    private readonly args: unknown[],
  ) {}

  bind(...values: unknown[]): D1PreparedStatement {
    return new MockPreparedStatement(this.db, this.sql, values) as unknown as D1PreparedStatement;
  }

  async first<T = unknown>(): Promise<T | null> {
    const res = await this.db.execStatement<T>(this.sql, this.args);
    return res.results[0] ?? null;
  }

  async run<T = Record<string, unknown>>(): Promise<D1Result<T>> {
    const res = await this.db.execStatement<T>(this.sql, this.args);
    return {
      results: res.results,
      success: true,
      meta: makeMeta(res.changes),
    };
  }

  async all<T = Record<string, unknown>>(): Promise<D1Result<T>> {
    return this.run<T>();
  }

  async raw<T = unknown[]>(): Promise<T[]> {
    return [];
  }
}

export class MockR2Bucket {
  readonly objects = new Map<string, { bytes: Uint8Array; httpMetadata?: R2HTTPMetadata }>();

  async put(
    key: string,
    value: ReadableStream | ArrayBuffer | ArrayBufferView | string | Blob,
    options?: R2PutOptions,
  ): Promise<R2Object | null> {
    let bytes: Uint8Array;
    if (value instanceof Uint8Array) {
      bytes = value;
    } else if (value instanceof ArrayBuffer) {
      bytes = new Uint8Array(value);
    } else if (typeof value === 'string') {
      bytes = new TextEncoder().encode(value);
    } else if (ArrayBuffer.isView(value)) {
      bytes = new Uint8Array(value.buffer, value.byteOffset, value.byteLength);
    } else {
      bytes = new Uint8Array(0);
    }
    this.objects.set(key, { bytes, httpMetadata: options?.httpMetadata as R2HTTPMetadata | undefined });
    return null;
  }

  async get(key: string): Promise<R2ObjectBody | null> {
    const entry = this.objects.get(key);
    if (!entry) return null;
    const copy = new Uint8Array(entry.bytes);
    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        controller.enqueue(copy);
        controller.close();
      },
    });
    return {
      key,
      size: copy.byteLength,
      body: stream,
      bodyUsed: false,
      arrayBuffer: async () => copy.buffer.slice(0),
    } as unknown as R2ObjectBody;
  }

  async delete(keys: string | string[]): Promise<void> {
    const list = Array.isArray(keys) ? keys : [keys];
    for (const k of list) {
      this.objects.delete(k);
    }
  }
}

export async function createTestServiceAccountJson(projectId = 'pushbridge-test-proj'): Promise<string> {
  const kp = (await crypto.subtle.generateKey(
    {
      name: 'RSASSA-PKCS1-v1_5',
      modulusLength: 2048,
      publicExponent: new Uint8Array([1, 0, 1]),
      hash: 'SHA-256',
    },
    true,
    ['sign', 'verify'],
  )) as CryptoKeyPair;
  const pkcs8 = new Uint8Array(
    (await crypto.subtle.exportKey('pkcs8', kp.privateKey)) as ArrayBuffer,
  );
  let bin = '';
  for (let i = 0; i < pkcs8.length; i++) bin += String.fromCharCode(pkcs8[i]!);
  const b64 = btoa(bin).match(/.{1,64}/g)?.join('\n') ?? btoa(bin);
  const pem = `-----BEGIN PRIVATE KEY-----\n${b64}\n-----END PRIVATE KEY-----`;
  return JSON.stringify({
    project_id: projectId,
    client_email: `pushbridge-sender@${projectId}.iam.gserviceaccount.com`,
    private_key: pem,
  });
}

export async function createMockEnv(overrides: Partial<Env> = {}): Promise<{
  env: Env;
  db: MockD1Database;
  r2: MockR2Bucket;
}> {
  clearOAuthCacheForTests();
  const db = new MockD1Database();
  const r2 = new MockR2Bucket();
  const saJson = await createTestServiceAccountJson();
  const env: Env = {
    DB: db as unknown as D1Database,
    FILES: r2 as unknown as R2Bucket,
    FCM_PROJECT_ID: 'pushbridge-test-proj',
    ATTACHMENTS_ENABLED: 'false',
    DAILY_SEND_LIMIT: '500',
    RETENTION_DAYS: '30',
    MAX_MESSAGES_PER_DEVICE: '5000',
    FCM_SERVICE_ACCOUNT_JSON: saJson,
    ADMIN_TOKEN: 'admin_test_secret_0123456789abcdef',
    TOKEN_PEPPER: '0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef',
    DEVICE_DATA_KEY: 'fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210',
    ...overrides,
  };
  return { env, db, r2 };
}
