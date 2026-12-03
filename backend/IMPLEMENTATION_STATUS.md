# Implementation Status — PushBridge Backend

## Completed
- **Contract Verification**: Audited Android `ApiModels.kt`, `PushBridgeApiClient.kt`, `PushBridgeMessagingService.kt`, `SetupGuideTab.kt`, and `ApiContractTest.kt` (`backend/CONTRACT_ALIGNMENT.md`). No Android changes needed.
- **Project & Database Schema**: `package.json`, real `npm`-generated `package-lock.json`, `tsconfig.json`, `wrangler.jsonc`, `.dev.vars.example`, `.gitignore`, and D1 migration `migrations/0001_initial.sql`.
- **Worker Core**:
  - `src/auth/`: CSPRNG `mg_`/`pb_`/128-bit pairing codes, HMAC-SHA256 hashing (`TOKEN_PEPPER`), constant-time comparisons, optional AES-256-GCM `DEVICE_DATA_KEY` protection, admin/management/publisher middlewares (`pb_` vs management separation, `allow_get` gate, per-token rate limiting).
  - `src/validation/`: Strict 29-field whitelist, `deliver_at` rejection (`400 UNSUPPORTED_FEATURE`), 16 KiB JSON / 2 KiB GET caps, multipart magic-byte image & executable-block checks, `503 attachments_disabled` guard.
  - `src/fcm/`: Web Crypto RS256 OAuth2 service-account client with isolate token caching, `401` single-refresh retry, `buildFcmDataMap` (`<= 3000` UTF-8 bytes), `UNREGISTERED` / `429` / `5xx` classification.
  - `src/storage/` & `src/jobs/`: Atomic single-use pairing code consumption, idempotency hash + `409` conflict guard, cursor pagination, monotonic receipt ranking, optional R2 upload/download + HMAC `?dl=` tokens, and 5-minute cron retry/retention cleanup.
  - `src/routes/` & `src/index.ts`: All v1 REST routes wired with security headers and `{error, request_id}` envelope.
- **Scripts, Spec & Tests**: `scripts/pair.mjs`, `scripts/smoke.mjs`, `openapi.yaml`, `README.md`, `DEPLOYMENT.md`, golden fixtures (`tests/fixtures/contract.json`), and Vitest suites (`tests/{contract,validation,worker}.test.ts`).

## Verification Scope
- Local TypeScript typecheck and Vitest suites run against an in-memory D1/R2 test double and Web Crypto RSA-signed mocked `fetch` for FCM HTTP v1 / OAuth2.
- **Not executed in build container**: Remote `wrangler d1 create`, `wrangler d1 migrations apply --remote`, `wrangler deploy`, and live Android device end-to-end push verification require your Cloudflare and Firebase credentials.
