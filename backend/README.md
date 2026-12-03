# PushBridge Backend — Easy Setup Guide

This folder is the **server** for your PushBridge Android app.

**How it works in plain English:**
1. Your PC, script, or server sends a notification to this Cloudflare Worker web address.
2. The Worker saves the message in a tiny database (**Cloudflare D1**) and asks **Firebase (FCM)** to deliver it to your phone.
3. Your Android app displays the notification and keeps your message history in sync.

Everything here runs on **Cloudflare's free tier** and **Firebase's free Spark plan** for personal use.

---

## Before You Start

Make sure you have:
- **Node.js** (version 20 or 22+) installed on your PC
- A free **Cloudflare** account ([dash.cloudflare.com](https://dash.cloudflare.com))
- The **Firebase project** whose `google-services.json` you used to build the Android app

> **Important safety rule:** Never share or upload your secret keys, `.dev.vars`, or Firebase `.json` key file to GitHub. Never put your admin password or Firebase key inside the Android app.

---

## Step-by-Step Setup

### Step 1: Open the backend folder and install tools

Open a terminal inside the `backend` folder and run:

```bash
cd backend
npm ci
```

*(Optional)* Check that the built-in tests pass on your machine:

```bash
npm run typecheck
npm test
```

---

### Step 2: Download your Firebase key file

This gives your server permission to send notifications to your Android app.

1. Open the [Firebase Console](https://console.firebase.google.com/) and open your PushBridge project.
2. Click the **gear icon** (next to *Project Overview*) -> **Project settings**.
3. Go to the **Cloud Messaging** tab and make sure **Firebase Cloud Messaging API (V1)** is enabled.
4. Go to the **Service accounts** tab and click **Generate new private key** -> **Generate key**.
5. Save the downloaded `.json` file somewhere safe **outside** this Git folder (for example `~/secrets/pushbridge-fcm.json` or `C:\Users\<You>\secrets\pushbridge-fcm.json`).
6. Open that `.json` file in a text editor and note the `"project_id"` value (you will need it in Step 3).

---

### Step 3: Create your Cloudflare database and configure `wrangler.jsonc`

1. Log in to Cloudflare from your terminal (opens your browser):
   ```bash
   npx wrangler login
   ```

2. Create the database:
   ```bash
   npx wrangler d1 create pushbridge-db
   ```
   Look at the terminal output and copy the **`database_id`** (it looks like `xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx`).

3. Open **`backend/wrangler.jsonc`** and replace the two placeholders:
   - Replace `REPLACE_WITH_D1_DATABASE_ID` with your `database_id` from above.
   - Replace `REPLACE_WITH_FIREBASE_PROJECT_ID` with your Firebase `project_id` from Step 2.

4. Create the database tables in Cloudflare:
   ```bash
   npm run db:migrate:remote
   ```

---

### Step 4: Upload your server secrets

Your server needs a few private passwords stored safely inside Cloudflare:

| Secret | What it is for (in plain English) |
|---|---|
| `ADMIN_TOKEN` | Your private password used **only on your PC** to create pairing codes for your phone. |
| `TOKEN_PEPPER` | A random scrambling key so saved tokens can never be read in plain text. |
| `DEVICE_DATA_KEY` | *(Optional)* Extra encryption lock for your phone's push address in the database. |
| `FCM_SERVICE_ACCOUNT_JSON` | The contents of the Firebase `.json` key file you downloaded in Step 2. |

**Generate random strings** for the first three secrets by running:

```bash
node -e "console.log('ADMIN_TOKEN=' + require('crypto').randomBytes(32).toString('hex'))"
node -e "console.log('TOKEN_PEPPER=' + require('crypto').randomBytes(32).toString('hex'))"
node -e "console.log('DEVICE_DATA_KEY=' + require('crypto').randomBytes(32).toString('hex'))"
```

Keep those three values handy (for example in a password manager — you will need `ADMIN_TOKEN` in Step 6 to pair phones), then upload them one by one. When prompted, paste the value and press Enter:

```bash
npx wrangler secret put ADMIN_TOKEN
npx wrangler secret put TOKEN_PEPPER
npx wrangler secret put DEVICE_DATA_KEY
```

Now upload your Firebase `.json` key file as a single line:

- **Mac / Linux (`bash` / `zsh`):**
  ```bash
  tr -d '\r\n' < ~/secrets/pushbridge-fcm.json | npx wrangler secret put FCM_SERVICE_ACCOUNT_JSON
  ```

- **Windows PowerShell:**
  ```powershell
  (Get-Content -Raw "$HOME\secrets\pushbridge-fcm.json") -replace "(`r|`n)", "" | npx wrangler secret put FCM_SERVICE_ACCOUNT_JSON
  ```

---

### Step 5: Put your backend online (Deploy)

Run:

```bash
npm run deploy
```

At the end, Wrangler prints your live server URL, like:
`https://pushbridge.<your-name>.workers.dev`

Test it by opening `https://pushbridge.<your-name>.workers.dev/health` in your browser. You should see:

```json
{"ok":true,"version":"1"}
```

---

### Step 6: Pair your Android phone

1. In your terminal, use your `ADMIN_TOKEN` from Step 4 to generate a **one-time pairing code** (valid for 10 minutes):

   - **Mac / Linux:**
     ```bash
     export PUSHBRIDGE_ADMIN_TOKEN="paste-your-admin-token-here"
     node scripts/pair.mjs https://pushbridge.<your-name>.workers.dev "My Phone"
     ```

   - **Windows PowerShell:**
     ```powershell
     $env:PUSHBRIDGE_ADMIN_TOKEN="paste-your-admin-token-here"
     node scripts/pair.mjs https://pushbridge.<your-name>.workers.dev "My Phone"
     ```

2. On the **PushBridge Android app**:
   - Open **Settings -> Connection**, paste `https://pushbridge.<your-name>.workers.dev`, and tap **Test Connection**.
   - Open **Settings -> Device & Pairing**, enter the pairing code printed in your terminal, give your phone a name, and tap **Pair Device**.

---

### Step 7: Create a publishing token and send a test push

1. In the Android app, go to **Settings -> API & Tokens** and create a new token (for example `"Test"`).
2. Copy the `pb_...` token right away (it is only shown once).
3. Send a test notification from your PC:

   - **Mac / Linux:**
     ```bash
     export PUSHBRIDGE_PUBLISHER_TOKEN="pb_paste-your-token-here"
     node scripts/smoke.mjs https://pushbridge.<your-name>.workers.dev
     ```

   - **Windows PowerShell:**
     ```powershell
     $env:PUSHBRIDGE_PUBLISHER_TOKEN="pb_paste-your-token-here"
     node scripts/smoke.mjs https://pushbridge.<your-name>.workers.dev
     ```

   Or send directly with `curl`:
   ```bash
   curl -X POST "https://pushbridge.<your-name>.workers.dev/v1/send" \
     -H "Authorization: Bearer pb_paste-your-token-here" \
     -H "Content-Type: application/json" \
     -d '{"title":"Hello!","subtitle":"PushBridge works","priority":"high"}'
   ```

Your phone should receive the push notification within a second or two!

---

## Optional: Run Locally on Your PC (Dev Mode)

If you want to test changes on your computer before deploying:

1. Copy `.dev.vars.example` to `.dev.vars` and paste your `ADMIN_TOKEN`, `TOKEN_PEPPER`, `DEVICE_DATA_KEY`, and single-line `FCM_SERVICE_ACCOUNT_JSON`.
2. Create the local database tables and start the local server:
   ```bash
   npm run db:migrate:local
   npm run dev
   ```

---

## Quick Reference

### Useful Commands

| Command | What it does |
|---|---|
| `npm run dev` | Starts a local test server on your PC |
| `npm run typecheck` | Checks TypeScript code for errors |
| `npm test` | Runs all automated backend tests |
| `npm run db:migrate:local` | Sets up tables in your local test database |
| `npm run db:migrate:remote` | Sets up tables in your live Cloudflare database |
| `npm run deploy` | Pushes your backend live to Cloudflare |

### Settings in `wrangler.jsonc`

| Setting | Default | What it means |
|---|---|---|
| `FCM_PROJECT_ID` | *(required)* | Your Firebase project ID (must match the app's `google-services.json`) |
| `ATTACHMENTS_ENABLED` | `"false"` | Leave `"false"` unless you set up Cloudflare R2 file storage (`image` / `attachment` web links still work!) |
| `DAILY_SEND_LIMIT` | `"500"` | Maximum notifications per day (protects your free-tier limits) |
| `RETENTION_DAYS` | `"30"` | Automatically deletes message history older than 30 days |

---

## Need More Details?
- **Full troubleshooting, R2 file uploads & quota notes:** [`DEPLOYMENT.md`](./DEPLOYMENT.md)
- **Full API reference (all endpoints & fields):** [`openapi.yaml`](./openapi.yaml)
- **Android ↔ Backend compatibility notes:** [`CONTRACT_ALIGNMENT.md`](./CONTRACT_ALIGNMENT.md)
