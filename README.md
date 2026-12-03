# PushBridge (Android)

Native Android notification inbox built with Kotlin and Jetpack Compose for receiving alerts from PCs, scripts, websites, and IoT devices via Firebase Cloud Messaging (FCM) and your own PushBridge Cloudflare Worker backend.

## Highlights
- **Native Kotlin & Jetpack Compose** (`minSdk = 26`, `applicationId = com.pushbridge.app`)
- **Inbox & Metadata Viewer**: Unread count, search, source/channel/status filters, favorites, archive, copy/share, and raw JSON payload viewer
- **Onboarding & Pairing**: Worker HTTPS origin validation, `GET /health` check, one-time 10-minute pairing code, `POST_NOTIFICATIONS` runtime flow, and FCM registration diagnostics
- **Security**: Android Keystore AES-256-GCM credential storage excluded from cloud backups, strict HTTPS origin validation, cross-origin redirect rejection, and zero bundled admin/AI secrets
- **Settings (8 Tabs)**: Connection, Device & Pairing, Notifications, API & Tokens, Storage & Data, Appearance (System/Light/Dark + EN/FR/AR with RTL), offline Setup Guide, and About

---

## Firebase Setup (`app/google-services.json`)

PushBridge uses Firebase Cloud Messaging (FCM) as its core push transport. To build a working APK that can pair and receive live push notifications:

1. Create a Firebase project (the same project used by your PushBridge Cloudflare Worker's `FCM_SERVICE_ACCOUNT_JSON`).
2. Register an Android app in Firebase Console with package name **`com.pushbridge.app`** (or update `applicationId` in `app/build.gradle.kts` first if customizing it).
3. Download `google-services.json` and place it at `app/google-services.json` for local builds.

### Is it safe to push `app/google-services.json` to a public GitHub repo?

**Yes, technically—with one important caveat:**

- `google-services.json` only contains **public client identifiers** (`project_id`, `project_number`, `mobilesdk_app_id`, and an Android client `api_key`). Those values are compiled into your APK anyway, and it does **not** contain private admin or `FCM_SERVICE_ACCOUNT_JSON` credentials.
- **However, for a public repo, it is still better not to commit your personal `google-services.json`**, because anyone cloning your repo could reuse your Firebase project ID / API key against your quota, and other contributors will need their own Firebase project anyway.
- **Best practice if you keep the repo public:**
  1. Keep `app/google-services.json` out of Git (add it to `.gitignore` locally if needed) and store it in the **`GOOGLE_SERVICES_JSON_BASE64`** GitHub secret for CI releases.
  2. In **Google Cloud Console → APIs & Services → Credentials**, restrict your Android API key to your exact package name (`com.pushbridge.app`) and release signing certificate **SHA-1**, and allow only the Firebase APIs your app uses.
- **Never commit** `FCM_SERVICE_ACCOUNT_JSON`, `ADMIN_TOKEN`, `TOKEN_PEPPER`, or release `.jks` keystores anywhere in the repository.

---

## GitHub Actions CI & Release

`.github/workflows/ci-release.yml` runs unit/Robolectric tests + debug build on pushes and pull requests, and builds/signs/publishes a GitHub Release APK on pushes to `main`/`master` (or manual `workflow_dispatch`).

### Required Repository Secrets (for Releases)

| Secret | Description |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded release `.jks` keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Release keystore store password |
| `ANDROID_KEY_ALIAS` | Key alias inside the release keystore |
| `ANDROID_KEY_PASSWORD` | Key password inside the release keystore |
| `GOOGLE_SERVICES_JSON_BASE64` | Base64-encoded `app/google-services.json` *(required for release unless `app/google-services.json` is committed)* |

Encode `app/google-services.json` on Linux/macOS:
```bash
base64 -w 0 app/google-services.json
```
*(On macOS, omit `-w 0`: `base64 -i app/google-services.json | tr -d '\n'`)*

---

## Local Build & Tests

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

See `IMPLEMENTATION_STATUS.md` for current phase status and next milestones (A2–A6).
