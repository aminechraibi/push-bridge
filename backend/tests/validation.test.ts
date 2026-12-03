import { describe, expect, it } from 'vitest';
import { ApiHttpError } from '../src/types';
import {
  MAX_GET_QUERY_BYTES,
  MAX_IMAGE_BYTES,
  MAX_JSON_BYTES,
  parseGetSendParams,
  parseJsonBody,
  parseMultipartSend,
  validatePublishPayload,
} from '../src/validation/schemas';

describe('PushBridge Request & Payload Validation', () => {
  it('rejects unknown fields and unsupported deliver_at loudly', () => {
    expect(() => validatePublishPayload({ title: 'Hi', hacker_field: 1 })).toThrowError(ApiHttpError);
    try {
      validatePublishPayload({ title: 'Hi', hacker_field: 1 });
    } catch (e) {
      expect((e as ApiHttpError).status).toBe(400);
      expect((e as ApiHttpError).code).toBe('UNKNOWN_FIELD');
    }

    try {
      validatePublishPayload({ title: 'Hi', deliver_at: '2026-12-04T00:00:00Z' });
      throw new Error('Expected throw');
    } catch (e) {
      expect((e as ApiHttpError).status).toBe(400);
      expect((e as ApiHttpError).code).toBe('UNSUPPORTED_FEATURE');
    }
  });

  it('requires valid title, HTTPS-only URLs, and progress_max with progress', () => {
    expect(() => validatePublishPayload({})).toThrowError(ApiHttpError);
    expect(() => validatePublishPayload({ title: '   ' })).toThrowError(ApiHttpError);
    expect(() => validatePublishPayload({ title: 'Test', url: 'http://insecure.example.com' })).toThrowError(
      ApiHttpError,
    );
    expect(() =>
      validatePublishPayload({ title: 'Test', image: 'javascript:alert(1)' }),
    ).toThrowError(ApiHttpError);

    try {
      validatePublishPayload({ title: 'Build', progress: 40 });
      throw new Error('Expected throw');
    } catch (e) {
      expect((e as ApiHttpError).code).toBe('INVALID_PROGRESS');
    }

    const ok = validatePublishPayload({ title: 'Build', progress: 40, progress_max: 100 });
    expect(ok.progress).toBe(40);
    expect(ok.progress_max).toBe(100);
  });

  it('rejects conflicting URL and file part in multipart mode', () => {
    expect(() =>
      validatePublishPayload(
        { title: 'Pic', image: 'https://cdn.example.com/a.png' },
        { hasImageFile: true },
      ),
    ).toThrowError(ApiHttpError);
  });

  it('enforces 16 KiB JSON cap and 2 KiB GET query cap', async () => {
    const hugeBody = JSON.stringify({ title: 'Big', message: 'x'.repeat(MAX_JSON_BYTES + 100) });
    const req = new Request('https://pushbridge.example.workers.dev/v1/send', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: hugeBody,
    });
    await expect(parseJsonBody(req, MAX_JSON_BYTES)).rejects.toMatchObject({
      status: 413,
      code: 'PAYLOAD_TOO_LARGE',
    });

    const hugeUrl = new URL(
      `https://pushbridge.example.workers.dev/v1/send?token=pb_123&title=Hi&message=${'a'.repeat(MAX_GET_QUERY_BYTES + 20)}`,
    );
    expect(() => parseGetSendParams(hugeUrl)).toThrowError(ApiHttpError);
  });

  it('returns 503 attachments_disabled when file uploads are disabled', async () => {
    const form = new FormData();
    form.set('title', 'Upload test');
    const pngBytes = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
    form.set('image', new File([pngBytes], 'pic.png', { type: 'image/png' }));

    const req = new Request('https://pushbridge.example.workers.dev/v1/send', {
      method: 'POST',
      body: form,
    });
    await expect(parseMultipartSend(req, false)).rejects.toMatchObject({
      status: 503,
      code: 'attachments_disabled',
    });
  });

  it('validates magic bytes, image 1 MiB cap, and blocks executable attachments', async () => {
    // Fake PNG with bad magic bytes
    const badForm = new FormData();
    badForm.set('title', 'Bad img');
    badForm.set('image', new File([new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8])], 'evil.png', { type: 'image/png' }));
    const badReq = new Request('https://pushbridge.example.workers.dev/v1/send', {
      method: 'POST',
      body: badForm,
    });
    await expect(parseMultipartSend(badReq, true)).rejects.toMatchObject({
      status: 415,
      code: 'UNSUPPORTED_MEDIA_TYPE',
    });

    // Oversized image > 1 MiB
    const bigForm = new FormData();
    bigForm.set('title', 'Huge img');
    const bigPng = new Uint8Array(MAX_IMAGE_BYTES + 10);
    bigPng.set([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
    bigForm.set('image', new File([bigPng], 'big.png', { type: 'image/png' }));
    const bigReq = new Request('https://pushbridge.example.workers.dev/v1/send', {
      method: 'POST',
      body: bigForm,
    });
    await expect(parseMultipartSend(bigReq, true)).rejects.toMatchObject({
      status: 413,
      code: 'FILE_TOO_LARGE',
    });

    // Executable APK rejected
    const apkForm = new FormData();
    apkForm.set('title', 'APK attach');
    apkForm.set(
      'attachment',
      new File([new Uint8Array([0x50, 0x4b, 0x03, 0x04])], 'app.apk', {
        type: 'application/vnd.android.package-archive',
      }),
    );
    const apkReq = new Request('https://pushbridge.example.workers.dev/v1/send', {
      method: 'POST',
      body: apkForm,
    });
    await expect(parseMultipartSend(apkReq, true)).rejects.toMatchObject({
      status: 415,
      code: 'UNSUPPORTED_MEDIA_TYPE',
    });
  });
});
