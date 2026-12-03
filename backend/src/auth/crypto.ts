const encoder = new TextEncoder();
const decoder = new TextDecoder();

export function toHex(bytes: Uint8Array): string {
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
}

export function fromHex(hex: string): Uint8Array {
  const clean = hex.trim();
  if (clean.length % 2 !== 0 || !/^[0-9a-fA-F]+$/.test(clean)) {
    throw new Error('Invalid hex key format');
  }
  const out = new Uint8Array(clean.length / 2);
  for (let i = 0; i < out.length; i++) {
    out[i] = parseInt(clean.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

export function toBase64Url(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]!);
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

export function fromBase64Url(input: string): Uint8Array {
  const padded = input.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((input.length + 3) % 4);
  const binary = atob(padded);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

export function randomToken(prefix: string, numBytes = 32): string {
  const bytes = new Uint8Array(numBytes);
  crypto.getRandomValues(bytes);
  return `${prefix}${toBase64Url(bytes)}`;
}

export function generatePairingCode(): string {
  // 16 random bytes = 128 bits entropy, uppercase hex/alnum easy to copy/type
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  return toHex(bytes).toUpperCase();
}

export function maskToken(token: string): string {
  const tail = token.slice(-4);
  const prefix = token.startsWith('pb_') ? 'pb_' : '';
  return `${prefix}…${tail}`;
}

export async function sha256Hex(value: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', encoder.encode(value));
  return toHex(new Uint8Array(digest));
}

export async function hashSecret(secret: string, pepper?: string): Promise<string> {
  if (pepper && pepper.length > 0) {
    const key = await crypto.subtle.importKey(
      'raw',
      encoder.encode(pepper),
      { name: 'HMAC', hash: 'SHA-256' },
      false,
      ['sign'],
    );
    const sig = await crypto.subtle.sign('HMAC', key, encoder.encode(secret));
    return toHex(new Uint8Array(sig));
  }
  return sha256Hex(secret);
}

export function constantTimeEqual(a: string, b: string): boolean {
  const aBytes = encoder.encode(a);
  const bBytes = encoder.encode(b);
  const maxLen = Math.max(aBytes.length, bBytes.length);
  let diff = aBytes.length ^ bBytes.length;
  for (let i = 0; i < maxLen; i++) {
    diff |= (aBytes[i] ?? 0) ^ (bBytes[i] ?? 0);
  }
  return diff === 0;
}

export async function protectFcmToken(
  fcmToken: string,
  deviceDataKeyHex?: string,
): Promise<string> {
  if (!deviceDataKeyHex || deviceDataKeyHex.trim().length === 0) {
    return `plain:${fcmToken}`;
  }
  const keyBytes = fromHex(deviceDataKeyHex);
  if (keyBytes.length !== 32) {
    throw new Error('DEVICE_DATA_KEY must be 32 bytes (64 hex chars)');
  }
  const key = await crypto.subtle.importKey('raw', keyBytes, { name: 'AES-GCM' }, false, ['encrypt']);
  const iv = new Uint8Array(12);
  crypto.getRandomValues(iv);
  const ct = new Uint8Array(
    await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, encoder.encode(fcmToken)),
  );
  return `enc:v1:${toBase64Url(iv)}:${toBase64Url(ct)}`;
}

export async function unprotectFcmToken(
  stored: string,
  deviceDataKeyHex?: string,
): Promise<string> {
  if (stored.startsWith('plain:')) {
    return stored.slice('plain:'.length);
  }
  if (stored.startsWith('enc:v1:')) {
    if (!deviceDataKeyHex) {
      throw new Error('DEVICE_DATA_KEY is required to decrypt stored FCM token');
    }
    const parts = stored.split(':');
    if (parts.length !== 4) {
      throw new Error('Malformed encrypted FCM token');
    }
    const iv = fromBase64Url(parts[2]!);
    const ct = fromBase64Url(parts[3]!);
    const key = await crypto.subtle.importKey(
      'raw',
      fromHex(deviceDataKeyHex),
      { name: 'AES-GCM' },
      false,
      ['decrypt'],
    );
    const pt = await crypto.subtle.decrypt({ name: 'AES-GCM', iv }, key, ct);
    return decoder.decode(pt);
  }
  return stored;
}
