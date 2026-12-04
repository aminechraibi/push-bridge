import {
  ActionType,
  ApiHttpError,
  NotificationAction,
  Priority,
  PublishRequest,
  Visibility,
} from '../types';

export const MAX_JSON_BYTES = 16 * 1024;
export const MAX_GET_QUERY_BYTES = 2 * 1024;
export const MAX_IMAGE_BYTES = 1024 * 1024;
export const MAX_ATTACHMENT_BYTES = 5 * 1024 * 1024;
export const MAX_TTL_SECONDS = 2_419_200;
export const DEFAULT_TTL_SECONDS = 86_400;

const ALLOWED_PRIORITIES = new Set<Priority>(['low', 'normal', 'high', 'urgent']);
const ALLOWED_VISIBILITIES = new Set<Visibility>(['public', 'private', 'secret']);
const ALLOWED_ACTION_TYPES = new Set<ActionType>(['open_url', 'copy', 'acknowledge', 'dismiss']);

const ALLOWED_IMAGE_MIME = new Set([
  'image/jpeg',
  'image/png',
  'image/webp',
  'image/gif',
]);

const BLOCKED_ATTACHMENT_MIME = new Set([
  'application/vnd.android.package-archive',
  'application/x-msdownload',
  'application/x-executable',
  'application/x-sh',
  'application/java-archive',
]);

const BLOCKED_EXT_REGEX = /\.(apk|exe|bat|cmd|sh|msi|dex|jar|so|dll)$/i;

const ALLOWED_PUBLISH_FIELDS = new Set([
  'title',
  'subtitle',
  'message',
  'image',
  'icon',
  'url',
  'priority',
  'channel',
  'category',
  'source',
  'sound',
  'vibration',
  'color',
  'silent',
  'persistent',
  'timestamp',
  'ttl',
  'tag',
  'group',
  'progress',
  'progress_max',
  'indeterminate',
  'timeout',
  'visibility',
  'attachment',
  'actions',
  'device',
  'metadata',
  'id',
  'deliver_at',
]);

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const SLUG_REGEX = /^[a-z0-9][a-z0-9_-]{0,63}$/;
const HEX_COLOR_REGEX = /^#[0-9a-fA-F]{6}$/;

export function isValidHttpsUrl(raw: unknown): raw is string {
  if (typeof raw !== 'string') return false;
  const trimmed = raw.trim();
  if (trimmed.length === 0 || trimmed.length > 2048) return false;
  try {
    const parsed = new URL(trimmed);
    return parsed.protocol === 'https:' && parsed.hostname.length > 0 && !parsed.username && !parsed.password;
  } catch {
    return false;
  }
}

export function isValidIsoUtc(raw: unknown): raw is string {
  if (typeof raw !== 'string') return false;
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?Z$/.test(raw)) return false;
  return !Number.isNaN(Date.parse(raw));
}

function assertString(val: unknown, field: string, maxLen: number, minLen = 0): string {
  if (typeof val !== 'string') {
    throw new ApiHttpError(400, 'INVALID_FIELD_TYPE', `'${field}' must be a string`);
  }
  const len = Array.from(val).length;
  if (len < minLen || len > maxLen) {
    throw new ApiHttpError(
      400,
      'INVALID_FIELD_LENGTH',
      `'${field}' length must be between ${minLen} and ${maxLen} characters`,
    );
  }
  return val;
}

function assertBoolean(val: unknown, field: string): boolean {
  if (typeof val !== 'boolean') {
    throw new ApiHttpError(400, 'INVALID_FIELD_TYPE', `'${field}' must be a boolean`);
  }
  return val;
}

function assertInt(val: unknown, field: string, min: number, max: number): number {
  if (typeof val !== 'number' || !Number.isInteger(val) || val < min || val > max) {
    throw new ApiHttpError(
      400,
      'INVALID_FIELD_VALUE',
      `'${field}' must be an integer between ${min} and ${max}`,
    );
  }
  return val;
}

export function validatePublishPayload(
  raw: Record<string, unknown>,
  fileParts: { hasImageFile?: boolean; hasAttachmentFile?: boolean } = {},
): PublishRequest {
  for (const key of Object.keys(raw)) {
    if (key === 'deliver_at' && raw[key] !== undefined) {
      throw new ApiHttpError(
        400,
        'UNSUPPORTED_FEATURE',
        "'deliver_at' scheduled delivery is not enabled yet",
      );
    }
    if (!ALLOWED_PUBLISH_FIELDS.has(key)) {
      throw new ApiHttpError(400, 'UNKNOWN_FIELD', `Unknown field '${key}'`);
    }
  }

  if (raw.title === undefined || raw.title === null) {
    throw new ApiHttpError(400, 'MISSING_TITLE', "'title' is required");
  }
  const title = assertString(raw.title, 'title', 150, 1).trim();
  if (title.length === 0) {
    throw new ApiHttpError(400, 'MISSING_TITLE', "'title' cannot be blank");
  }

  const out: PublishRequest = { title };

  if (raw.subtitle !== undefined) out.subtitle = assertString(raw.subtitle, 'subtitle', 500);
  if (raw.message !== undefined) out.message = assertString(raw.message, 'message', 4000);

  if (raw.image !== undefined) {
    if (fileParts.hasImageFile) {
      throw new ApiHttpError(400, 'CONFLICTING_FIELD', "Cannot specify both 'image' URL and file part");
    }
    if (!isValidHttpsUrl(raw.image)) {
      throw new ApiHttpError(400, 'INVALID_URL', "'image' must be a valid HTTPS URL");
    }
    out.image = raw.image.trim();
  }

  if (raw.icon !== undefined) {
    if (!isValidHttpsUrl(raw.icon)) {
      throw new ApiHttpError(400, 'INVALID_URL', "'icon' must be a valid HTTPS URL");
    }
    out.icon = raw.icon.trim();
  }

  if (raw.url !== undefined) {
    if (!isValidHttpsUrl(raw.url)) {
      throw new ApiHttpError(400, 'INVALID_URL', "'url' must be a valid HTTPS URL");
    }
    out.url = raw.url.trim();
  }

  if (raw.attachment !== undefined) {
    if (fileParts.hasAttachmentFile) {
      throw new ApiHttpError(400, 'CONFLICTING_FIELD', "Cannot specify both 'attachment' URL and file part");
    }
    if (!isValidHttpsUrl(raw.attachment)) {
      throw new ApiHttpError(400, 'INVALID_URL', "'attachment' must be a valid HTTPS URL");
    }
    out.attachment = raw.attachment.trim();
  }

  if (raw.priority !== undefined) {
    const p = assertString(raw.priority, 'priority', 16) as Priority;
    if (!ALLOWED_PRIORITIES.has(p)) {
      throw new ApiHttpError(400, 'INVALID_PRIORITY', "'priority' must be low, normal, high, or urgent");
    }
    out.priority = p;
  } else {
    out.priority = 'normal';
  }

  if (raw.channel !== undefined) {
    const ch = assertString(raw.channel, 'channel', 64, 1);
    if (!SLUG_REGEX.test(ch)) {
      throw new ApiHttpError(400, 'INVALID_CHANNEL', "'channel' must be a lowercase slug");
    }
    out.channel = ch;
  } else {
    out.channel = 'general';
  }

  if (raw.category !== undefined) out.category = assertString(raw.category, 'category', 64, 1);
  if (raw.source !== undefined) out.source = assertString(raw.source, 'source', 100, 1);
  if (raw.sound !== undefined) out.sound = assertString(raw.sound, 'sound', 64, 1);
  if (raw.vibration !== undefined) out.vibration = assertBoolean(raw.vibration, 'vibration');
  if (raw.color !== undefined) {
    const c = assertString(raw.color, 'color', 7, 7);
    if (!HEX_COLOR_REGEX.test(c)) {
      throw new ApiHttpError(400, 'INVALID_COLOR', "'color' must be #RRGGBB");
    }
    out.color = c;
  }
  if (raw.silent !== undefined) out.silent = assertBoolean(raw.silent, 'silent');
  if (raw.persistent !== undefined) out.persistent = assertBoolean(raw.persistent, 'persistent');
  if (raw.timestamp !== undefined) {
    if (!isValidIsoUtc(raw.timestamp)) {
      throw new ApiHttpError(400, 'INVALID_TIMESTAMP', "'timestamp' must be ISO 8601 UTC");
    }
    out.timestamp = raw.timestamp;
  }

  if (raw.ttl !== undefined) {
    out.ttl = assertInt(raw.ttl, 'ttl', 0, MAX_TTL_SECONDS);
  } else {
    out.ttl = DEFAULT_TTL_SECONDS;
  }

  if (raw.tag !== undefined) out.tag = assertString(raw.tag, 'tag', 128, 1);
  if (raw.group !== undefined) out.group = assertString(raw.group, 'group', 128, 1);

  if (raw.progress_max !== undefined) {
    out.progress_max = assertInt(raw.progress_max, 'progress_max', 1, 1_000_000);
  }
  if (raw.progress !== undefined) {
    const max = out.progress_max ?? 100;
    out.progress = assertInt(raw.progress, 'progress', 0, max);
    if (raw.progress_max === undefined) {
      throw new ApiHttpError(400, 'INVALID_PROGRESS', "'progress_max' > 0 is required when 'progress' is set");
    }
  }
  if (raw.indeterminate !== undefined) {
    out.indeterminate = assertBoolean(raw.indeterminate, 'indeterminate');
  }
  if (raw.timeout !== undefined) {
    out.timeout = assertInt(raw.timeout, 'timeout', 1, MAX_TTL_SECONDS);
  }

  if (raw.visibility !== undefined) {
    const v = assertString(raw.visibility, 'visibility', 16) as Visibility;
    if (!ALLOWED_VISIBILITIES.has(v)) {
      throw new ApiHttpError(400, 'INVALID_VISIBILITY', "'visibility' must be public, private, or secret");
    }
    out.visibility = v;
  } else {
    out.visibility = 'private';
  }

  if (raw.actions !== undefined) {
    if (!Array.isArray(raw.actions) || raw.actions.length > 3) {
      throw new ApiHttpError(400, 'INVALID_ACTIONS', "'actions' must be an array of at most 3 items");
    }
    out.actions = raw.actions.map((item, idx): NotificationAction => {
      if (!item || typeof item !== 'object' || Array.isArray(item)) {
        throw new ApiHttpError(400, 'INVALID_ACTIONS', `actions[${idx}] must be an object`);
      }
      const obj = item as Record<string, unknown>;
      const id = assertString(obj.id, `actions[${idx}].id`, 64, 1);
      const label = assertString(obj.label, `actions[${idx}].label`, 40, 1);
      const type = assertString(obj.type, `actions[${idx}].type`, 32) as ActionType;
      if (!ALLOWED_ACTION_TYPES.has(type)) {
        throw new ApiHttpError(400, 'INVALID_ACTIONS', `actions[${idx}].type is invalid`);
      }
      let value: string | undefined;
      if (obj.value !== undefined && obj.value !== null) {
        value = assertString(obj.value, `actions[${idx}].value`, 2048);
      }
      if (type === 'open_url' && !isValidHttpsUrl(value ?? out.url)) {
        throw new ApiHttpError(400, 'INVALID_ACTIONS', `actions[${idx}] open_url requires a valid HTTPS value`);
      }
      return value !== undefined ? { id, label, type, value } : { id, label, type };
    });
  }

  if (raw.device !== undefined) {
    out.device = assertString(raw.device, 'device', 128, 1);
  }

  if (raw.metadata !== undefined) {
    if (!raw.metadata || typeof raw.metadata !== 'object' || Array.isArray(raw.metadata)) {
      throw new ApiHttpError(400, 'INVALID_METADATA', "'metadata' must be a JSON object");
    }
    out.metadata = raw.metadata as Record<string, unknown>;
  }

  if (raw.id !== undefined) {
    const id = assertString(raw.id, 'id', 64, 1);
    if (!UUID_REGEX.test(id)) {
      throw new ApiHttpError(400, 'INVALID_ID', "'id' must be a valid UUID");
    }
    out.id = id;
  }

  return out;
}

export async function readBoundedText(request: Request, maxBytes: number): Promise<string> {
  const cl = request.headers.get('Content-Length');
  if (cl !== null) {
    const num = Number(cl);
    if (Number.isFinite(num) && num > maxBytes) {
      throw new ApiHttpError(413, 'PAYLOAD_TOO_LARGE', `Request exceeds ${maxBytes} bytes limit`);
    }
  }
  const reader = request.body?.getReader();
  if (!reader) return '';
  const chunks: Uint8Array[] = [];
  let total = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    if (value) {
      total += value.byteLength;
      if (total > maxBytes) {
        await reader.cancel().catch(() => undefined);
        throw new ApiHttpError(413, 'PAYLOAD_TOO_LARGE', `Request exceeds ${maxBytes} bytes limit`);
      }
      chunks.push(value);
    }
  }
  const merged = new Uint8Array(total);
  let offset = 0;
  for (const c of chunks) {
    merged.set(c, offset);
    offset += c.byteLength;
  }
  return new TextDecoder().decode(merged);
}

export async function parseJsonBody(request: Request, maxBytes = MAX_JSON_BYTES): Promise<Record<string, unknown>> {
  const text = await readBoundedText(request, maxBytes);
  let parsed: unknown;
  try {
    parsed = JSON.parse(text);
  } catch {
    throw new ApiHttpError(400, 'INVALID_JSON', 'Malformed JSON body');
  }
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    throw new ApiHttpError(400, 'INVALID_JSON', 'JSON body must be an object');
  }
  return parsed as Record<string, unknown>;
}

const BOOL_FIELDS = new Set(['vibration', 'silent', 'persistent', 'indeterminate']);
const INT_FIELDS = new Set(['ttl', 'progress', 'progress_max', 'timeout']);

export function parseGetSendParams(url: URL): Record<string, unknown> {
  const rawQuery = url.search.startsWith('?') ? url.search.slice(1) : url.search;
  if (new TextEncoder().encode(rawQuery).byteLength > MAX_GET_QUERY_BYTES) {
    throw new ApiHttpError(413, 'QUERY_TOO_LARGE', 'GET /v1/send query exceeds 2 KiB limit; use POST');
  }

  const out: Record<string, unknown> = {};
  for (const [key, val] of url.searchParams.entries()) {
    if (key === 'token') continue;
    if (key === 'actions' || key === 'metadata') {
      try {
        out[key] = JSON.parse(val);
      } catch {
        throw new ApiHttpError(400, 'INVALID_JSON', `'${key}' must be valid JSON`);
      }
    } else if (BOOL_FIELDS.has(key)) {
      if (val === 'true') out[key] = true;
      else if (val === 'false') out[key] = false;
      else throw new ApiHttpError(400, 'INVALID_FIELD_TYPE', `'${key}' must be true or false`);
    } else if (INT_FIELDS.has(key)) {
      if (!/^-?\d+$/.test(val)) {
        throw new ApiHttpError(400, 'INVALID_FIELD_TYPE', `'${key}' must be an integer`);
      }
      out[key] = Number(val);
    } else {
      out[key] = val;
    }
  }
  return out;
}

export interface ParsedFileUpload {
  kind: 'image' | 'attachment';
  name: string | null;
  mime: string;
  bytes: Uint8Array;
}

export async function readBoundedFileBytes(file: File, maxBytes: number): Promise<Uint8Array> {
  if (file.size > maxBytes) {
    throw new ApiHttpError(413, 'FILE_TOO_LARGE', `File exceeds ${maxBytes} bytes limit`);
  }
  const reader = file.stream().getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    if (value) {
      total += value.byteLength;
      if (total > maxBytes) {
        await reader.cancel().catch(() => undefined);
        throw new ApiHttpError(413, 'FILE_TOO_LARGE', `Streamed file exceeds ${maxBytes} bytes limit`);
      }
      chunks.push(value);
    }
  }
  const out = new Uint8Array(total);
  let offset = 0;
  for (const c of chunks) {
    out.set(c, offset);
    offset += c.byteLength;
  }
  return out;
}

export function detectImageMimeFromMagic(bytes: Uint8Array): string | null {
  if (bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) {
    return 'image/jpeg';
  }
  if (
    bytes.length >= 8 &&
    bytes[0] === 0x89 &&
    bytes[1] === 0x50 &&
    bytes[2] === 0x4e &&
    bytes[3] === 0x47
  ) {
    return 'image/png';
  }
  if (
    bytes.length >= 6 &&
    bytes[0] === 0x47 &&
    bytes[1] === 0x49 &&
    bytes[2] === 0x46
  ) {
    return 'image/gif';
  }
  if (
    bytes.length >= 12 &&
    bytes[0] === 0x52 &&
    bytes[1] === 0x49 &&
    bytes[2] === 0x46 &&
    bytes[3] === 0x46 &&
    bytes[8] === 0x57 &&
    bytes[9] === 0x45 &&
    bytes[10] === 0x42 &&
    bytes[11] === 0x50
  ) {
    return 'image/webp';
  }
  return null;
}

export async function parseMultipartSend(
  request: Request,
  attachmentsEnabled: boolean,
): Promise<{ rawFields: Record<string, unknown>; files: ParsedFileUpload[] }> {
  const cl = request.headers.get('Content-Length');
  const maxMultipart = MAX_IMAGE_BYTES + MAX_ATTACHMENT_BYTES + MAX_JSON_BYTES;
  if (cl !== null && Number(cl) > maxMultipart) {
    throw new ApiHttpError(413, 'PAYLOAD_TOO_LARGE', 'Multipart request exceeds size limit');
  }

  let formData: FormData;
  try {
    formData = await request.formData();
  } catch {
    throw new ApiHttpError(400, 'INVALID_MULTIPART', 'Malformed multipart/form-data body');
  }

  const rawFields: Record<string, unknown> = {};
  const files: ParsedFileUpload[] = [];

  for (const [key, rawValue] of formData.entries() as Iterable<[string, string | File]>) {
    if (typeof rawValue === 'string') {
      const value = rawValue;
      if (key === 'actions' || key === 'metadata') {
        try {
          rawFields[key] = JSON.parse(value);
        } catch {
          throw new ApiHttpError(400, 'INVALID_JSON', `'${key}' must be valid JSON`);
        }
      } else if (BOOL_FIELDS.has(key)) {
        if (value === 'true') rawFields[key] = true;
        else if (value === 'false') rawFields[key] = false;
        else throw new ApiHttpError(400, 'INVALID_FIELD_TYPE', `'${key}' must be true or false`);
      } else if (INT_FIELDS.has(key)) {
        if (!/^-?\d+$/.test(value)) {
          throw new ApiHttpError(400, 'INVALID_FIELD_TYPE', `'${key}' must be an integer`);
        }
        rawFields[key] = Number(value);
      } else {
        rawFields[key] = value;
      }
    } else {
      const file = rawValue;
      if (key !== 'image' && key !== 'attachment') {
        throw new ApiHttpError(400, 'UNKNOWN_FILE_FIELD', `Unsupported file part '${key}'`);
      }
      if (!attachmentsEnabled) {
        throw new ApiHttpError(
          503,
          'attachments_disabled',
          'File uploads are disabled on this Worker; provide an HTTPS URL instead',
        );
      }
      const maxSize = key === 'image' ? MAX_IMAGE_BYTES : MAX_ATTACHMENT_BYTES;
      const bytes = await readBoundedFileBytes(file, maxSize);
      const declaredMime = (file.type || 'application/octet-stream').toLowerCase();
      const safeName = file.name ? file.name.replace(/[^a-zA-Z0-9._-]/g, '_').slice(0, 120) : null;

      if (key === 'image') {
        const magicMime = detectImageMimeFromMagic(bytes);
        if (!magicMime || (declaredMime !== 'application/octet-stream' && !ALLOWED_IMAGE_MIME.has(declaredMime))) {
          throw new ApiHttpError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Image must be JPEG, PNG, WebP, or GIF');
        }
        files.push({ kind: 'image', name: safeName, mime: magicMime, bytes });
      } else {
        if (BLOCKED_ATTACHMENT_MIME.has(declaredMime) || (safeName && BLOCKED_EXT_REGEX.test(safeName))) {
          throw new ApiHttpError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Executable attachment types are not permitted');
        }
        files.push({ kind: 'attachment', name: safeName, mime: declaredMime, bytes });
      }
    }
  }

  return { rawFields, files };
}
