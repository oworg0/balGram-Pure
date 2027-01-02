# Security & Privacy Policy (DRAFT)

> **Status:** Draft created during Stage 0 preparation. Legal/privacy copy, telemetry defaults, and key-handling policies require maintainer review before public release. Unverified runtime behaviors are marked **`needs-device-verify`**.

## Reporting a Vulnerability

Please do **not** open a public GitHub issue containing exploit details, credentials, private chat content, or unredacted device logs.

- Prefer GitHub Private Vulnerability Reporting (Security Advisories) on `oworg0/balgram-pure` once enabled by the maintainer.
- Alternatively, contact the maintainer through the official channels listed in `README.md` (`@balGramBot` for support intake) with a minimal reproduction summary and request a private channel for details.
- Include the app version (`BalgramBuildInfo.VERSION_NAME`), base version (`APP_VERSION_NAME`), build variant (`debug`/`release`/`standalone`), and whether a stacktrace was retraced with `mapping.txt`.

## Telemetry, Crash Reports & External Endpoints

Based on static inspection of `com.balgram.pure.*` (runtime packet inspection is **`needs-device-verify`**):

| Feature | Config Key (`balgram_pure_config`) | Current Default | Outbound Endpoint / Destination | Data Notes |
| :--- | :--- | :--- | :--- | :--- |
| Anonymized analytics | `pure_analytics_enabled` | `true` | `https://balgram-relay.vercel.app/api/stats` | Random `install_id` UUID, app version/code, Android version, device model, primary ABI, language, and UI/feature flags (`design_style`, `theme_mode`, `proxy_enabled`, `ai_enabled`, `stt_enabled`, `tts_enabled`, `performance_class`). Per `BalgramAnalyticsManager.kt`, does **not** collect phone numbers, usernames, Telegram `userId`, chats, or messages. |
| Crash report upload | `pure_crash_upload_enabled` | `true` | `https://balgram-relay.vercel.app/api/crash` | Stores rotated logs locally under `filesDir/balgram_crashes/` (max 20 files); uploads unsent crash reports on next launch when enabled. Verify stacktrace contents do not expose sensitive extras (`needs-device-verify`). |
| GiD ScamBase sync | `gid_enabled`, `gid_auto_update` | `true` | `https://raw.githubusercontent.com/oworg0/balgram-pure/scambase/scambase.json` | Periodic GET with optional `If-None-Match` ETag; cached under `filesDir/gid_scambase/`. Only compares Telegram user IDs locally against the cached map. |
| Update checker | *(manual/launch)* | — | `https://api.github.com/repos/oworg0/balgram-pure/releases/latest` | Checks latest release metadata. |
| Relay & account helpers | *(opt-in)* | — | `https://balgram-relay.vercel.app` | Device linking (`X-Device-Id`), beta/admin/donor auth, diagnostics, and ban status checks (`BalgramRelayConfig.kt`). |
| User-configured features | *(user-enabled)* | Off until configured | User-defined AI API URL, WebSocket proxy, Google Fonts download, LRCLIB lyrics | Review third-party service privacy policies before enabling. |

### Draft Policy Action Items (Review Before Release)
- [ ] **Telemetry default review:** Decide whether `pure_analytics_enabled` and `pure_crash_upload_enabled` should remain opt-out (`true` by default) or switch to opt-in / first-run consent.
- [ ] **Client-side API key hygiene:** Static review found a hardcoded bearer key literal assigned to `ANALYTICS_API_KEY` in `TMessagesProj/src/main/java/com/balgram/pure/analytics/BalgramAnalyticsManager.kt` (value intentionally omitted here). Rotate or remove client-embedded secrets, as APK strings are trivially extractable.
- [ ] **Logging audit:** Review `android.util.Log.d` in `AyuGhostManager.kt` and `FileLog` calls in `AyuDatabaseHelper.kt`, `AyuMediaManager.kt`, `AyuMessageManager.kt`, and `VideoSubtitlesHelper.kt` to guarantee release builds never log message content, tokens, or PII (`needs-device-verify`).
- [ ] **No Firebase Crashlytics secrets / keystores in git:** Release signing credentials must come solely from local `local.properties` or GitHub Actions secrets (`BALGRAM_KEYSTORE_BASE64`, `BALGRAM_STORE_PASSWORD`, `BALGRAM_KEY_ALIAS`, `BALGRAM_KEY_PASSWORD`). Verify `TMessagesProj_App/google-services.json` and `TMessagesProj/config/release.keystore` fallback policy before public releases.

## Sensitive Local Data

- **Ghost / history preservation (`AyuDatabaseHelper`):** Deleted and edited messages saved locally inside app-private storage are sensitive user data. Treat local exports and device backups accordingly.
- **Preferences & keys (`balgram_pure_config`, `DeviceSecureStorage`):** User-provided AI API keys, proxy settings, and device tokens are stored locally. Do not include raw preferences dumps in bug reports.
- **Backups:** Verify cloud/local backup exclusion and encryption behavior for sensitive entries (`needs-device-verify`).

## Licensing & GPL-2.0 Obligations

- **balGram Pure** is a third-party fork of [Telegram for Android](https://github.com/DrKLO/Telegram) licensed under **GNU General Public License v2.0** (`LICENSE`).
- Any redistributed build or derivative fork must:
  - Keep its corresponding source code open under **GPL-2.0** and preserve upstream attributions and license notices.
  - Use its own `applicationId`, Telegram `APP_ID` / `APP_HASH`, signing keystore, app branding, logo, and community links.
- Note on current repo: `TMessagesProj/src/main/res/raw/tg_keep.xml` retains upstream Google/Firebase keep rules; verify FOSS compliance and unused SDK surface (`needs-device-verify`).

## Supported Versions

Only the latest release/active development branch receives security updates. Currently tracked baseline: `13.4.6` (`1.0.0-beta.1`), preparing for upstream `13.5.0` rebase.
