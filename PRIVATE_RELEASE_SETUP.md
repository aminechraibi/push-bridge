# PushBridge — Easy Private APK Release Setup

This guide explains how to build and release your personal **PushBridge Android APK** automatically on GitHub inside a **separate private repository** — without needing Android Studio or the Android SDK on your PC, and without exposing your `google-services.json`, signing key, or personal APK to the public.

---

## How It Works (In Plain English)

1. **You push code to this public repository (`main` or `master`).**
2. **`.github/workflows/ci-public.yml`** runs Android and backend tests here.
3. If everything passes, it automatically pushes the code to your **private repository**.
4. **`.github/workflows/private-release.yml`** runs inside your private repository, signs your APK using your private secrets, and publishes it under **Releases** in that private repository (visible only to you).

You only have to do the setup below **once**.

---

## Step 1: Create Your Private Repo on GitHub

1. Go to GitHub -> **New repository**.
2. Name it something like `pushbridge-private`.
3. Choose **Private**.
4. Leave it **empty** (do **not** add a README, `.gitignore`, or license), then click **Create repository**.

---

## Step 2: Prepare Your Signing Key and `google-services.json`

### A. Create a release keystore (skip if you already have a `.jks` file)
Run this once on any machine with Java (or in a free GitHub Codespace in your browser):

```bash
keytool -genkeypair -v -keystore my-upload-key.jks -storepass YOUR_STORE_PASS -alias upload -keypass YOUR_KEY_PASS -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=PushBridge,O=Personal,C=US"
```

> Keep `my-upload-key.jks` backed up safely on your computer or password manager. **Never commit it to Git.**

### B. Convert both files into single-line Base64 text

- **Windows PowerShell:**
  ```powershell
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("my-upload-key.jks"))
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("google-services.json"))
  ```

- **Linux:**
  ```bash
  base64 -w 0 my-upload-key.jks
  base64 -w 0 google-services.json
  ```

- **macOS:**
  ```bash
  base64 -i my-upload-key.jks | tr -d '\n'
  base64 -i google-services.json | tr -d '\n'
  ```

---

## Step 3: Configure Your Private Repo

1. Open your **private repo** (`pushbridge-private`) on GitHub.
2. Allow workflow releases:
   - Go to **Settings -> Actions -> General**.
   - Under **Workflow permissions**, select **Read and write permissions** -> click **Save**.
3. Add the 5 secrets:
   - Go to **Settings -> Secrets and variables -> Actions -> New repository secret** and add:

| Secret Name | What to Paste |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Base64 text of `my-upload-key.jks` |
| `ANDROID_KEYSTORE_PASSWORD` | Your keystore password (`YOUR_STORE_PASS`) |
| `ANDROID_KEY_ALIAS` | Your key alias (for example `upload`) |
| `ANDROID_KEY_PASSWORD` | Your key password (`YOUR_KEY_PASS`) |
| `GOOGLE_SERVICES_JSON_BASE64` | Base64 text of `google-services.json` from Firebase |

---

## Step 4: Connect This Public Repo to Your Private Repo

GitHub needs a scoped access token so this public repo is allowed to push into your private repo and trigger its workflow.

1. Create the token:
   - Click your GitHub profile picture (top-right) -> **Settings**.
   - Scroll down (bottom-left) to **Developer settings -> Personal access tokens -> Fine-grained tokens -> Generate new token**.
   - Under **Repository access**, choose **Only select repositories** -> pick **`pushbridge-private`**.
   - Under **Permissions -> Repository permissions**, set:
     - **Contents**: **Read and write**
     - **Workflows**: **Read and write** *(important: needed because `.github/workflows/` files are synced)*
   - Click **Generate token** and copy it (`github_pat_...`).

2. Add 2 secrets to **this public repo** (**Settings -> Secrets and variables -> Actions -> New repository secret**):

| Secret Name | What to Paste |
|---|---|
| `PRIVATE_REPO` | `YOUR_USERNAME/pushbridge-private` |
| `PRIVATE_REPO_TOKEN` | The `github_pat_...` token you just created |

---

## Your Day-to-Day Workflow (After Setup)

- **Normal code updates:** Just push to `main` in this public repo. Both Android and backend tests run here, then the code syncs to your private repo. If the app version hasn't changed, the private repo runs tests and skips creating a duplicate release.
- **When you want a new signed APK release:**
  1. Open `app/build.gradle.kts` and increase `versionCode` (e.g. `1` -> `2`) and `versionName` (e.g. `"1.0"` -> `"1.1"`).
  2. Commit and push to `main` in this public repo.
  3. Wait a few minutes, then open **`pushbridge-private` -> Releases** on GitHub and download `pushbridge-v1.1.apk` onto your phone.

---

## Quick Troubleshooting

- **Sync step fails to push `.github/workflows/`:** Make sure `PRIVATE_REPO_TOKEN` has **Workflows: Read and write** enabled (not just Contents).
- **Release step says "Tag already exists; skipping release":** That is normal on commits where you didn't bump `versionName` and `versionCode` in `app/build.gradle.kts`. Bump both when you want a new APK build.
- **Release fails with 403 / permission denied when creating tag or release:** In `pushbridge-private`, open **Settings -> Actions -> General -> Workflow permissions** and enable **Read and write permissions**.
- **Public repo says `PRIVATE_REPO or PRIVATE_REPO_TOKEN secret is not configured`:** Add both secrets in this public repo (Step 4).
