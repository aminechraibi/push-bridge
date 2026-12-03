#!/usr/bin/env node
/**
 * Generate a single-use, 10-minute PushBridge pairing code via POST /v1/admin/pairing-codes.
 *
 * Usage:
 *   PUSHBRIDGE_ADMIN_TOKEN=<secret> node scripts/pair.mjs https://pushbridge.<acct>.workers.dev [optional-label]
 */

function normalizeWorkerOrigin(raw) {
  if (!raw) return null;
  let parsed;
  try {
    parsed = new URL(raw.trim());
  } catch {
    return null;
  }
  const isLocal = parsed.hostname === 'localhost' || parsed.hostname === '127.0.0.1';
  if (parsed.protocol !== 'https:' && !(isLocal && parsed.protocol === 'http:')) {
    return null;
  }
  if (parsed.username || parsed.password || parsed.search || parsed.hash) {
    return null;
  }
  if (parsed.pathname && parsed.pathname !== '/') {
    return null;
  }
  return `${parsed.protocol}//${parsed.host}`;
}

async function main() {
  const args = process.argv.slice(2);
  const originArg = args[0] || process.env.PUSHBRIDGE_URL;
  const labelArg = args.slice(1).join(' ').trim() || 'Android Device';
  const adminToken = process.env.PUSHBRIDGE_ADMIN_TOKEN?.trim();

  const origin = normalizeWorkerOrigin(originArg);
  if (!origin) {
    console.error('Usage: node scripts/pair.mjs <https://your-worker.workers.dev> [device-label]');
    console.error('Or set PUSHBRIDGE_URL. Only https:// origins (or http://localhost for local dev) are allowed.');
    process.exit(1);
  }

  if (!adminToken) {
    console.error('ERROR: PUSHBRIDGE_ADMIN_TOKEN environment variable is required.');
    console.error('POSIX:      export PUSHBRIDGE_ADMIN_TOKEN="your-admin-token"');
    console.error('PowerShell: $env:PUSHBRIDGE_ADMIN_TOKEN="your-admin-token"');
    process.exit(1);
  }

  const res = await fetch(`${origin}/v1/admin/pairing-codes`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${adminToken}`,
      'Content-Type': 'application/json; charset=utf-8',
    },
    body: JSON.stringify({ name: labelArg }),
  });

  const text = await res.text();
  let json;
  try {
    json = JSON.parse(text);
  } catch {
    json = null;
  }

  if (!res.ok) {
    const code = json?.error?.code ?? `HTTP_${res.status}`;
    const msg = json?.error?.message ?? (text || res.statusText);
    console.error(`Pairing code creation failed (${res.status} ${code}): ${msg}`);
    process.exit(1);
  }

  console.log('Pairing code created (single-use, expires in 10 minutes):');
  console.log(`  Code:       ${json.code}`);
  console.log(`  Expires at: ${json.expires_at}`);
  console.log('Enter this code in the Android app under Settings > Device & Pairing.');
}

main().catch((err) => {
  console.error(`Request failed: ${err instanceof Error ? err.message : String(err)}`);
  process.exit(1);
});
