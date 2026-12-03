# PushBridge Deployment Guide (Firebase + Cloudflare Workers Free Tier)

This guide sets up the self-hosted PushBridge backend on Cloudflare Workers + D1 and connects it to your Firebase project and the PushBridge Android app.

> Never commit `.dev.vars`, service-account JSON files, `ADMIN_TOKEN`, `TOKEN_PEPPER`, or `DEVICE_DATA_KEY` to Git. Never embed `ADMIN_TOKEN` or `FCM_SERVICE_ACCOUNT_JSON` inside the Android APK.

---

## 1. Prerequisites

1. **Node.js LTS** (Node 20 or 22+) and `npm`
2. A **Cloudflare account** (Workers Free + D1 Free tier is sufficient for personal/small-team use)
3. A **Firebase project** matching your Android app's `app/google-services.json` (`com.pushbridge.app`)

Install backend dependencies first (run inside `backend/`):

```bash
npm ci
```

---

## 2. Firebase & Google Cloud Service Account (FCM HTTP v1)

1. Open the [Firebase Console](https://console.firebase.google.com/) and select the project whose `google-services.json` you used to build the Android APK.
2. Confirm **Firebase Cloud Messaging API (V1)** is enabled in **Project Settings -> Cloud Messaging**.
3. Create a least-privilege service account for FCM sending:
   - Open **Project Settings -> Service accounts** -> **Manage service account permissions** (opens Google Cloud IAM), **or** go directly to Google Cloud Console -> **IAM & Admin -> Service Accounts**.
   - Click **Create Service Account** (e.g., `pushbridge-fcm-sender`).
   - Grant the role **Firebase Cloud Messaging API Admin** (`roles/firebasecloudmessaging.admin`) — or a custom role with `cloudmessaging.messages.create`.
   - Open the new service account -> **Keys -> Add Key -> Create new key -> JSON** and save the file outside this Git repository (e.g., `~/secrets/pushbridge-fcm.json`).
4. Note the `"project_id"` inside the JSON file (for example `my-pushbridge-12345`).

---

## 3. Configure `backend/wrangler.jsonc`

1. Log in to Wrangler:
   ```bash
   npx wrangler login
   ```
2. Create the D1 database:
   ```bash
   npx wrangler d1 create pushbridge-db
   ```
3. Copy the printed `database_id` UUID into `backend/wrangler.jsonc`:
   ```jsonc
   "database_id": "<YOUR_D1_DATABASE_ID>",
   ```
4. Set `"FCM_PROJECT_ID"` in `backend/wrangler.jsonc` to your Firebase `project_id`.
5. Apply D1 SQL migrations:
   ```bash
   npx wrangler d1 migrations apply pushbridge-db --remote
   ```

---

## 4. Upload Worker Secrets

Generate strong random 32-byte hex values for `ADMIN_TOKEN`, `TOKEN_PEPPER`, and (recommended) `DEVICE_DATA_KEY`:

**POSIX (`bash`/`zsh`):**
```bash
node -e "console.log('ADMIN_TOKEN=' + require('crypto').randomBytes(32).toString('hex'))"
node -e "console.log('TOKEN_PEPPER=' + require('crypto').randomBytes(32).toString('hex'))"
node -e "console.log('DEVICE_DATA_KEY=' + require('crypto').randomBytes(32).toString('hex'))"
```

**Windows PowerShell:**
```powershell
node -e "console.log('ADMIN_TOKEN=' + require('crypto').randomBytes(32).toString('hex'))"
node -e "console.log('TOKEN_PEPPER=' + require('crypto').randomBytes(32).toString('hex'))"
node -e "console.log('DEVICE_DATA_KEY=' + require('crypto').randomBytes(32).toString('hex'))"
```

Upload each secret cleanly to Cloudflare (interactive prompt reads stdin cleanly and avoids shell escaping issues, especially for JSON):

```bash
npx wrangler secret put ADMIN_TOKEN
npx wrangler secret put TOKEN_PEPPER
npx wrangler secret put DEVICE_DATA_KEY
```

For `FCM_SERVICE_ACCOUNT_JSON`, minify or pipe the JSON file into `wrangler secret put`:

**POSIX:**
```bash
tr -d '\r\n' < ~/secrets/pushbridge-fcm.json | npx wrangler secret put FCM_SERVICE_ACCOUNT_JSON
```

**Windows PowerShell:**
```powershell
(Get-Content -Raw "$HOME\secrets\pushbridge-fcm.json") -replace "(`r|`n)", "" | npx wrangler secret put FCM_SERVICE_ACCOUNT_JSON
```

---

## 5. Optional: Enable Cloudflare R2 for File/Image Uploads

By default, `ATTACHMENTS_ENABLED` is `"false"`. Direct HTTPS `image` and `attachment` URLs work without R2. Only enable R2 if you want to upload binary files via `POST /v1/send` (`multipart/form-data`).

> Enabling R2 requires completing Cloudflare's R2 onboarding in the dashboard; R2 includes a free tier up to Cloudflare's documented limits, after which usage charges may apply.

1. Create the bucket:
   ```bash
   npx wrangler r2 bucket create pushbridge-files
   ```
2. Uncomment the `r2_buckets` block in `backend/wrangler.jsonc` and set `"ATTACHMENTS_ENABLED": "true"`.

---

## 6. Deploy the Worker

```bash
npx wrangler deploy
```

Wrangler prints your live URL, e.g. `https://pushbridge.<your-subdomain>.workers.dev`. Verify unauthenticated health:

```bash
curl https://pushbridge.<your-subdomain>.workers.dev/health
# Expected: {"ok":true,"version":"1"}
```

---

## 7. Pair Your Android Device

1. Set `PUSHBRIDGE_ADMIN_TOKEN` temporarily in your terminal (never in the app) and generate a single-use 10-minute code:

   **POSIX:**
   ```bash
   export PUSHBRIDGE_ADMIN_TOKEN="<your-admin-token>"
   node scripts/pair.mjs https://pushbridge.<your-subdomain>.workers.dev "Pixel 8"
   ```

   **Windows PowerShell:**
   ```powershell
   $env:PUSHBRIDGE_ADMIN_TOKEN="<your-admin-token>"
   node scripts/pair.mjs https://pushbridge.<your-subdomain>.workers.dev "Pixel 8"
   ```

2. In the **PushBridge Android app**:
   - Open **Settings -> Connection**, enter `https://pushbridge.<your-subdomain>.workers.dev`, and tap **Test Connection**.
   - Open **Settings -> Device & Pairing**, paste the pairing code, name your device, and tap **Pair Device**.
   - Open **Settings -> API & Tokens**, create a publisher token (`pb_...`), and copy it once.

---

## 8. Send a Test Push

**POSIX (`curl`):**
```bash
curl -X POST "https://pushbridge.<your-subdomain>.workers.dev/v1/send" \
  -H "Authorization: Bearer pb_YOUR_TOKEN" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: deploy-check-1" \
  -d '{"title":"Deploy Verified","subtitle":"PushBridge Worker is live","channel":"development","priority":"high"}'
```

**Windows PowerShell (`Invoke-RestMethod`):**
```powershell
Invoke-RestMethod -Method Post `
  -Uri "https://pushbridge.<your-subdomain>.workers.dev/v1/send" `
  -Headers @{ Authorization = "Bearer pb_YOUR_TOKEN"; "Idempotency-Key" = "deploy-check-1" } `
  -ContentType "application/json" `
  -Body '{"title":"Deploy Verified","subtitle":"PushBridge Worker is live","channel":"development","priority":"high"}'
```

Or use the included smoke test script (`PUSHBRIDGE_PUBLISHER_TOKEN=pb_... node scripts/smoke.mjs https://pushbridge.<your-subdomain>.workers.dev`).

---

## 9. Free-Tier Quotas & Troubleshooting

- **Cloudflare Free Tier**: Workers Free allows 100,000 requests/day and limited CPU time per invocation (10 ms CPU). PushBridge enforces `DAILY_SEND_LIMIT` (default `500`) to protect your Worker and D1 quotas. D1 free tier provides generous daily row reads/writes and 5 GB total storage; the cron trigger (`*/5 * * * *`) prunes expired files, rate windows, and messages older than `RETENTION_DAYS` (`30`).
- **401 `UNAUTHORIZED` on `/v1/admin/pairing-codes`**: Ensure `ADMIN_TOKEN` secret matches `PUSHBRIDGE_ADMIN_TOKEN`.
- **503 `FCM_NOT_CONFIGURED` or OAuth error**: Verify `FCM_SERVICE_ACCOUNT_JSON` was uploaded as valid single-line JSON and the Firebase Cloud Messaging API (V1) is enabled.
- **410 `DEVICE_UNREGISTERED`**: Re-open the Android app so it refreshes its FCM token via `PATCH /v1/devices/me`, or unpair and re-pair if app data was wiped.
- **`google-services.json` / Private APK notice**: The Android APK's `app/google-services.json` project ID MUST match the Firebase project of `FCM_SERVICE_ACCOUNT_JSON`, otherwise FCM rejects tokens with `SENDER_ID_MISMATCH`.
