# PushBridge — Self-Hosted Push Notifications for Android (Cloudflare Workers + FCM)

**PushBridge** is a free, open-source, self-hosted **push notification gateway** and **native Android notification inbox** built with **Kotlin, Jetpack Compose, Cloudflare Workers, D1, and Firebase Cloud Messaging (FCM HTTP v1)**.

Send instant mobile alerts to your Android phone from **cURL, PowerShell, GitHub Actions, Python, Node.js, cron jobs, websites, homelab servers, and IoT scripts** over a private HTTPS webhook — **without paying for a VPS or running a 24/7 Docker server**.

![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Jetpack%20Compose-3DDC84?logo=android&logoColor=white)
![Material 3](https://img.shields.io/badge/UI-Material%20Design%203-6750A4)
![Cloudflare Workers](https://img.shields.io/badge/Backend-Cloudflare%20Workers%20%2B%20D1-F38020?logo=cloudflare&logoColor=white)
![Firebase](https://img.shields.io/badge/Push-FCM%20HTTP%20v1-FFCA28?logo=firebase&logoColor=black)
![TypeScript](https://img.shields.io/badge/Worker-TypeScript-3178C6?logo=typescript&logoColor=white)

---

## Why PushBridge? (Serverless Pushover / ntfy / Gotify Alternative)

- **Zero Server Hosting Costs:** Runs completely on **Cloudflare Workers + D1 Free Tier** and **Firebase Spark (Free)** — no VPS, no always-on polling service, no Firebase Cloud Functions billing plan required.
- **Send Alerts From Anywhere:** One simple `POST /v1/send` HTTPS call (or opt-in `GET` webhook) works from **Linux/macOS terminals, Windows PowerShell, CI/CD pipelines, monitoring alerts, and smart-home scripts**.
- **Native Android Inbox (`minSdk 26`):** Stores notification history offline with Room, unread counters, search, channel/source/status filters, favorites, archive, copy/share, and a raw JSON metadata viewer.
- **Security First:** Android Keystore AES-256-GCM credential encryption (excluded from cloud backups), single-use 10-minute pairing codes, scoped `pb_` publisher tokens with per-token rate limits, idempotency conflict protection, and zero bundled admin secrets.
- **Multi-Language & Adaptive UI:** Material 3 Light/Dark/System themes, **English, French, and Arabic (full RTL)**, plus tablet/foldable NavigationRail support.

---

## Send a Push Notification in Seconds

```bash
curl -X POST "https://pushbridge.YOUR_SUBDOMAIN.workers.dev/v1/send" \
  -H "Authorization: Bearer pb_YOUR_PUBLISHER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"title":"Deploy Finished","subtitle":"Production build passed","priority":"high","channel":"deployments"}'
```

**Windows PowerShell:**
```powershell
Invoke-RestMethod -Method Post `
  -Uri "https://pushbridge.YOUR_SUBDOMAIN.workers.dev/v1/send" `
  -Headers @{ Authorization = "Bearer pb_YOUR_PUBLISHER_TOKEN" } `
  -ContentType "application/json" `
  -Body '{"title":"Backup Complete","subtitle":"NAS snapshot verified","priority":"normal"}'
```

Supports rich notification fields (`title`, `subtitle`, `message`, `priority`, `channel`, `tag`, `group`, `progress`/`progress_max`, `url`, `image`, `actions`, custom `metadata` JSON, `ttl`, `silent`, and `Idempotency-Key`).

---

## Architecture

```text
Scripts / CI / Homelab / IoT
        │  HTTPS POST /v1/send (Bearer pb_...)
        ▼
Cloudflare Worker (TypeScript)
  ├── Cloudflare D1 (devices, hashed tokens, message history, receipts, rate limits)
  ├── Cloudflare R2 (optional binary image/attachment uploads)
  └── Cron Trigger (bounded FCM retry + 30-day retention cleanup)
        │  FCM HTTP v1 (RS256 Service Account OAuth2)
        ▼
PushBridge Android App (Kotlin + Jetpack Compose + Room)
```

---

## Project Structure & Documentation

| Path | Description | Guide |
|---|---|---|
| `app/` | Native Android Kotlin + Jetpack Compose client (`com.pushbridge.app`) | [Implementation Status](./IMPLEMENTATION_STATUS.md) |
| `backend/` | Self-hosted Cloudflare Worker + D1 + FCM v1 API server | [Easy Backend Setup](./backend/README.md) · [Full Deployment](./backend/DEPLOYMENT.md) · [OpenAPI Spec](./backend/openapi.yaml) |
| `.github/workflows/` | Split Public CI (`ci-public.yml`) & Private Signed APK Release (`private-release.yml`) | [Private APK Release Guide](./PRIVATE_RELEASE_SETUP.md) |

---

## Key Features

### Android Client (`app/`)
- **Inbox & Detail Viewer:** Unread badge, instant search, filters (All / Unread / Favorites / Archived), priority pills (`low`, `normal`, `high`, `urgent`), clickable HTTPS links, and raw JSON metadata inspector.
- **Built-in Payload Builder & Snippet Generator:** Test notifications from your phone and copy ready-to-run **cURL, PowerShell, Python, Backend JS, and GET URL** snippets.
- **FCM Channels & Quiet Hours:** Pre-created Android notification channels (`pb_urgent`, `pb_high`, `pb_normal`, `pb_low`, `pb_silent`), configurable quiet hours, sound/vibration controls, and lock-screen visibility.
- **8-Tab Settings & Offline Setup Guide:** Connection diagnostics, Device & Pairing, Notifications, API & Tokens (`pb_` creation & rate limits), Storage & Data, Appearance (EN/FR/AR + RTL), interactive Setup Guide, and About.

### Cloudflare Worker Backend (`backend/`)
- **Zero-Dependency FCM HTTP v1 Client:** Signs Google OAuth2 JWT assertions with Web Crypto (`RSASSA-PKCS1-v1_5`), caches access tokens, retries `401` refreshes, and marks `UNREGISTERED` devices automatically.
- **Token & Device Isolation:** Separate `mg_` device management tokens and `pb_` publisher tokens (HMAC-SHA256 hashed with `TOKEN_PEPPER`), `allow_get` opt-in guard, per-token rate limiting, and daily quota protection (`DAILY_SEND_LIMIT`).
- **Reliable Delivery Tracking:** `Idempotency-Key` deduplication (`409` conflict guard), cursor pagination, monotonic receipt states (`accepted -> fcm_accepted -> received -> opened -> acknowledged`), and 5-minute Cron retries.

---

## Quick Start

### 1. Deploy the Self-Hosted Backend (5 Minutes)
Follow the step-by-step guide in **[`backend/README.md`](./backend/README.md)** to create your Cloudflare D1 database, upload your Firebase service-account JSON and secrets, and deploy your Worker (`https://pushbridge.<your-subdomain>.workers.dev`).

### 2. Firebase Setup (`app/google-services.json`)
PushBridge uses Firebase Cloud Messaging (FCM) to deliver push notifications:
1. Open the same Firebase project used for your backend's `FCM_SERVICE_ACCOUNT_JSON`.
2. Register an Android app with package name **`com.pushbridge.app`** (or update `applicationId` in `app/build.gradle.kts`).
3. Download `google-services.json` and place it at `app/google-services.json` for local builds — or Base64-encode it into your private GitHub Actions secret **`GOOGLE_SERVICES_JSON_BASE64`**.

#### Is it safe to push `app/google-services.json` to a public GitHub repo?
- `google-services.json` contains **public client identifiers** (`project_id`, `project_number`, `mobilesdk_app_id`, and Android client `api_key`), not admin or `FCM_SERVICE_ACCOUNT_JSON` secrets.
- **Best practice for public repos:** Keep `app/google-services.json` ignored by `.gitignore` and store it in **`GOOGLE_SERVICES_JSON_BASE64`** inside a private release repo so other users use their own Firebase project and quota. Restrict your Android API key in Google Cloud Console to `com.pushbridge.app` and your release SHA-1.
- **Never commit** `FCM_SERVICE_ACCOUNT_JSON`, `ADMIN_TOKEN`, `TOKEN_PEPPER`, `.dev.vars`, or `.jks` keystores.

---

## GitHub Actions CI & Private APK Release

> **Easy step-by-step setup guide:** See [`PRIVATE_RELEASE_SETUP.md`](./PRIVATE_RELEASE_SETUP.md)

You can keep this source repository **public** while building and releasing your personal signed APK inside a **private repository** (no Android Studio or local SDK needed):

1. **`.github/workflows/ci-public.yml`** *(runs when this repo is Public)*:
   - Runs Android unit/Robolectric tests, debug APK build, and backend `npm run typecheck` + `npm test` — requires **no private keys** to pass.
   - When all checks pass on `main`/`master`, automatically syncs to your private repository (`PRIVATE_REPO` + `PRIVATE_REPO_TOKEN`) if configured.
2. **`.github/workflows/private-release.yml`** *(runs when the repository is Private)*:
   - Runs Android + backend tests, signs the release APK with your private keystore and `google-services.json`, verifies the signature + SHA-256 checksum, and creates a private GitHub Release.

<details>
<summary>Secrets Reference (Public Sync vs. Private Release Repo)</summary>

**Public Repo Secrets (optional — only needed to auto-trigger your private repo):**
| Secret | Description |
|---|---|
| `PRIVATE_REPO` | Target private repo (`owner/repo`, e.g. `yourname/pushbridge-private`) |
| `PRIVATE_REPO_TOKEN` | Fine-grained GitHub PAT with **Contents** & **Workflows** Read/Write access to that private repo |

**Private Repo Secrets (required for signed APK releases):**
| Secret | Description |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded release `.jks` keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Release keystore password |
| `ANDROID_KEY_ALIAS` | Key alias inside the release keystore |
| `ANDROID_KEY_PASSWORD` | Key password inside the release keystore |
| `GOOGLE_SERVICES_JSON_BASE64` | Base64-encoded `app/google-services.json` |

</details>

---

## Local Build & Tests

**Android (`app/`):**
```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

**Backend (`backend/`):**
```bash
cd backend
npm ci
npm run typecheck
npm test
```

---

## Suggested GitHub Topics (for Discovery)

Add these in **GitHub Repository -> About (gear icon) -> Topics** to help developers find this project:

`android` · `kotlin` · `jetpack-compose` · `push-notifications` · `self-hosted` · `cloudflare-workers` · `cloudflare-d1` · `firebase-cloud-messaging` · `fcm` · `webhook` · `homelab` · `devops` · `material-3` · `ntfy-alternative` · `pushover-alternative`

---

## ☕ Support

Found this useful? A coffee goes a long way ☕

<a href='https://ko-fi.com/P5P21ZQGK2' target='_blank'><img height='72' style='border:0px;height:72px;' src='https://storage.ko-fi.com/cdn/kofi6.png?v=6' border='0' alt='Buy Me a Coffee at ko-fi.com' /></a>
