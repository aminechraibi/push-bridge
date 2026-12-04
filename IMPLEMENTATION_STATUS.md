# PushBridge — Implementation Status (v1 Complete)

Both the **Android client (`app/`)** and the **Cloudflare Worker backend (`backend/`)** are complete for **v1** and aligned to the shared API contract (`backend/CONTRACT_ALIGNMENT.md`).

---

## Completed Components

### 1. Android Client (`app/`)
- **Application & Theme**: `com.pushbridge.app` (`namespace = "com.example"`, `minSdk = 26`), custom adaptive launcher icon, bundled Google Fonts (`Space Grotesk`, `Plus Jakarta Sans`, `JetBrains Mono`), Material 3 light/dark/system theme, edge-to-edge `WindowInsets`.
- **v1 API Contract & Client (`core/model/ApiModels.kt`, `core/network/PushBridgeApiClient.kt`)**: Exact `@SerialName` mappings for all v1 endpoints, strict `UrlValidator` (HTTPS origin only), and cross-origin redirect rejection.
- **Navigation & Screens**: Adaptive Navigation Compose (`NavigationBar` on compact screens, `NavigationRail` on wide screens) across `InboxScreen`, `BuilderScreen`, `SettingsScreen` (all 8 tabs including offline `SetupGuideTab` and `AboutTab`), and `OnboardingScreen`.
- **Security & Local Storage**: Android Keystore AES-256-GCM `CredentialStore` excluded from Auto Backup and Device Transfer (`backup_rules.xml`, `data_extraction_rules.xml`), Room database (`MessageEntity`, `EventOutboxEntity`, `TokenSummaryEntity`, `SyncCursorEntity`, `ChannelConfigEntity`), and DataStore `SettingsStore`.
- **FCM & Background Sync**: `PushBridgeMessagingService` (data-only v1 handler, deduplicated Room upsert, notification channels `pb_urgent`/`pb_high`/`pb_normal`/`pb_low`/`pb_silent`, quiet hours, `onNewToken` rotation, `onDeletedMessages` sync), `NotificationActionReceiver` (`copy`, `acknowledge`, `dismiss`), and WorkManager workers (`FcmTokenSyncWorker`, `FetchMessageWorker`, `InboxSyncWorker`, `OutboxFlushWorker`).
- **Android Tests**: `ApiContractTest` (JVM unit tests) and `ExampleRobolectricTest` (Robolectric SDK 36 tests) passing via `./gradlew testDebugUnitTest`.

### 2. Cloudflare Worker Backend (`backend/`)
- **Database & Config**: D1 SQL schema (`backend/migrations/0001_initial.sql`), `wrangler.jsonc` (placeholder IDs, `ATTACHMENTS_ENABLED="false"`, `DAILY_SEND_LIMIT="500"`, `*/5 * * * *` cron), `.dev.vars.example`, and `package-lock.json` verified with `npm ci`.
- **Auth & Security (`src/auth/`)**: CSPRNG `mg_`/`pb_`/128-bit pairing codes, HMAC-SHA256 hashing (`TOKEN_PEPPER`), optional AES-256-GCM FCM token protection (`DEVICE_DATA_KEY`), and strict role separation (admin vs management vs `pb_` publisher tokens with `allow_get` opt-in and per-token rate limits).
- **Validation, FCM HTTP v1 & Cron (`src/validation/`, `src/fcm/`, `src/storage/`, `src/jobs/`, `src/routes/`)**: Strict 29-field whitelist, `400 UNSUPPORTED_FEATURE` for `deliver_at`, Web Crypto RS256 OAuth2 token caching + `401` refresh retry, `<= 3000`-byte UTF-8 `buildFcmDataMap`, idempotency `409` protection, cursor pagination, monotonic receipt ranking, optional R2 uploads/HMAC `?dl=` downloads, and cron retry/retention pruning.
- **Docs, CLI & Tests**: `backend/README.md`, `backend/DEPLOYMENT.md`, `backend/openapi.yaml`, `backend/CONTRACT_ALIGNMENT.md`, `scripts/pair.mjs`, `scripts/smoke.mjs`, and 15 Vitest unit/contract/integration tests passing via `npm test`.

### 3. CI/CD & Private APK Release (`.github/workflows/`)
- **`.github/workflows/ci-public.yml`**: Runs Android unit/Robolectric tests, debug APK build, and backend `npm ci && npm run typecheck && npm test` on the public repo without requiring private signing or Firebase secrets; automatically mirrors `main`/`master` to your private repo when `PRIVATE_REPO` + `PRIVATE_REPO_TOKEN` are configured.
- **`.github/workflows/private-release.yml`**: Runs only inside private repositories (`github.event.repository.private == true`), validates signing & Firebase secrets, builds and verifies the signed release APK + SHA-256 checksum, and creates a private GitHub Release (see `PRIVATE_RELEASE_SETUP.md`).

---

## Remaining User Deployment Steps (External Credentials Required)
- **Cloudflare Worker (`backend/`)**: Create the D1 database, paste `database_id` and `FCM_PROJECT_ID` into `backend/wrangler.jsonc`, upload secrets (`ADMIN_TOKEN`, `TOKEN_PEPPER`, `DEVICE_DATA_KEY`, `FCM_SERVICE_ACCOUNT_JSON`), and run `npm run deploy` (see `backend/README.md`).
- **Private Android APK Release**: Add `app/google-services.json` (via `GOOGLE_SERVICES_JSON_BASE64`) and your signing keystore secrets in your private repository (see `PRIVATE_RELEASE_SETUP.md`).

---

## Optional Future Enhancements (Post-v1)
- Swipe-to-archive/delete gestures and date-grouped headers in `InboxScreen`.
- Android SAF multipart file picker and additional builder language templates (`PHP`, `cURL.exe`) in `BuilderScreen`.
- `BigPictureStyle` image downloading, FileProvider sharing, and JSON/CSV inbox export.
- R8/ProGuard release minification validation (`isMinifyEnabled = true`) and scheduled delivery (`deliver_at`) across Worker and Android.
