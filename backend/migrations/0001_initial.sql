-- PushBridge D1 Schema (v1)

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS devices (
  id TEXT PRIMARY KEY,
  installation_id TEXT NOT NULL,
  name TEXT NOT NULL,
  fcm_token_protected TEXT NOT NULL,
  fcm_token_valid INTEGER NOT NULL DEFAULT 1,
  management_token_hash TEXT NOT NULL UNIQUE,
  status TEXT NOT NULL DEFAULT 'active', -- active | revoked
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  revoked_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_devices_mgmt_hash ON devices (management_token_hash);

CREATE TABLE IF NOT EXISTS pairing_codes (
  code_hash TEXT PRIMARY KEY,
  label TEXT NOT NULL,
  expires_at TEXT NOT NULL,
  consumed_at TEXT,
  consumed_device_id TEXT,
  created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_pairing_codes_expires ON pairing_codes (expires_at);

CREATE TABLE IF NOT EXISTS publishing_tokens (
  id TEXT PRIMARY KEY,
  device_id TEXT NOT NULL,
  name TEXT NOT NULL,
  token_hash TEXT NOT NULL UNIQUE,
  masked_token TEXT NOT NULL,
  allow_get INTEGER NOT NULL DEFAULT 0,
  enabled INTEGER NOT NULL DEFAULT 1,
  expires_at TEXT,
  rate_per_minute INTEGER,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  revoked_at TEXT,
  FOREIGN KEY (device_id) REFERENCES devices (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_pub_tokens_hash ON publishing_tokens (token_hash);
CREATE INDEX IF NOT EXISTS idx_pub_tokens_device ON publishing_tokens (device_id, created_at);

CREATE TABLE IF NOT EXISTS messages (
  id TEXT PRIMARY KEY,
  device_id TEXT NOT NULL,
  publisher_token_id TEXT,
  idempotency_key TEXT,
  payload_hash TEXT,
  payload_json TEXT NOT NULL,
  status TEXT NOT NULL, -- accepted | fcm_accepted | fcm_failed | received | opened | acknowledged
  fcm_error TEXT,
  retry_count INTEGER NOT NULL DEFAULT 0,
  next_retry_at TEXT,
  lease_until TEXT,
  ttl_seconds INTEGER NOT NULL DEFAULT 86400,
  received_at TEXT NOT NULL,
  expires_at TEXT NOT NULL,
  received_event_at TEXT,
  opened_event_at TEXT,
  acknowledged_event_at TEXT,
  FOREIGN KEY (device_id) REFERENCES devices (id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_messages_idempotency
  ON messages (publisher_token_id, idempotency_key)
  WHERE idempotency_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_messages_device_cursor
  ON messages (device_id, received_at DESC, id DESC);

CREATE INDEX IF NOT EXISTS idx_messages_retry
  ON messages (status, next_retry_at);

CREATE INDEX IF NOT EXISTS idx_messages_expires
  ON messages (expires_at);

CREATE TABLE IF NOT EXISTS message_events (
  device_id TEXT NOT NULL,
  event_id TEXT NOT NULL,
  message_id TEXT NOT NULL,
  event_type TEXT NOT NULL, -- received | opened | acknowledged
  occurred_at TEXT NOT NULL,
  created_at TEXT NOT NULL,
  PRIMARY KEY (device_id, event_id),
  FOREIGN KEY (device_id) REFERENCES devices (id) ON DELETE CASCADE,
  FOREIGN KEY (message_id) REFERENCES messages (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_message_events_msg ON message_events (message_id);

CREATE TABLE IF NOT EXISTS files (
  id TEXT PRIMARY KEY,
  message_id TEXT NOT NULL,
  device_id TEXT NOT NULL,
  kind TEXT NOT NULL, -- image | attachment
  object_key TEXT NOT NULL,
  name TEXT,
  mime TEXT NOT NULL,
  bytes INTEGER NOT NULL,
  expires_at TEXT NOT NULL,
  created_at TEXT NOT NULL,
  FOREIGN KEY (message_id) REFERENCES messages (id) ON DELETE CASCADE,
  FOREIGN KEY (device_id) REFERENCES devices (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_files_message ON files (message_id);
CREATE INDEX IF NOT EXISTS idx_files_expires ON files (expires_at);

CREATE TABLE IF NOT EXISTS rate_windows (
  bucket_key TEXT PRIMARY KEY,
  count INTEGER NOT NULL DEFAULT 0,
  window_reset_epoch INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS daily_counters (
  day_utc TEXT PRIMARY KEY,
  count INTEGER NOT NULL DEFAULT 0
);
