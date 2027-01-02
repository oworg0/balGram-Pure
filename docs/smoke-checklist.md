# Manual Device Smoke Checklist — balGram Pure (`needs-device-verify`)

> **Status:** Draft Stage 0 checklist for execution once local Android SDK/NDK build and physical device/emulator access return.
>
> **Baseline:** `gradle.properties` `APP_VERSION_NAME=13.4.6` (`APP_VERSION_CODE=7423`), `BalgramBuildInfo.VERSION_NAME=1.0.0-beta.1`. Re-run after the upstream `13.5.0` rebase and on every `release` build with `shrinkResources=true`.

## Build Metadata & Artifacts (Record Before Testing)
- [ ] Variant built: `afatDebug` / `afatRelease` / `afatStandalone` (`needs-device-verify`)
- [ ] Commit SHA / tag recorded: `________`
- [ ] `BuildConfig.IS_LITE` value (once introduced in Gradle): `________`
- [ ] Release `mapping.txt` archived alongside APK for crash retracing (`TMessagesProj_App/build/outputs/mapping/afatRelease/mapping.txt`) (`needs-device-verify`)
- [ ] Verify APK ABI matches `arm64-v8a` and installs cleanly over previous build without signature mismatch (`needs-device-verify`)

## 1. Cold Start & Stability (`ApplicationLoader`, `LaunchActivity`)
- [ ] First launch completes without crash or ANR (`PureThemeManager` / `BalgramConfig` / `BalgramIconPackManager` / `GidScamBaseManager` / `TgWsProxyManager` initialized safely) (`needs-device-verify`)
- [ ] Warm restart and force-stop restart preserve preferences and active theme/icon pack (`needs-device-verify`)
- [ ] `BalgramCrashHandler` log directory works and does not swallow uncaught exceptions (`needs-device-verify`)
- [ ] Predictive back gesture works smoothly across dialogs, chat, settings, and bottom sheets (`ActionBarLayout`, `PredictiveBackHelper`) (`needs-device-verify`)

## 2. Accounts, Dialogs & Navigation (`DialogsActivity`, `MainTabsActivity`, `BaseFragment`)
- [ ] Login / session restoration works; switching between multiple accounts keeps account-isolated state intact (`needs-device-verify`)
- [ ] `DialogsActivity` renders chats, avatars, badges, dividers, compact mode, and scroll performance smoothly (`needs-device-verify`)
- [ ] `MainTabsActivity` dock order, custom tabs (including Music tab), and `Pill Stack` widgets/unread counters update correctly (`needs-device-verify`)
- [ ] Local pins survive app restart and do not conflict with server-side Telegram pins (`needs-device-verify`)
- [ ] Deep links open target Telegram chats and balGram settings pages cleanly (`needs-device-verify`)

## 3. Chat, Ghost Mode & History (`ChatActivity`, `ChatMessageCell`, `MessagesController`)
- [ ] Opening chats, scrolling long histories, sending text/media/stickers/voice notes, replying, editing, forwarding, and deleting work (`needs-device-verify`)
- [ ] Design styles switch cleanly: `Classic`, `Old Classic`, `Minimal Pill` (`needs-device-verify`)
- [ ] Message filters hide/show banner properly without losing underlying Telegram messages (`needs-device-verify`)
- [ ] Ghost mode toggles behave as expected (no accidental read receipts/typing indicators when enabled) (`needs-device-verify`)
- [ ] Deleted/edited message preservation (`AyuMessageManager` / `AyuDatabaseHelper`) captures test edits/deletes locally without UI glitches (`needs-device-verify`)
- [ ] GiD ScamBase badge renders in chat header, dialogs, and profile without colliding with Premium/emoji status, and tap opens warning details dialog (`needs-device-verify`)

## 4. `shrinkResources` & Icon Packs (`TMessagesProj/src/main/res/raw/keep.xml`)
- [ ] On a **release/standalone** build (`minifyEnabled=true`, `shrinkResources=true`), switch through **all 6 built-in custom icon packs** (`solar_linear`, `solar_bold`, `pure_minimal`, `ios_sf`, `material_rounded`, `sharp_geo`) and back to `telegram` — confirm zero missing/blank icons (`needs-device-verify`)
- [ ] Enable seasonal icon sync and verify `bgip_sea_*` icons resolve cleanly with no fallback gaps (`needs-device-verify`)
- [ ] Export template `.zip` and import a custom `.zip` icon pack; confirm icons tint/untint correctly per manifest (`needs-device-verify`)
- [ ] Switch alternate launcher icons (`BalgramIconManager`) and verify app relaunch works and keeps at least one enabled `<activity-alias>` (`needs-device-verify`)
- [ ] Verify APK upgrade keeps existing launcher icon / default `DefaultIcon` entry point (`needs-device-verify`)

## 5. Productivity, AI, Smart Input & Media
- [ ] Inline `=` smart input evaluates expressions and currency conversion without breaking IME, replies, or editing (`needs-device-verify`)
- [ ] AI chat sheet opens, respects configured profile/role, handles offline/error cleanly, and never leaks keys to logs (`needs-device-verify`)
- [ ] Speech STT/TTS sheets open, request permissions only on demand, and recover cleanly if canceled (`needs-device-verify`)
- [ ] Music tab imports local device audio, plays via `MediaController`/Media3 session, handles queue/sleep timer/LRCLIB lyrics (`needs-device-verify`)
- [ ] Built-in PDF/HTML document viewers open sample files without crashes (`needs-device-verify`)
- [ ] Built-in fonts and downloaded Google Fonts apply and survive restart (`needs-device-verify`)

## 6. Network, GiD ScamBase, Privacy & Backups
- [ ] Built-in WebSocket proxy starts/stops cleanly, shows diagnostics, and falls back without hanging MTProto (`SharedConfig`, `ConnectionsManager`) (`needs-device-verify`)
- [ ] GiD ScamBase manual refresh downloads valid `scambase.json` (HTTP 200 / 304 ETag) and local clear/import works (`needs-device-verify`)
- [ ] Disabling analytics (`pure_analytics_enabled`) and crash upload (`pure_crash_upload_enabled`) stops outbound calls (`needs-device-verify`)
- [ ] Backup export/restore preserves `balgram_pure_config` settings cleanly (`needs-device-verify`)
- [ ] Wallet card customizer renders without glitches on target device (`needs-device-verify`)
- [ ] Performance/animation toggles (`SharedConfig.chatBlurEnabled`, `animationsEnabled`, low/avg/high perf classes) behave properly (`needs-device-verify`)

## 7. Upstream `13.5.0` Rebase Sign-Off
- [ ] Re-check all 8 `P0-Core` and 11 `P0-High` files in `docs/hooks-inventory-13.5.0.md` (`needs-device-verify`)
- [ ] Confirm `git grep -l 'com\.balgram\.pure' TMessagesProj/src/main/java/org/telegram/ | wc -l` matches updated inventory (`needs-device-verify`)
- [ ] Confirm `TLRPC`-importing custom files (24 baseline) compile and serialize cleanly (`needs-device-verify`)
- [ ] Verify NoOp FOSS stubs (`NoOpLocationProvider`, `NoOpMapsProvider`, `NoOpPushProvider`) behave as expected (`needs-device-verify`)
