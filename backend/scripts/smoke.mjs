#!/usr/bin/env node
/**
 * Smoke test against a local or deployed PushBridge Worker:
 * 1. GET /health
 * 2. POST /v1/send using PUSHBRIDGE_PUBLISHER_TOKEN
 *
 * Usage:
 *   PUSHBRIDGE_PUBLISHER_TOKEN=pb_... node scripts/smoke.mjs https://pushbridge.<acct>.workers.dev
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
  const origin = normalizeWorkerOrigin(process.argv[2] || process.env.PUSHBRIDGE_URL);
  const publisherToken = process.env.PUSHBRIDGE_PUBLISHER_TOKEN?.trim();

  if (!origin) {
    console.error('Usage: node scripts/smoke.mjs <https://your-worker.workers.dev>');
    process.exit(1);
  }

  // 1. Health check (unauthenticated)
  const healthRes = await fetch(`${origin}/health`);
  const healthJson = await healthRes.json().catch(() => null);
  console.log(`GET /health -> ${healthRes.status}`, healthJson);
  if (!healthRes.ok || !healthJson?.ok) {
    process.exit(1);
  }

  if (!publisherToken) {
    console.log('PUSHBRIDGE_PUBLISHER_TOKEN not set; skipping authenticated POST /v1/send check.');
    return;
  }

  if (!publisherToken.startsWith('pb_')) {
    console.error('ERROR: PUSHBRIDGE_PUBLISHER_TOKEN must start with pb_');
    process.exit(1);
  }

  const idemKey = `smoke-${Date.now()}`;
  const sendRes = await fetch(`${origin}/v1/send`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${publisherToken}`,
      'Content-Type': 'application/json; charset=utf-8',
      'Idempotency-Key': idemKey,
    },
    body: JSON.stringify({
      title: 'PushBridge smoke test',
      subtitle: 'Triggered from backend/scripts/smoke.mjs',
      message: 'If you see this notification on Android, Worker -> D1 -> FCM v1 -> Android works end-to-end.',
      channel: 'development',
      priority: 'normal',
      source: 'smoke.mjs',
    }),
  });

  const sendBody = await sendRes.json().catch(() => null);
  console.log(`POST /v1/send -> ${sendRes.status}`, sendBody);
  if (!sendRes.ok) {
    process.exit(1);
  }
  console.log(`Accepted message ID: ${sendBody.id} (verify arrival on your paired Android device).`);
}

main().catch((err) => {
  console.error(`Smoke check failed: ${err instanceof Error ? err.message : String(err)}`);
  process.exit(1);
});
