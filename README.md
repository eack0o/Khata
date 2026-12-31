# Khata

Minimal, offline-first native Android expense tracker built for Nepal (`NPR` / `Rs.`).
No accounts, no ads, no trackers, no Google services, and no built-in server. Your data stays on your device unless you connect your own Cloudflare D1 database.

Package: `com.khata.expensetracker` · Version: `0.7.0` (`versionCode 46`) · Min Android: `8.0 (API 26)` · Target: `Android 14 (API 34)`

## Highlights

### Auto Entry from Receipts & Screenshots
- Share any payment PDF (`ACTION_SEND` / `ACTION_VIEW`) or screenshot (`image/*`) directly to **Khata** from your wallet or gallery.
- **100% offline parsing** — nothing is uploaded to any cloud OCR API:
  - Pure-Java PDF text extraction (`PdfTextExtractor` with FlateDecode & `ToUnicode` CMap support, zip-bomb capped at 8 MB / 64 streams).
  - Offline Tesseract 4.8.0 OCR (`TessOcr`) for payment screenshots and image-only PDFs.
- Auto-detects amount, service charge breakdown, date, reference number, remarks, and payment provider for **eSewa**, **Khalti**, **Nabil Bank**, **Fonepay**, **connectIPS**, **NepalPay / NepalQR**, **IME Pay**, **Prabhu Pay**, and generic bank receipts.
- Opens a quick review screen before saving — and works safely from the share sheet even when App lock is enabled, without exposing existing entries or unlocking the main app.

### Core Expense Tracking
- Fast manual entry (`Expense | Income`), amount in `NPR`, category picker with inline `+ Add`, date picker (blocks future dates), mandatory remarks, and payment method selection.
- Monthly Home view with a compact `Income | Expense | Balance` summary card, month switcher, and daily grouped entries.
- Separate **Loans** ledger (`Lent` / `Borrowed`, `Owed to you` / `You owe`, active and settled status) so personal loans never distort your Income, Expense, or Budgets.
- 10 payment methods (`Cash`, `eSewa`, `Khalti`, `Nabil Bank`, `IME Pay`, `Fonepay`, `connectIPS`, `NepalPay`, `Prabhu Pay`, `Mobile Banking`) with clean color monogram badges (no third-party trademarked logos).

### Budgets & Charts
- **Monthly Budget** automatically calculates daily and weekly pacing using `(budget - spent) / daysLeft`, plus Spending Pace tracking.
- **Split Budget** lets you allocate your monthly budget across any categories, with a one-tap **Recommended (50/30/20)** Needs / Wants / Savings split and per-category spent/remaining ledger lines.
- **Charts** (`Day | Week | Month | Year`) drawn natively on `Canvas` (zero chart libraries): comparison bars, flat donut chart, and horizontal category breakdowns.

### Search & Calendar
- Instant in-memory **Search** across all months matching category, remarks, amount, reference number, source (`manual` / `pdf`), provider name, and both AD and BS dates.
- Filter by `All | Expense | Income` with live entry count and totals.
- Full **Bikram Samvat (BS)** and **Gregorian (AD)** calendar toggle covering `2070–2099 BS` (underlying database stays in UTC epoch timestamps so switching never rewrites your history).

### Appearance & Categories
- 4 complete flat themes — **Default** (monochrome), **Forest**, **Terracotta**, and **Cobalt** — each with Light, Dark, and System modes plus circular reveal transitions.
- Custom **Khata** geometric wordmark drawn on `Canvas` with an adaptive launcher icon.
- **85 unique flat vector category icons** with automatic English and Romanized Nepali keyword matching when creating or editing categories.

### Export, Import & Backup
- Export customizable ranges: **Day** (calendar picker), **Week**, **Month**, **Year**, **Custom**, or **All** — blocks future/empty exports automatically.
- 5 export formats via Android Storage Access Framework:
  - **JSON** (full backup incl. charges, buckets, and providers)
  - **CSV** (RFC 4180, formula-injection protected)
  - **Excel (`.xlsx`)** (native OOXML)
  - **PDF** (paginated A4 statement with `Khata` wordmark and bottom totals footer)
  - **PNG** (`1080px` summary image with `Khata` wordmark and bottom totals footer)
- **Import** JSON or CSV backups (5 MB cap, BOM stripping, future-date skip, automatic deduplication).
- Tracks your last local export timestamp in **Settings -> Cloud & Backup**.

### Security & Privacy
- Optional **App lock** with a 5-minute idle session (persists across Recents swipes) and `FLAG_SECURE` screen protection.
- Supports **Android biometric / device credential** (`BIOMETRIC_STRONG | DEVICE_CREDENTIAL`) plus a local **4-digit Khata PIN** (salted PBKDF2-SHA256, 100k iterations, 30s lockout after 5 failed attempts, never synced).
- PIN onboarding waits until you save your first entry instead of interrupting first launch; unlock screen includes a quick `Use fingerprint instead?` shortcut.
- `android:allowBackup="false"` keeps financial data off third-party automatic cloud backups.
- All sync requests disable HTTP redirects so bearer tokens cannot leak to other hosts.

### Optional Bring-Your-Own Cloudflare D1 Sync
No Khata account, no email OTP, and no middleman Worker required. Connect directly to your own Cloudflare D1 database:

1. In Cloudflare Dashboard -> **Storage & databases -> D1 SQL database**, create a database and copy the **Database ID** (UUID).
2. Copy your 32-character **Account ID** from the dashboard URL or sidebar.
3. Go to **Manage Account -> Account API tokens -> Create Token** -> create a custom token with **Account -> D1 -> Edit** permission only (do not use a Global API Key).
4. In Khata, open **Settings -> Cloud & Backup**, paste all three values, and tap **Test & Save**.

Details:
- Tables (`categories`, `entries`, `loans`, `user_budgets`) are created automatically on first connect (`cloud/schema.sql` is included for reference only).
- API token is encrypted at rest using the **Android Keystore** (`AES/GCM/NoPadding`).
- Uses batched, parameterized SQL queries (strictly under D1's 100-parameter limit) and only clears local pending flags after D1 returns `success: true`.
- When disconnected, Khata makes zero network requests and runs 100% locally.

## Project Structure
- `AndroidManifest.xml` — package `com.khata.expensetracker`, minSdk 26, targetSdk 34
- `build.sh` — direct CLI build script (`aapt2` + `javac` + `d8` + `apksigner`, no Gradle)
- `res/` — themes, attrs, 85 category icons, UI vectors, adaptive launcher icon
- `src/com/khata/expensetracker/`
  - `data/` — `KhataDb`, `Models`, `Format`, `BsCalendar`, `CategoryBuckets`, `CategoryIcons`, `PaymentProviders`, `Prefs`, `SecurePrefs`
  - `pdf/` — `PdfTextExtractor`, `ReceiptParser`, `TessOcr`
  - `export/` — `Exporter` (JSON / CSV / XLSX), `Importer` (JSON / CSV)
  - `sync/` — `SyncManager` (direct D1 REST API), `SyncJobService`
  - `ui/` — `MainActivity`, `EntryActivity`, `BudgetsActivity`, `SplitBudgetActivity`, `LoansActivity`, `ChartsActivity`, `ChartViews`, `SearchActivity`, `SettingsActivity`, `LockActivity`, `AppLock`, `StatementExporter` (PDF / PNG), `ThemeHelper`, `UiKit`, `Motion`, `KhataWordmarkView`
- `cloud/schema.sql` — single-user D1 schema reference
- `tests/HostTests.java` — pure-Java host tests

## Build from Source
Requires `aapt2`, `javac`, `d8`, `apksigner`, `keytool`, Android API 34 `android.jar`, and `tesseract4android-4.8.0.aar` + `eng.traineddata` in `$HOME/.android-sdk/deps/`:

```sh
./build.sh
```

Sign with a release keystore:

```sh
KEYSTORE=/path/to/release.keystore KEY_ALIAS=myalias STORE_PASS=... KEY_PASS=... ./build.sh
```

## License
[MIT](LICENSE)
