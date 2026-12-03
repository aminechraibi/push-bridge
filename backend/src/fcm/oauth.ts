import { toBase64Url } from '../auth/crypto';

export interface ServiceAccount {
  project_id: string;
  client_email: string;
  private_key: string;
}

const encoder = new TextEncoder();

interface TokenCacheEntry {
  token: string;
  expiresAtMs: number;
  clientEmail: string;
}

let cachedToken: TokenCacheEntry | null = null;
let inflightRefresh: Promise<string> | null = null;

export function clearOAuthCacheForTests(): void {
  cachedToken = null;
  inflightRefresh = null;
}

export function parseServiceAccount(rawJson: string | undefined): ServiceAccount {
  if (!rawJson || rawJson.trim().length === 0) {
    throw new Error('FCM_SERVICE_ACCOUNT_JSON secret is not configured');
  }
  const parsed = JSON.parse(rawJson) as Partial<ServiceAccount>;
  if (!parsed.project_id || !parsed.client_email || !parsed.private_key) {
    throw new Error('FCM_SERVICE_ACCOUNT_JSON is missing project_id, client_email, or private_key');
  }
  return {
    project_id: parsed.project_id,
    client_email: parsed.client_email,
    private_key: parsed.private_key,
  };
}

function pemToPkcs8Bytes(pem: string): Uint8Array {
  const b64 = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, '')
    .replace(/-----END PRIVATE KEY-----/g, '')
    .replace(/\s+/g, '');
  const binary = atob(b64);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

async function signJwtAssertion(sa: ServiceAccount, nowSec: number): Promise<string> {
  const header = toBase64Url(encoder.encode(JSON.stringify({ alg: 'RS256', typ: 'JWT' })));
  const claim = toBase64Url(
    encoder.encode(
      JSON.stringify({
        iss: sa.client_email,
        scope: 'https://www.googleapis.com/auth/firebase.messaging',
        aud: 'https://oauth2.googleapis.com/token',
        iat: nowSec,
        exp: nowSec + 3600,
      }),
    ),
  );
  const signingInput = `${header}.${claim}`;
  const key = await crypto.subtle.importKey(
    'pkcs8',
    pemToPkcs8Bytes(sa.private_key),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const sig = new Uint8Array(
    await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, encoder.encode(signingInput)),
  );
  return `${signingInput}.${toBase64Url(sig)}`;
}

export async function getFcmAccessToken(
  sa: ServiceAccount,
  fetchFn: typeof fetch = fetch,
  forceRefresh = false,
): Promise<string> {
  const nowMs = Date.now();
  if (
    !forceRefresh &&
    cachedToken &&
    cachedToken.clientEmail === sa.client_email &&
    cachedToken.expiresAtMs - 120_000 > nowMs
  ) {
    return cachedToken.token;
  }

  if (inflightRefresh && !forceRefresh) {
    return inflightRefresh;
  }

  inflightRefresh = (async () => {
    const assertion = await signJwtAssertion(sa, Math.floor(Date.now() / 1000));
    const body = new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion,
    });
    const res = await fetchFn('https://oauth2.googleapis.com/token', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: body.toString(),
    });
    if (!res.ok) {
      throw new Error(`OAuth token exchange failed (${res.status})`);
    }
    const json = (await res.json()) as { access_token?: string; expires_in?: number };
    if (!json.access_token) {
      throw new Error('OAuth token response missing access_token');
    }
    cachedToken = {
      token: json.access_token,
      expiresAtMs: Date.now() + (json.expires_in ?? 3600) * 1000,
      clientEmail: sa.client_email,
    };
    return json.access_token;
  })();

  try {
    return await inflightRefresh;
  } finally {
    inflightRefresh = null;
  }
}
