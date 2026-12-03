# PushBridge Wire Contract Alignment

Audited against the completed Android client in `/app/src/main/java/com/example/`:
- `core/model/ApiModels.kt`
- `core/network/PushBridgeApiClient.kt`
- `push/PushBridgeMessagingService.kt`
- `ui/screens/SetupGuideTab.kt`
- `app/src/test/java/com/example/ApiContractTest.kt`

## Alignment Summary

| Area | Android Client | Cloudflare Worker Backend | Status |
|---|---|---|---|
| Base URL handling | HTTPS origin only, configurable in Settings (`UrlValidator.normalizeHttpsOrigin`) | No hardcoded origin; `wrangler.jsonc` uses `workers_dev: true` | Aligned |
| `GET /health` | Expects `HealthResponse(ok, version)` | Returns `{"ok":true,"version":"1"}` | Aligned |
| `POST /v1/pair` | Sends `{code, installation_id, fcm_token, name}`; decodes `{device_id, management_token}` | Consumes single-use code atomically; returns `200 {device_id, management_token}` | Aligned |
| `PATCH /v1/devices/me` | Sends `{fcm_token?, name?}` with management Bearer; expects `{ok:true}` | Updates device row; marks `fcm_token_valid=1`; returns `{ok:true}` | Aligned |
| `DELETE /v1/devices/me` | Expects `OkResponse(ok)` or empty body | Revokes device + all its publishing tokens; returns `200 {ok:true}` | Aligned |
| `GET /v1/tokens` | Expects `{"items":[TokenSummary...]}` | Returns `200 {items}` ordered newest-first, masked (`pb_…xxxx`) | Aligned |
| `POST /v1/tokens` | Sends `{name, allow_get, expires_at?, rate_per_minute?}`; decodes `TokenCreated` | Returns `201` with `TokenSummary` + one-time `token` (`pb_...`) | Aligned |
| `PATCH /v1/tokens/{id}` | Sends `{name?, enabled?, expires_at?, allow_get?, rate_per_minute?}` | Updates token for owning device only; returns `200 TokenSummary` | Aligned |
| `DELETE /v1/tokens/{id}` | Expects `{ok:true}` or empty body | Soft-revokes token for owning device; returns `200 {ok:true}` | Aligned |
| `POST/GET /v1/send` | `PublishRequest` 29 fields; decodes `{id, status:"accepted"}` (`202`) | Strict whitelist; rejects `deliver_at` (`400 UNSUPPORTED_FEATURE`) and unknown fields (`400 UNKNOWN_FIELD`) | Aligned |
| `GET /v1/messages` | Query `limit`, `cursor`; decodes `MessagePage(items, next_cursor)` | Stable `(received_at DESC, id DESC)` cursor pagination | Aligned |
| `GET /v1/messages/{id}` | Decodes `MessageRecord(id, device_id, received_at, status, payload, files)` | Owning-device check; returns full `MessageRecord` + `files` | Aligned |
| `POST /v1/messages/{id}/events` | Sends `{event, event_id, at}` | Deduplicates `(device_id, event_id)`, updates monotonic rank (`accepted < fcm_accepted/fcm_failed < received < opened < acknowledged`), returns `{ok:true}` | Aligned |
| `GET /v1/files/{id}` | Fetches with `Authorization: Bearer <management_token>` or scoped `?dl=` token | Enforces expiry, owning device or valid HMAC `?dl=` token, serves R2 bytes | Aligned |
| FCM v1 `data` map | `PushBridgeMessagingService` reads string keys `v`, `id`, `title`, `subtitle`, `channel`, `priority`, `tag`, and JSON string `preview` (`silent`, `visibility`, `progress`, `progress_max`, `indeterminate`, `group`, `timeout`, `source`) | `buildFcmDataMap` emits exact keys and keeps serialized `data` `<= 3000` UTF-8 bytes | Aligned |
| Error envelope | `ApiError(error: ErrorDetail(code, message), request_id)` + `Retry-After` header | `errorResponse` returns `{error:{code,message},request_id}` + `Retry-After` | Aligned |

## Notes & Discrepancies
- **No Android client changes required**: All DTO `@SerialName` keys, nullability rules, status enums, and Setup Guide commands (`node scripts/pair.mjs`, `pushbridge-db`, Wrangler secret names) already match the implemented Worker.
- **`deliver_at`**: Excluded from Android's `PublishRequest` in v1; explicitly rejected by the Worker with HTTP `400` and error code `UNSUPPORTED_FEATURE` so future clients fail loudly rather than silently delivering immediately.
- **Attachments**: Disabled by default (`ATTACHMENTS_ENABLED="false"`). When disabled, multipart uploads return `503` with `error.code = "attachments_disabled"`.
