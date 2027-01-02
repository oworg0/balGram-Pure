# Security & Privacy Policy (DRAFT)

> **Status:** Updated during Stage 0 → `merge-13.5.0` reconciliation to reflect implemented Stage 2 security hardening. Legal/privacy copy, release signing/SPKI key pinning, and runtime behaviors still require maintainer/device review before public release. Unverified runtime behaviors are marked **`needs-device-verify`**.

## Reporting a Vulnerability

Please do **not** open a public GitHub issue containing exploit details, credentials, private chat content, or unredacted device logs.

- Prefer GitHub Private Vulnerability Reporting (Security Advisories) on `oworg0/balgram-pure` once enabled by the maintainer.
- Alternatively, contact the maintainer through the official channels listed in `README.md` (`@balGramBot` for support intake) with a minimal reproduction summary and request a private channel for details.
- Include the app version (`BalgramBuildInfo.VERSION_NAME`), base version (`APP_VERSION_NAME`), build variant (`debug`/`release`/`standalone`), and whether a stacktrace was retraced with `mapping.txt`.

## Telemetry, Crash Reports & External Endpoints

Based on static inspection of `com.balgram.pure.*` on `merge-13.5.0` (runtime packet inspection is **`needs-device-verify`**):

| Feature | Config Key (`balgram_pure_config`) | Current Default | Outbound Endpoint / Destination | Data Notes |
| :--- | :--- | :--- | :--- | :--- |
| Anonymized analytics | `pure_analytics_enabled` | **`false` (opt-in)** | `https://balgram-relay.vercel.app/api/stats` | Disabled by default pending first-launch consent UI hook in `LaunchActivity` (`pure_telemetry_consent_shown`). When enabled, sends random `install_id` UUID, app version/code, Android version, device model, primary ABI, language, and UI/feature flags. Hardcoded `ANALYTICS_API_KEY` was removed (`""`). Errors are sanitized with `BalgramRedactor`. |
| Crash report upload | `pure_crash_upload_enabled` | **`false` (opt-in)** | `https://balgram-relay.vercel.app/api/crash` | Disabled by default pending consent UI hook. Stores rotated logs locally under `filesDir/balgram_crashes/` (max 20 files), redacted via `BalgramRedactor.redactExceptionText` / `redactCrashReport`. Hardcoded `CRASH_API_KEY` is empty (`""`). |
| GiD ScamBase sync | `gid_enabled`, `gid_auto_update` | `true` | `https://raw.githubusercontent.com/oworg0/balgram-pure/scambase/scambase.json` | Periodic GET with optional `If-None-Match` ETag; validated by `RemoteManifestVerifier`; cached under `filesDir/gid_scambase/`. Only compares Telegram user IDs locally against the cached map. |
| Update checker | *(manual/launch)* | — | `https://api.github.com/repos/oworg0/balgram-pure/releases/latest` | Checks latest release metadata; APK integrity hook implemented in `UpdateIntegrityVerifier`. |
| Relay & account helpers | *(opt-in)* | — | `https://balgram-relay.vercel.app` | Device linking (`X-Device-Id`), beta/admin/donor auth, diagnostics, and ban status checks (`BalgramRelayConfig.kt`). |
| User-configured features | *(user-enabled)* | Off until configured | User-defined AI API URL, WebSocket proxy, Google Fonts download, LRCLIB lyrics | Review third-party service privacy policies before enabling. |

### Implemented Stage 2 Controls & Remaining Action Items
- [x] **Telemetry defaults switched to opt-in:** `pure_analytics_enabled` and `pure_crash_upload_enabled` now default to `false` in `BalgramAiSecurityConfig.kt` (via `BalgramConfig` facade).
  - [ ] Remaining: Wire first-launch consent dialog using `KEY_TELEMETRY_CONSENT_SHOWN` (`pure_telemetry_consent_shown`) in `LaunchActivity` (`needs-device-verify`).
- [x] **Client-side API key removed:** Hardcoded bearer key literal assigned to `ANALYTICS_API_KEY` in `TMessagesProj/src/main/java/com/balgram/pure/analytics/BalgramAnalyticsManager.kt` has been removed (now `""`; `CRASH_API_KEY = ""`).
  - [ ] Remaining: Confirm relay endpoint accepts unauthenticated rate-limited POST or inject keys via `BuildConfig` at release build time (`needs-device-verify`).
- [x] **Log & crash redaction (`BalgramRedactor`):** `com.balgram.pure.security.BalgramRedactor` redacts auth headers, query secrets, known token prefixes (`bg_live_`, `gsk_`, `sk-`, `AIza`, JWT), phone numbers, labeled IDs, message bodies, and standalone 8–15 digit integers in crash reports, analytics errors, and `TgWsProxyLogger`. Logging calls in `AyuGhostManager.kt`, `AyuDatabaseHelper.kt`, `AyuMediaManager.kt`, `AyuMessageManager.kt`, and `VideoSubtitlesHelper.kt` have been audited and redacted (`needs-device-verify`).
- [x] **Network transport hardening (`network_security_config.xml`):** `AndroidManifest.xml` sets `android:usesCleartextTraffic="false"` and references `@xml/network_security_config`, enforcing HTTPS globally and for own relay/GitHub/AI/STT domains while permitting cleartext only on loopback (`localhost`, `127.0.0.1`, `10.0.2.2`) for `LocalWsProxyServer` and optional local Ollama servers (`needs-device-verify`).
- [x] **Remote feed & update verification:**
  - `com.balgram.pure.security.RemoteManifestVerifier` validates HTTPS scheme, payload size, schema bounds, and optional ECDSA P-256 signatures for `badges.json` and `scambase.json` (fails closed when pinned SPKI key is set).
  - `com.balgram.pure.security.UpdateIntegrityVerifier` provides APK signing-certificate SHA-256 verification (falls back to matching the installed app's own cert until `EXPECTED_SIGNING_CERT_SHA256` is pinned in release builds).
  - [ ] Remaining: Populate release SPKI public keys and certificate SHA-256 fingerprints in CI/release build config (`needs-device-verify`).
- [ ] **No Firebase Crashlytics secrets / keystores in git:** Release signing credentials must come solely from local `local.properties` or GitHub Actions secrets (`BALGRAM_KEYSTORE_BASE64`, `BALGRAM_STORE_PASSWORD`, `BALGRAM_KEY_ALIAS`, `BALGRAM_KEY_PASSWORD`). Verify `TMessagesProj_App/google-services.json` and `TMessagesProj/config/release.keystore` fallback policy before public releases.

## Sensitive Local Data & Backups

- **Hardware-backed encrypted vault (`DeviceSecureStorage`):** `com.balgram.pure.relay.DeviceSecureStorage` stores device-bound tokens (`admin_device_token`, `donor_user_token`, `device_id`) and migrated API secrets (`ai_api_key`, `stt_groq_api_key`, `tgws_cf_worker_secret`, per-profile AI keys) encrypted with AndroidKeyStore under `context.noBackupFilesDir/balgram_device_vault.bin`, outside `BalgramConfig` SharedPreferences (`needs-device-verify`).
- **Ghost / history preservation (`AyuDatabaseHelper`):** Deleted and edited messages saved locally inside app-private storage (`balgram_ayu.db` and `ayu_media/`) are sensitive user data.
- **Backup exclusions (`backup_rules.xml` & `data_extraction_rules.xml`):**
  - `TMessagesProj/src/main/res/xml/backup_rules.xml` (API 23–30) and `data_extraction_rules.xml` (API 31+ `cloud-backup` & `device-transfer`) exclude `balgram_ayu.db` (+ WAL/SHM/journal), `saved_tokens*.xml`, `userconfig*.xml`, `logininfo2*.xml`, `mainconfig.xml`, `balgram_pure_config.xml`, `balgram_pure_bans.xml`, `balgram_device_vault.bin`, `ayu_media`, `balgram_crashes`, `logs`, `balgram_exports`, `balgram_badges`, `gid_scambase`, `speech_models`, `tgnet.dat`, `cache4.db`, and `no_backup`.
  - **Remaining caveat:** `android:allowBackup="true"` and `android:backupAgent=".BackupAgent"` are temporarily retained in `TMessagesProj/src/main/AndroidManifest.xml` for upstream key-value backup compatibility (`saved_tokens` / `saved_tokens_login`). Evaluate setting `android:allowBackup="false"` if cross-device upstream token restore is not desired (`needs-device-verify`).

## Licensing & GPL-2.0 Obligations

- **balGram Pure** is a third-party fork of [Telegram for Android](https://github.com/DrKLO/Telegram) licensed under **GNU General Public License v2.0** (`LICENSE`).
- Any redistributed build or derivative fork must:
  - Keep its corresponding source code open under **GPL-2.0** and preserve upstream attributions and license notices.
  - Use its own `applicationId`, Telegram `APP_ID` / `APP_HASH`, signing keystore, app branding, logo, and community links.
- Note on current repo: `TMessagesProj/src/main/res/raw/tg_keep.xml` retains upstream Google/Firebase keep rules; verify FOSS compliance and unused SDK surface (`needs-device-verify`).

## Supported Versions

Only the latest release/active development branch receives security updates. Currently tracked baseline: `13.4.6` (`1.0.0-beta.1`) on `merge-13.5.0`, preparing for upstream `13.5.0` rebase.
