import { describe, expect, it, vi } from 'vitest';
import fixtures from './fixtures/contract.json';
import { createFetchHandler } from '../src/index';
import { buildFcmDataMap, FCM_TARGET_DATA_BYTES, sendFcmDataMessage } from '../src/fcm/client';
import { clearOAuthCacheForTests, getFcmAccessToken, parseServiceAccount } from '../src/fcm/oauth';
import { validatePublishPayload } from '../src/validation/schemas';
import { createMockEnv, createTestServiceAccountJson } from './helpers/mockEnv';

describe('PushBridge v1 Wire Contract & FCM Mapping', () => {
  it('GET /health matches golden fixture and includes security headers', async () => {
    const { env } = await createMockEnv();
    const handler = createFetchHandler();
    const res = await handler(new Request('https://pushbridge.example.workers.dev/health'), env);
    expect(res.status).toBe(200);
    expect(res.headers.get('Cache-Control')).toBe('no-store');
    expect(res.headers.get('Referrer-Policy')).toBe('no-referrer');
    expect(res.headers.get('X-Content-Type-Options')).toBe('nosniff');
    expect(await res.json()).toEqual(fixtures.health);
  });

  it('PublishRequest fixture validates cleanly without mutating metadata', () => {
    const validated = validatePublishPayload(fixtures.publishRequest);
    expect(validated.title).toBe(fixtures.publishRequest.title);
    expect(validated.subtitle).toBe(fixtures.publishRequest.subtitle);
    expect(validated.channel).toBe('development');
    expect(validated.priority).toBe('high');
    expect(validated.metadata).toEqual({ job: 42 });
  });

  it('buildFcmDataMap emits Android expected string map and caps UTF-8 size <= 3000 bytes', () => {
    const emojiSubtitle = '🚀🔥✅ '.repeat(120); // 480 chars, ~1560 UTF-8 bytes
    const payload = validatePublishPayload({
      title: 'Build 🚀 completed ' + 'A'.repeat(120),
      subtitle: emojiSubtitle,
      channel: 'development',
      priority: 'urgent',
      tag: 'deploy-1',
      silent: false,
      visibility: 'private',
      progress: 100,
      progress_max: 100,
      indeterminate: false,
      group: 'builds',
      timeout: 300,
      source: 'github-actions',
    });

    const data = buildFcmDataMap('550e8400-e29b-41d4-a716-446655440002', payload);
    expect(data.v).toBe('1');
    expect(data.id).toBe('550e8400-e29b-41d4-a716-446655440002');
    expect(data.channel).toBe('development');
    expect(data.priority).toBe('urgent');
    expect(data.tag).toBe('deploy-1');
    expect(typeof data.preview).toBe('string');

    const previewParsed = JSON.parse(data.preview!) as Record<string, unknown>;
    expect(previewParsed.progress).toBe(100);
    expect(previewParsed.progress_max).toBe(100);
    expect(previewParsed.group).toBe('builds');
    expect(previewParsed.timeout).toBe(300);

    // Direct extreme multi-byte stress check on buildFcmDataMap truncation
    const hugeData = buildFcmDataMap('550e8400-e29b-41d4-a716-446655440002', {
      ...payload,
      title: '🚀'.repeat(200),
      subtitle: '🚀🔥✅ '.repeat(900),
    });
    const totalBytes = new TextEncoder().encode(JSON.stringify(hugeData)).byteLength;
    expect(totalBytes).toBeLessThanOrEqual(FCM_TARGET_DATA_BYTES);
    expect(hugeData.title).not.toContain('\uFFFD');
    expect(hugeData.subtitle).not.toContain('\uFFFD');
  });

  it('OAuth signs RS256 JWT assertion, caches token, and refreshes once on FCM 401', async () => {
    clearOAuthCacheForTests();
    const sa = parseServiceAccount(await createTestServiceAccountJson('proj-oauth'));

    let oauthCalls = 0;
    let fcmCalls = 0;
    const mockFetch = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const urlStr = typeof input === 'string' ? input : input.toString();
      if (urlStr === 'https://oauth2.googleapis.com/token') {
        oauthCalls++;
        const body = String(init?.body ?? '');
        expect(body).toContain('grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer');
        return new Response(
          JSON.stringify({ access_token: `tok-${oauthCalls}`, expires_in: 3600 }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (urlStr.startsWith('https://fcm.googleapis.com/v1/projects/proj-oauth/messages:send')) {
        fcmCalls++;
        const auth = (init?.headers as Record<string, string>)?.Authorization;
        if (fcmCalls === 1) {
          expect(auth).toBe('Bearer tok-1');
          return new Response(JSON.stringify({ error: { status: 'UNAUTHENTICATED' } }), { status: 401 });
        }
        expect(auth).toBe('Bearer tok-2');
        return new Response(JSON.stringify({ name: 'projects/proj-oauth/messages/m1' }), { status: 200 });
      }
      throw new Error(`Unexpected fetch URL: ${urlStr}`);
    });

    // Cached token reuse check
    const t1 = await getFcmAccessToken(sa, mockFetch as unknown as typeof fetch);
    const t2 = await getFcmAccessToken(sa, mockFetch as unknown as typeof fetch);
    expect(t1).toBe('tok-1');
    expect(t2).toBe('tok-1');
    expect(oauthCalls).toBe(1);

    // 401 triggers forceRefresh and second FCM attempt
    const outcome = await sendFcmDataMessage({
      serviceAccount: sa,
      fcmToken: 'device-fcm-token',
      messageId: 'msg-1',
      payload: validatePublishPayload({ title: 'Hello' }),
      fetchFn: mockFetch as unknown as typeof fetch,
    });
    expect(outcome).toEqual({ ok: true, fcmMessageName: 'projects/proj-oauth/messages/m1' });
    expect(oauthCalls).toBe(2);
    expect(fcmCalls).toBe(2);
  });
});
