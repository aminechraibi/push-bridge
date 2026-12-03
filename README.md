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

## GitHub Actions CI & Private Release

> **Easy step-by-step setup guide:** See [`PRIVATE_RELEASE_SETUP.md`](./PRIVATE_RELEASE_SETUP.md)

This repository uses **two workflows** so you can keep the source repo public while keeping your signed APK and `google-services.json` private:

1. **`.github/workflows/ci-public.yml`** *(runs when this repo is Public)*:
   - Runs Android unit/Robolectric tests, builds the debug APK, and runs backend `typecheck` + `npm test`.
   - When all checks pass on `main`/`master`, pushes the branch to your private release repository (if `PRIVATE_REPO` and `PRIVATE_REPO_TOKEN` secrets are set).
2. **`.github/workflows/private-release.yml`** *(runs when the repo is Private)*:
   - Runs Android + backend tests, signs the release APK using your private keystore & Firebase config, and publishes the APK inside the **private** repo's Releases.

### Public Repo Secrets (for auto-triggering the Private Repo)

| Secret | Description |
|---|---|
| `PRIVATE_REPO` | Target private repo in `owner/repo` format (e.g. `yourname/pushbridge-private`) |
| `PRIVATE_REPO_TOKEN` | Fine-grained GitHub token with **Contents** & **Workflows** Read/Write access to that private repo |

### Private Repo Secrets (for Signed Releases)

| Secret | Description |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded release `.jks` keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Release keystore store password |
| `ANDROID_KEY_ALIAS` | Key alias inside the release keystore |
| `ANDROID_KEY_PASSWORD` | Key password inside the release keystore |
| `GOOGLE_SERVICES_JSON_BASE64` | Base64-encoded `app/google-services.json` *(required for release unless committed in private repo)* |

Encode `app/google-services.json` on Linux/macOS:
```bash
base64 -w 0 app/google-services.json
```
*(On macOS, omit `-w 0`: `base64 -i app/google-services.json | tr -d '\n'`)*

---

## Private Personal Build vs. Public Users

- **Why keep your APK private?** Anything attached to a **public** GitHub Release (including `.apk` files) is publicly downloadable, and an APK always embeds the compiled `google-services.json` client config inside its resources.
- **Recommended setup:**
  1. `app/google-services.json` is listed in `.gitignore` so your Firebase config is never pushed to Git.
  2. **For your own personal APK:** Configure `PRIVATE_REPO` + `PRIVATE_REPO_TOKEN` on this public repo and the 5 signing secrets on your private repo; every green push here automatically builds and releases your private APK there.
  3. **For other users:** Users should fork or clone this public repository, create their own Firebase project + Cloudflare Worker, supply **their own** `app/google-services.json` (or `GOOGLE_SERVICES_JSON_BASE64` secret in their own fork), and build their own APK.

---

## Local Build & Tests

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
# Personal signed release APK (requires app/google-services.json and release signing env vars):
./gradlew assembleRelease
```

See `IMPLEMENTATION_STATUS.md` for current phase status and next milestones (A2–A6).

---

## ☕ Support

Found this useful? A coffee goes a long way ☕

<a href='https://ko-fi.com/P5P21ZQGK2' target='_blank'><img height='72' style='border:0px;height:72px;' src='https://storage.ko-fi.com/cdn/kofi6.png?v=6' border='0' alt='Buy Me a Coffee at ko-fi.com' /></a>
