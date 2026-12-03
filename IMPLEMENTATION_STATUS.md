# PushBridge Android — Implementation Status

## Completed Phases (A0 & A1)

### Phase A0 — Scaffold, Navigation, Settings, DTOs
- **Application & Theme**: `com.pushbridge.app` (`namespace = "com.example"`), `minSdk = 26`, custom adaptive launcher icon (`ic_launcher`), bundled Google Fonts (`Space Grotesk`, `Plus Jakarta Sans`, `JetBrains Mono`), Material 3 light/dark/system theme, edge-to-edge `WindowInsets`.
- **v1 API DTOs (`core/model/ApiModels.kt`)**: Exact `@SerialName` mappings for `HealthResponse`, `PairRequest`, `PairResponse`, `DevicePatch`, `TokenCreate`, `TokenPatch`, `TokenSummary`, `TokenCreated`, `TokenList`, `PublishRequest`, `SendResponse`, `NotificationAction`, `FcmPreview`, `MessageRecord`, `MessagePage`, `FileDescriptor`, `ReceiptRequest`, `ApiError`, `OkResponse`, plus strict `UrlValidator`.
- **Adaptive Navigation (`ui/navigation/PushBridgeNav.kt`)**: Type-safe Navigation Compose routes (`InboxRoute`, `BuilderRoute`, `SettingsRoute`, `OnboardingRoute`), `NavigationBar` on compact screens and `NavigationRail` on wide screens.
- **Settings (All 8 Mandatory Tabs)**:
  1. `Connection` — HTTPS Worker URL, `GET /health` test, API v1, pairing status, device ID copy, masked FCM status, sync/error diagnostics, timeouts, endpoints, read-only Firebase client config, redacted diagnostics copy, hostname-change wipe isolation.
  2. `Device & Pairing` — Device name `PATCH /v1/devices/me`, pairing code, FCM refresh/sync, `DELETE /v1/devices/me` unpair with offline fallback warning.
  3. `Notifications` — Pre-created channels (`pb_urgent`, `pb_high`, `pb_normal`, `pb_low`, `pb_silent`), Android system channel settings link, default priority, sound/vibration, quiet hours, lock-screen privacy.
  4. `API & Tokens` — Token creation, one-time reveal dialog, `allow_get` opt-in with URL-leakage warning, optional encrypted local storage opt-in, masked token list, enable/revoke.
  5. `Storage & Data` — Retention limits, media auto-download/Wi-Fi preferences, cache quota, clear media cache, prune old history.
  6. `Appearance` — System/Light/Dark theme, EN/FR/AR localization with RTL support (`values/`, `values-fr/`, `values-ar/`).
  7. `Setup Guide` — Offline-readable 8-step interactive guide (Developer vs Device setup, copyable commands, official doc links, in-app tab jumps, verified + manual completion state).
  8. `About` — Dynamic `PackageManager` version/build, privacy summary, licenses, and native `☕ Support` section linking to `https://ko-fi.com/P5P21ZQGK2` on tap only.

### Phase A1 — Firebase FCM, Onboarding, Pairing, Security & Storage
- **Security**: Android Keystore AES-256-GCM `CredentialStore` excluded from Auto Backup and Device Transfer (`backup_rules.xml`, `data_extraction_rules.xml`). Cross-origin redirect rejection in `PushBridgeApiClient`.
- **Storage**: Room database (`MessageEntity`, `EventOutboxEntity`, `TokenSummaryEntity`, `SyncCursorEntity`, `ChannelConfigEntity`) and DataStore `SettingsStore`.
- **FCM & Workers**: `PushBridgeMessagingService` (data-only v1 handler, deduplicated upsert, immediate `NotificationRenderer`, `onNewToken` rotation, `onDeletedMessages` sync), `NotificationActionReceiver` (`copy`, `acknowledge`, `dismiss`), and bounded WorkManager workers (`FcmTokenSyncWorker`, `FetchMessageWorker`, `InboxSyncWorker`, `OutboxFlushWorker`).
- **Onboarding**: Guided Worker URL test, pairing code entry, `POST_NOTIFICATIONS` permission request, and FCM token diagnostics.
- **CI & Release**: Single combined GitHub Actions workflow (`.github/workflows/ci-release.yml`) for unit/Robolectric tests, debug APK build, optional `GOOGLE_SERVICES_JSON_BASE64` restore, signed release APK verification, SHA-256 checksums, Git tagging, and GitHub Releases.

## Tests
- `ApiContractTest`: JVM unit tests for URL origin validation, cross-origin check, and v1 JSON serialization/deserialization.
- `ExampleRobolectricTest`: Robolectric SDK 36 tests for `PushBridge` app name, notification channel creation, quiet-hours evaluation, and offline `AboutTab` support rendering.

## Blockers / Required External Setup
- **`app/google-services.json`**: Not bundled in repository. Add your Firebase project's `google-services.json` (matching `applicationId = com.pushbridge.app` and your backend `FCM_SERVICE_ACCOUNT_JSON`) before testing live FCM push delivery on a Play Services device.
- **Deployed Backend Worker**: Requires an independently deployed PushBridge Cloudflare Worker (`GET /health`, `/v1/*`) and a CLI-generated pairing code to test end-to-end pairing and push delivery.

## Next Tasks (Phases A2–A6)
- **A2**: Swipe-to-archive/delete gestures in Inbox, grouped history headers by date, full-record auto-fetch polish, and attachment/action button integration on detail screen.
- **A3**: Complete multipart file picker via Android SAF (`image`/`attachment` parts), full schema field editors (`actions`, `metadata`, `progress`, `ttl`, `color`, `visibility`, `idempotency`), and PHP/cURL.exe code generator options in `BuilderScreen`.
- **A4**: Bounded HTTPS image/attachment downloader with private `/v1/files/{id}` management bearer isolation, `BigPictureStyle` update (`onlyAlertOnce = true`), and FileProvider sharing.
- **A5**: JSON/CSV inbox export via SAF, retention enforcement worker, and multi-device/scheduling UI once backend supports `deliver_at`.
- **A6**: Release shrink/proguard verification, startup/memory profiling, and expanded Robolectric CUJ test coverage.
