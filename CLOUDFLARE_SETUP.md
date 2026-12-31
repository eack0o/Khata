# Cloudflare D1 Setup Guide

Khata works 100% offline with zero accounts. This guide is only if you want optional cloud backup and multi-device sync using **your own free Cloudflare D1 database**.

No Worker deployment, no server, and no manual SQL pasting are required.

## What You Need
From the Cloudflare dashboard, you will copy 3 values:
1. **Account ID** (32-character hex string)
2. **Database ID** (UUID)
3. **API Token** scoped to **Account → D1 → Edit** only

---

## Step 1: Create a D1 Database
1. Sign in to [dash.cloudflare.com](https://dash.cloudflare.com/) (free account works).
2. In the left sidebar, open **Storage & databases → D1 SQL database**.
3. Click **Create database** (or **Create**).
4. Enter a name such as `khata-db`, pick a location near you (or leave Automatic), and create it.
5. On the database page, copy the **Database ID** (format: `xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx`).

## Step 2: Copy Your Account ID
1. Look at the browser URL while logged in to Cloudflare:
   `https://dash.cloudflare.com/<ACCOUNT_ID>/...`
2. Copy that 32-character `<ACCOUNT_ID>` (letters `a-f` and digits `0-9`).
   You can also find it on the right sidebar under **Account details → Account ID** on the Workers & Pages or Account home screen.

## Step 3: Create a Scoped API Token
Use a scoped token, never a Global API Key.

1. In the Cloudflare dashboard, go to **Manage Account → Account API tokens** (or profile icon → **My Profile → API Tokens**).
2. Click **Create Token → Create Custom Token**.
3. Give it a name like `Khata D1 Sync`.
4. Under **Permissions**, select:
   - **Account** → **D1** → **Edit**
5. Under **Account Resources**, select **Include → your account** (optional but recommended).
6. Leave **TTL** blank (or set an expiry date and rotate it later).
7. Click **Continue to summary → Create Token**.
8. **Copy the token right away** — Cloudflare only shows it once.

## Step 4: Connect Khata
1. Open **Khata → Settings → Cloud & Backup**.
2. Paste:
   - **Cloudflare Account ID**
   - **D1 Database ID**
   - **API Token**
3. Tap **Test & Save**.

What happens automatically:
- Khata creates the tables (`categories`, `entries`, `loans`, `user_budgets`) and indexes on your D1 database (`cloud/schema.sql` is included in this repo as reference only).
- Your API token is encrypted at rest using the **Android Keystore** (`AES/GCM/NoPadding`).
- Existing local data is pushed, and any newer data from another device connected to the same D1 database is pulled down.

---

## Multi-Device Sync
To sync a second phone with the same data, install Khata on the second phone and paste the same **Account ID**, **Database ID**, and **API Token** (or a second `D1: Edit` token so you can revoke devices individually) into **Settings → Cloud & Backup**.

Changes sync automatically when online, using last-write-wins timestamps (`updated_at_ms`).

## Security Notes
- Khata connects directly to `https://api.cloudflare.com/client/v4/...` over HTTPS with HTTP redirects disabled so your token cannot leak to another host.
- All queries are parameterized (`sql` + `params`), batched under D1's 100-parameter limit.
- Your App lock **4-digit PIN** is never synced to D1.
- Never commit or share your API token. If a token is leaked, revoke it immediately in Cloudflare and create a new one.

## Disconnecting
Open **Settings → Cloud & Backup → Disconnect**. This removes the saved D1 credentials from your phone only. Both your local entries and your remote D1 database stay intact.

## Troubleshooting
- **`Account ID must be a 32-character hex string`** — check for extra spaces or copying the wrong part of the URL.
- **`Database ID must be a valid UUID`** — copy the UUID from D1 database settings, not the database name.
- **`Invalid or expired D1 token (401)` / `(403)`** — make sure the token has **Account → D1 → Edit** permission on the same account that owns the database, and has not expired or been revoked.
- **`Offline (X pending)`** — changes stay safe in local SQLite and retry automatically when connectivity returns, or tap **Sync now** later.
- **No cloud backup wanted?** Leave **Cloud & Backup** empty and export JSON occasionally from **Settings → Import & Export**.
