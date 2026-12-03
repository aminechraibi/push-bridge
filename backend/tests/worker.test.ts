import { describe, expect, it } from 'vitest';
import { hashSecret } from '../src/auth/crypto';
import { createFetchHandler } from '../src/index';
import { runScheduledMaintenance } from '../src/jobs/cleanup_retry';
import { createMockEnv } from './helpers/mockEnv';

const ORIGIN = 'https://pushbridge.example.workers.dev';

function createFcmMockFetch(behavior?: {
  onFcm?: (callCount: number) => Response | Promise<Response>;
}) {
  let fcmCall = 0;
  return async (input: RequestInfo | URL): Promise<Response> => {
    const urlStr = typeof input === 'string' ? input : input.toString();
    if (urlStr === 'https://oauth2.googleapis.com/token') {
      return new Response(JSON.stringify({ access_token: 'mock-access-token', expires_in: 3600 }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    }
    if (urlStr.startsWith('https://fcm.googleapis.com/v1/projects/')) {
      fcmCall++;
      if (behavior?.onFcm) {
        return behavior.onFcm(fcmCall);
      }
      return new Response(JSON.stringify({ name: `projects/test/messages/${fcmCall}` }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    }
    throw new Error(`Unexpected outbound fetch in test: ${urlStr}`);
  };
}

async function pairHelper(
  handler: ReturnType<typeof createFetchHandler>,
  env: Parameters<ReturnType<typeof createFetchHandler>>[1],
  deviceName = 'Pixel 8',
) {
  const codeRes = await handler(
    new Request(`${ORIGIN}/v1/admin/pairing-codes`, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${env.ADMIN_TOKEN}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ name: deviceName }),
    }),
    env,
  );
  expect(codeRes.status).toBe(201);
  const { code } = (await codeRes.json()) as { code: string };

  const pairRes = await handler(
    new Request(`${ORIGIN}/v1/pair`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        code,
        installation_id: crypto.randomUUID(),
        fcm_token: `fcm-token-${deviceName}`,
        name: deviceName,
      }),
    }),
    env,
  );
  expect(pairRes.status).toBe(200);
  return (await pairRes.json()) as { device_id: string; management_token: string };
}

async function createPublisherTokenHelper(
  handler: ReturnType<typeof createFetchHandler>,
  env: Parameters<ReturnType<typeof createFetchHandler>>[1],
  mgmtToken: string,
  opts: { name?: string; allow_get?: boolean; expires_at?: string | null; rate_per_minute?: number | null } = {},
) {
  const res = await handler(
    new Request(`${ORIGIN}/v1/tokens`, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${mgmtToken}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        name: opts.name ?? 'CI',
        allow_get: opts.allow_get ?? false,
        expires_at: opts.expires_at ?? null,
        rate_per_minute: opts.rate_per_minute ?? null,
      }),
    }),
    env,
  );
  expect(res.status).toBe(201);
  return (await res.json()) as { id: string; token: string; masked_token: string };
}

describe('PushBridge Worker Integration', () => {
  it('enforces single-use pairing codes, prevents replay/concurrency races, and protects admin route', async () => {
    const { env } = await createMockEnv();
    const handler = createFetchHandler(createFcmMockFetch() as typeof fetch);

    // Unauthenticated admin request fails
    const unauth = await handler(
      new Request(`${ORIGIN}/v1/admin/pairing-codes`, { method: 'POST', body: '{}' }),
      env,
    );
    expect(unauth.status).toBe(401);

    // Create pairing code
    const codeRes = await handler(
      new Request(`${ORIGIN}/v1/admin/pairing-codes`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${env.ADMIN_TOKEN}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ name: 'Race Phone' }),
      }),
      env,
    );
    const { code } = (await codeRes.json()) as { code: string };

    // Concurrent pair attempts -> exactly 1 succeeds, 1 fails
    const makePairReq = (idx: number) =>
      handler(
        new Request(`${ORIGIN}/v1/pair`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            code,
            installation_id: `inst-${idx}`,
            fcm_token: `fcm-${idx}`,
            name: `Phone-${idx}`,
          }),
        }),
        env,
      );

    const [r1, r2] = await Promise.all([makePairReq(1), makePairReq(2)]);
    const statuses = [r1.status, r2.status].sort();
    expect(statuses).toEqual([200, 401]);

    // Replay also fails
    const r3 = await makePairReq(3);
    expect(r3.status).toBe(401);
  });

  it('enforces token separation (mg_ vs pb_), device isolation, and token lifecycle', async () => {
    const { env } = await createMockEnv();
    const handler = createFetchHandler(createFcmMockFetch() as typeof fetch);

    const devA = await pairHelper(handler, env, 'Device A');
    const devB = await pairHelper(handler, env, 'Device B');
    const tokA = await createPublisherTokenHelper(handler, env, devA.management_token, {
      name: 'CI-A',
      allow_get: false,
      rate_per_minute: 2,
    });

    expect(tokA.token.startsWith('pb_')).toBe(true);
    expect(tokA.masked_token).toMatch(/^pb_…/);

    // List tokens shows masked_token only, never full secret
    const listRes = await handler(
      new Request(`${ORIGIN}/v1/tokens`, {
        headers: { Authorization: `Bearer ${devA.management_token}` },
      }),
      env,
    );
    expect(listRes.status).toBe(200);
    const listJson = (await listRes.json()) as { items: Array<Record<string, unknown>> };
    expect(listJson.items).toHaveLength(1);
    expect(listJson.items[0]?.token).toBeUndefined();

    // Management token cannot publish
    const mgmtSend = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${devA.management_token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ title: 'Blocked' }),
      }),
      env,
    );
    expect(mgmtSend.status).toBe(401);

    // Publisher token cannot access management endpoints
    const pubMgmt = await handler(
      new Request(`${ORIGIN}/v1/tokens`, {
        headers: { Authorization: `Bearer ${tokA.token}` },
      }),
      env,
    );
    expect(pubMgmt.status).toBe(401);

    // Cross-device isolation: Device B cannot patch/delete Device A's token
    const crossPatch = await handler(
      new Request(`${ORIGIN}/v1/tokens/${tokA.id}`, {
        method: 'PATCH',
        headers: {
          Authorization: `Bearer ${devB.management_token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ enabled: false }),
      }),
      env,
    );
    expect(crossPatch.status).toBe(404);

    // GET /v1/send blocked when allow_get is false
    const getBlocked = await handler(
      new Request(`${ORIGIN}/v1/send?token=${encodeURIComponent(tokA.token)}&title=Hi`),
      env,
    );
    expect(getBlocked.status).toBe(403);
    expect(((await getBlocked.json()) as { error: { code: string } }).error.code).toBe('GET_DISABLED');

    // Enable allow_get via PATCH and test GET /v1/send + per-token rate limit (2/min)
    const patchAllowGet = await handler(
      new Request(`${ORIGIN}/v1/tokens/${tokA.id}`, {
        method: 'PATCH',
        headers: {
          Authorization: `Bearer ${devA.management_token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ allow_get: true }),
      }),
      env,
    );
    expect(patchAllowGet.status).toBe(200);

    const getOk1 = await handler(
      new Request(`${ORIGIN}/v1/send?token=${encodeURIComponent(tokA.token)}&title=Get1`),
      env,
    );
    expect(getOk1.status).toBe(202);

    const postOk2 = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${tokA.token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ title: 'Post2' }),
      }),
      env,
    );
    expect(postOk2.status).toBe(202);

    // 3rd request in same minute hits rate limit 429 with Retry-After
    const rateLimited = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${tokA.token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ title: 'Post3' }),
      }),
      env,
    );
    expect(rateLimited.status).toBe(429);
    expect(Number(rateLimited.headers.get('Retry-After'))).toBeGreaterThanOrEqual(1);

    // Disable token -> 403 TOKEN_DISABLED (note rate check comes after enabled check)
    await handler(
      new Request(`${ORIGIN}/v1/tokens/${tokA.id}`, {
        method: 'PATCH',
        headers: {
          Authorization: `Bearer ${devA.management_token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ enabled: false }),
      }),
      env,
    );
    const disabledSend = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${tokA.token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ title: 'Disabled' }),
      }),
      env,
    );
    expect(disabledSend.status).toBe(403);

    // Expired token -> 401 TOKEN_EXPIRED
    const expiredTok = await createPublisherTokenHelper(handler, env, devA.management_token, {
      name: 'Old',
      expires_at: '2020-01-01T00:00:00Z',
    });
    const expiredSend = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${expiredTok.token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ title: 'Expired' }),
      }),
      env,
    );
    expect(expiredSend.status).toBe(401);

    // Revoke Device A -> both management token and remaining publisher tokens fail
    const activeTok = await createPublisherTokenHelper(handler, env, devA.management_token, {
      name: 'Live',
    });
    const delRes = await handler(
      new Request(`${ORIGIN}/v1/devices/me`, {
        method: 'DELETE',
        headers: { Authorization: `Bearer ${devA.management_token}` },
      }),
      env,
    );
    expect(delRes.status).toBe(200);

    const postRevokeMgmt = await handler(
      new Request(`${ORIGIN}/v1/messages`, {
        headers: { Authorization: `Bearer ${devA.management_token}` },
      }),
      env,
    );
    expect(postRevokeMgmt.status).toBe(401);

    const postRevokePub = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${activeTok.token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ title: 'After device revoke' }),
      }),
      env,
    );
    expect(postRevokePub.status).toBe(401);
  });

  it('handles idempotency deduplication, 409 conflict, cursor pagination, and monotonic receipts', async () => {
    const { env } = await createMockEnv();
    let fcmSendCount = 0;
    const handler = createFetchHandler(
      createFcmMockFetch({
        onFcm: () => {
          fcmSendCount++;
          return new Response(JSON.stringify({ name: `projects/test/messages/${fcmSendCount}` }), {
            status: 200,
          });
        },
      }) as typeof fetch,
    );

    const dev = await pairHelper(handler, env, 'Pixel Inbox');
    const devB = await pairHelper(handler, env, 'Other Phone');
    const tok = await createPublisherTokenHelper(handler, env, dev.management_token);

    // Same Idempotency-Key + same payload -> returns same message ID, only 1 FCM send
    const send1 = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${tok.token}`,
          'Content-Type': 'application/json',
          'Idempotency-Key': 'deploy-42',
        },
        body: JSON.stringify({ title: 'Deploy 42' }),
      }),
      env,
    );
    expect(send1.status).toBe(202);
    const s1 = (await send1.json()) as { id: string; status: string };

    const send1Dup = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${tok.token}`,
          'Content-Type': 'application/json',
          'Idempotency-Key': 'deploy-42',
        },
        body: JSON.stringify({ title: 'Deploy 42' }),
      }),
      env,
    );
    expect(send1Dup.status).toBe(202);
    expect(await send1Dup.json()).toEqual(s1);
    expect(fcmSendCount).toBe(1);

    // Same Idempotency-Key + different payload -> 409 IDEMPOTENCY_CONFLICT
    const conflict = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${tok.token}`,
          'Content-Type': 'application/json',
          'Idempotency-Key': 'deploy-42',
        },
        body: JSON.stringify({ title: 'Deploy 42 CHANGED' }),
      }),
      env,
    );
    expect(conflict.status).toBe(409);

    // Send 2 more distinct messages to test pagination (total 3 messages)
    for (const title of ['Msg 2', 'Msg 3']) {
      await new Promise((r) => setTimeout(r, 2));
      const res = await handler(
        new Request(`${ORIGIN}/v1/send`, {
          method: 'POST',
          headers: { Authorization: `Bearer ${tok.token}`, 'Content-Type': 'application/json' },
          body: JSON.stringify({ title }),
        }),
        env,
      );
      expect(res.status).toBe(202);
    }

    const page1Res = await handler(
      new Request(`${ORIGIN}/v1/messages?limit=2`, {
        headers: { Authorization: `Bearer ${dev.management_token}` },
      }),
      env,
    );
    expect(page1Res.status).toBe(200);
    const page1 = (await page1Res.json()) as {
      items: Array<{ id: string; payload: { title: string } }>;
      next_cursor: string | null;
    };
    expect(page1.items).toHaveLength(2);
    expect(page1.next_cursor).toBeTruthy();

    const page2Res = await handler(
      new Request(`${ORIGIN}/v1/messages?limit=2&cursor=${encodeURIComponent(page1.next_cursor!)}`, {
        headers: { Authorization: `Bearer ${dev.management_token}` },
      }),
      env,
    );
    const page2 = (await page2Res.json()) as {
      items: Array<{ id: string; payload: { title: string } }>;
      next_cursor: string | null;
    };
    expect(page2.items).toHaveLength(1);
    expect(page2.next_cursor).toBeNull();

    // Cross-device message read blocked (404)
    const crossMsg = await handler(
      new Request(`${ORIGIN}/v1/messages/${s1.id}`, {
        headers: { Authorization: `Bearer ${devB.management_token}` },
      }),
      env,
    );
    expect(crossMsg.status).toBe(404);

    // Out-of-order receipt ranking: acknowledged must not regress to received
    const ackRes = await handler(
      new Request(`${ORIGIN}/v1/messages/${s1.id}/events`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${dev.management_token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          event: 'acknowledged',
          event_id: 'evt-ack',
          at: '2026-12-03T12:10:00Z',
        }),
      }),
      env,
    );
    expect(ackRes.status).toBe(200);

    const lateRecvRes = await handler(
      new Request(`${ORIGIN}/v1/messages/${s1.id}/events`, {
        method: 'POST',
        headers: {
          Authorization: `Bearer ${dev.management_token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          event: 'received',
          event_id: 'evt-recv',
          at: '2026-12-03T12:01:00Z',
        }),
      }),
      env,
    );
    expect(lateRecvRes.status).toBe(200);

    const msgDetail = (await (
      await handler(
        new Request(`${ORIGIN}/v1/messages/${s1.id}`, {
          headers: { Authorization: `Bearer ${dev.management_token}` },
        }),
        env,
      )
    ).json()) as { status: string };
    expect(msgDetail.status).toBe('acknowledged');
  });

  it('handles FCM 429/5xx transient retry via cron and FCM UNREGISTERED token invalidation', async () => {
    const { env, db } = await createMockEnv();
    let mode: 'transient' | 'ok' | 'unregistered' = 'transient';
    const mockFetch = createFcmMockFetch({
      onFcm: () => {
        if (mode === 'transient') {
          return new Response(JSON.stringify({ error: { status: 'UNAVAILABLE' } }), {
            status: 429,
            headers: { 'Retry-After': '15' },
          });
        }
        if (mode === 'unregistered') {
          return new Response(
            JSON.stringify({ error: { details: [{ errorCode: 'UNREGISTERED' }] } }),
            { status: 404 },
          );
        }
        return new Response(JSON.stringify({ name: 'projects/test/messages/retried' }), { status: 200 });
      },
    }) as typeof fetch;

    const handler = createFetchHandler(mockFetch);
    const dev = await pairHelper(handler, env, 'Retry Phone');
    const tok = await createPublisherTokenHelper(handler, env, dev.management_token);

    // 1. Transient 429 -> Worker returns 503 with Retry-After and schedules retry
    const transientRes = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${tok.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ title: 'Will Retry' }),
      }),
      env,
    );
    expect(transientRes.status).toBe(503);
    expect(transientRes.headers.get('Retry-After')).toBe('15');
    expect(db.messages).toHaveLength(1);
    const storedMsg = db.messages[0]!;
    expect(storedMsg.status).toBe('fcm_failed');

    // Make retry due immediately and run scheduled maintenance with healthy FCM
    storedMsg.next_retry_at = new Date(Date.now() - 1000).toISOString();
    mode = 'ok';
    const cronRes = await runScheduledMaintenance(env, mockFetch);
    expect(cronRes.retried).toBe(1);
    expect(db.messages[0]!.status).toBe('fcm_accepted');

    // 2. UNREGISTERED -> returns 410 and invalidates device fcm_token_valid
    mode = 'unregistered';
    const unregRes = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${tok.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ title: 'Gone App' }),
      }),
      env,
    );
    expect(unregRes.status).toBe(410);
    expect(db.devices[0]!.fcm_token_valid).toBe(0);

    // Subsequent send short-circuits with 410 until device refreshes token via PATCH /v1/devices/me
    const blockedRes = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${tok.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ title: 'Still Gone' }),
      }),
      env,
    );
    expect(blockedRes.status).toBe(410);

    mode = 'ok';
    const refreshRes = await handler(
      new Request(`${ORIGIN}/v1/devices/me`, {
        method: 'PATCH',
        headers: {
          Authorization: `Bearer ${dev.management_token}`,
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({ fcm_token: 'fresh-fcm-token-123' }),
      }),
      env,
    );
    expect(refreshRes.status).toBe(200);
    expect(db.devices[0]!.fcm_token_valid).toBe(1);
  });

  it('supports optional R2 multipart uploads, authorized downloads, scoped dl token, and cron pruning', async () => {
    const { env, db, r2 } = await createMockEnv({ ATTACHMENTS_ENABLED: 'true' });
    const handler = createFetchHandler(createFcmMockFetch() as typeof fetch);

    const devA = await pairHelper(handler, env, 'R2 Phone');
    const devB = await pairHelper(handler, env, 'Other Phone');
    const tokA = await createPublisherTokenHelper(handler, env, devA.management_token);

    const form = new FormData();
    form.set('title', 'Chart attached');
    const pngBytes = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 1, 2, 3]);
    form.set('image', new File([pngBytes], 'chart.png', { type: 'image/png' }));

    const sendRes = await handler(
      new Request(`${ORIGIN}/v1/send`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${tokA.token}` },
        body: form,
      }),
      env,
    );
    expect(sendRes.status).toBe(202);
    const { id: msgId } = (await sendRes.json()) as { id: string };

    const msgRes = await handler(
      new Request(`${ORIGIN}/v1/messages/${msgId}`, {
        headers: { Authorization: `Bearer ${devA.management_token}` },
      }),
      env,
    );
    const msgRecord = (await msgRes.json()) as { files: Array<{ id: string; mime: string }> };
    expect(msgRecord.files).toHaveLength(1);
    const fileId = msgRecord.files[0]!.id;
    expect(msgRecord.files[0]!.mime).toBe('image/png');
    expect(r2.objects.size).toBe(1);

    // Cross-device access blocked
    const crossFile = await handler(
      new Request(`${ORIGIN}/v1/files/${fileId}`, {
        headers: { Authorization: `Bearer ${devB.management_token}` },
      }),
      env,
    );
    expect(crossFile.status).toBe(403);

    // Owning device download succeeds
    const ownFile = await handler(
      new Request(`${ORIGIN}/v1/files/${fileId}`, {
        headers: { Authorization: `Bearer ${devA.management_token}` },
      }),
      env,
    );
    expect(ownFile.status).toBe(200);
    expect(ownFile.headers.get('Content-Type')).toBe('image/png');

    // Valid scoped ?dl= token succeeds; invalid ?dl= fails
    const futureExp = Math.floor(Date.now() / 1000) + 120;
    const dlSig = await hashSecret(`file:${fileId}:${futureExp}`, env.TOKEN_PEPPER);
    const dlOk = await handler(
      new Request(`${ORIGIN}/v1/files/${fileId}?dl=${futureExp}.${dlSig}`),
      env,
    );
    expect(dlOk.status).toBe(200);

    const dlBad = await handler(
      new Request(`${ORIGIN}/v1/files/${fileId}?dl=${futureExp}.deadbeef`),
      env,
    );
    expect(dlBad.status).toBe(401);

    // Expire file & age message beyond 30 days -> cron maintenance cleans R2 + D1 rows
    db.files[0]!.expires_at = '2020-01-01T00:00:00Z';
    db.messages[0]!.received_at = '2020-01-01T00:00:00Z';
    const cleanup = await runScheduledMaintenance(env);
    expect(cleanup.prunedFiles).toBe(1);
    expect(cleanup.prunedMessages).toBe(1);
    expect(r2.objects.size).toBe(0);
    expect(db.files).toHaveLength(0);
    expect(db.messages).toHaveLength(0);
  });
});
