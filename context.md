# Context for balGram Pure Project Agent

## 1. What This Repository Is

balGram Pure is an Android fork of Telegram for Android. It keeps Telegram's official networking, message, UI, media, and account systems while adding a separate client layer under `com.balgram.pure.*`.

Primary goal: provide a lightweight, zero-clutter Telegram client with:

- PureTheme and extensive appearance customization.
- Ghost mode and local message/history preservation.
- AI chat, speech, smart text, translation, and productivity tools.
- Music, lyrics, playlist, and media tooling.
- Network/proxy tools and diagnostics.
- Wallet, community, badges, icons, and launch/UI helpers.

The project is GPL-2.0. Forks must use their own application ID, Telegram `APP_ID`/`APP_HASH`, signing credentials, branding, and community links.

## 2. Product and Technical Identity

- Repository: `oworg0/balGram-Pure`
- Product name: `balGram Pure`
- Application package: `com.balgram.pure`
- Base application namespace: `org.telegram.messenger.regular`
- Standalone namespace: `org.telegram.messenger.web`
- Version in `gradle.properties`: `13.4.6`
- Version code: `7423`
- Minimum Android SDK: `23`
- Test module minimum SDK: `26`
- Target SDK: `36`
- Compile SDK/build tools: `36` / `36.0.0`
- NDK: `27.2.12479018`
- CMake: `3.22.1`
- Java/Kotlin target: `17`
- AGP: `9.5.2`
- Kotlin plugin: `2.2.10`
- License: GPL-2.0

The README describes Android 6.0 as the minimum and Android 10+ as recommended for full theming and predictive back behavior.

## 3. Repository Map

### Root-level build and project files

- `settings.gradle`: Gradle modules and included media3 build.
- `build.gradle`: root repositories and shared Android resource rules.
- `gradle.properties`: versions, package name, signing defaults, Gradle JVM settings.
- `buildSrc/`: custom Gradle plugins that support Telegram builds and scheme tests.
- `Dockerfile`: reproducible Linux build environment for Android SDK/NDK and APK/AAB variants.
- `.github/workflows/build.yml`: arm64 APK CI build for tags and manual runs.
- `.gitmodules`: native and third-party submodule inventory.
- `README.md`: public product/build overview.
- `LICENSE`: GPL-2.0 license.
- `TMessagesProj/config/release.keystore`: fallback signing keystore used by Gradle.
- `gradle/wrapper/`: Gradle wrapper.
- `Tools/`: HTML/utility tools used for emoji/texture-related work.

### Gradle modules

- `TMessagesProj`: main Android library and most application source.
- `TMessagesProj_App`: regular/GMS-style application package.
- `TMessagesProj_AppStandalone`: web/standalone application package.
- `TMessagesProj_AppTests`: instrumentation/scheme test application.
- `TMessagesProj_Modules/webrtc`: local WebRTC module.
- `TMessagesProj_Modules/jlatexmath`: local LaTeX math module.
- `TMessagesProj_Modules/media`: Media3 submodule/included build.
- `TMessagesProj_AppHuawei` and `TMessagesProj_AppHockeyApp`: present as source but excluded from current `settings.gradle` dependencies.

The main app module depends on `TMessagesProj`. Custom code is mostly inside `TMessagesProj`, not duplicated across app wrappers.

## 4. Main Source Areas

### Stock/upstream Telegram source

The largest source namespace is:

- `TMessagesProj/src/main/java/org/telegram/messenger/*`: application, accounts, storage, messaging, media, network, notifications.
- `TMessagesProj/src/main/java/org/telegram/tgnet/*`: Telegram TL and MTProto generated/low-level networking code.
- `TMessagesProj/src/main/java/org/telegram/ui/*`: fragments, activities, cells, components, settings, chat UI.
- `TMessagesProj/src/main/java/org/telegram/ui/Cells/*`: reusable list/message/cell views.
- `TMessagesProj/src/main/java/org/telegram/ui/Components/*`: reusable UI components.
- `TMessagesProj/src/main/java/org/telegram/ui/ActionBar/*`: fragment/action-bar/layout foundation.

Treat `org.telegram.*` as upstream-based code with targeted local modifications. Preserve upstream behavior unless the task explicitly changes it.

### balGram Pure custom source

The custom namespace is `TMessagesProj/src/main/java/com/balgram/pure/`.

Top-level feature groups:

- `about/`: build information, update checks, support configuration, backup.
- `ai/`: AI service profiles, roles, API client, and chat sheet.
- `analytics/`: local usage/daily statistics.
- `badges/`: badge rendering and management.
- `config/`: central balGram settings and defaults.
- `crash/`: crash handling and pending report delivery.
- `data/ayu/`: ghost manager, local history database, message and media storage.
- `data/filters/`: message filtering rules and manager.
- `data/gid/`: GID scam database/cache.
- `data/pins/`: local pin behavior.
- `deeplink/`: app/router and settings deep links.
- `i18n/`: Russian/English localization helpers.
- `icons/`: icon packs, custom zip packs, icon resources and picker.
- `media/`: document/PDF/HTML viewers, noise suppression, subtitles, video and dynamic backdrop helpers.
- `network/`: WebSocket proxy service, engine, routes, warm pool, logging and diagnostics.
- `noref/`: referral removal/highlighting behavior.
- `pillstack/`: pill widgets, presets, badges, settings and editor.
- `player/`: local music library, queue, playlists, sleep timer, recap and music UI.
- `profile/`: registration-date estimation and profile helpers.
- `relay/`: beta access, cloud backup, device secure storage, relay configuration and donors.
- `seasonal/`: seasonal themes and overlays.
- `smarttext/`: currency conversion and inline smart input.
- `speech/`: STT and TTS managers and sheets.
- `ui/`: settings pages and UI-specific feature layers.
- `utils/`: chat, profile, phone, text and Telegram tweak helpers.
- `wallet/`: wallet card config, rendering and customization.

There are approximately 175 Kotlin/Java files in `com.balgram/pure/`.

## 5. Feature Connections

### Settings

`BalgramPureSettingsActivity` is the main balGram settings hub. It uses:

- `BalgramSettingsUi` for cards, rows, colors and layout.
- `BalgramSettingsSearchIndex` for settings search.
- `BalgramLocale` for Russian/English text.
- `BalgramIconManager` for alternate app icon state.
- `BalgramUpdateChecker` and `BalgramNoticeBannerHelper` for updates/notices.
- `BalgramPureSettingsActivity` feature rows that open dedicated feature fragments/activities.

Settings are mostly driven through `BalgramConfig`, backed by SharedPreferences `balgram_pure_config`. Stock Telegram preferences remain separate.

### Appearance and theme

Key classes:

- `PureThemeManager`, `PureThemePalette`, `PureUiStyleHelper`.
- `PureSettingsStyleHelper`, `PureGraphicsHelper`, `PureDrawableFactory`.
- `PureDockBackdropHelper`, `PureDockScrollController`.
- `ClassicDrawerView`, `PureSpringHelper`.
- `Font...` classes under `ui/fonts/`.
- `BalgramIconManager`, `BalgramIconPackManager`.
- `SeasonalThemeManager`, `SeasonalOverlayView`.

These features modify stock UI through targeted hooks in `Theme`, `SettingsActivity`, `LaunchActivity`, dialogs, drawers, tab bars, chat input, message cells and other `org.telegram` classes.

Supported/implemented concepts include:

- Classic, Old Classic and Minimal Pill design styles.
- Stock/system/built-in/custom fonts.
- Global vector icon packs and custom zip imports.
- Alternative app icons and seasonal icon behavior.
- Dock, drawer and menu ordering.
- Compact list mode, badges, separators, dividers, input backgrounds and other clutter controls.

### Ghost mode and history

Core classes:

- `AyuGhostManager`: ghost/privacy master behavior.
- `AyuMessageManager`: deleted/edited message preservation.
- `AyuDatabaseHelper`: local SQLite data access.
- `AyuMediaManager`: media cache behavior.
- `AyuDialogs`, `AyuChatExceptionsActivity`: UI and exception configuration.

Storage and Telegram hooks are spread across message receive/delete/edit controllers, `ChatActivity`, dialogs and application initialization.

The privacy engine is controlled by `BalgramConfig` keys including:

- `privacy_engine_enabled`
- `privacy_subsystem_disabled`
- ghost, deleted, edited, media, last-seen/read-date and protected-chat options.

### Message filters and local pins

- `MessageFiltersManager`, `MessageFilterRule`
- `LocalPinsManager`
- `FiltersSettingsActivity`, `LocalPinsSettingsActivity`
- Telegram hooks in `MessagesController`, `ChatActivity`, dialog cells and message rendering.

These features must distinguish local UI behavior from server-side Telegram state.

### AI and speech

- `BalgramAiClient`, `AiServiceProfile`, `AiRolesManager`, `BalgramAiSheetHelper`.
- `BalgramSttManager`, `BalgramTtsManager` and their sheet helpers.
- `AiServicesListActivity`, `AiServiceEditorActivity`, `AiRolesActivity`, `AiSettingsActivity`, `SpeechSettingsActivity`.

AI configuration is custom client data, independent of stock Telegram settings. Speech functionality uses Android/STT/TTS and custom sheets integrated into chat input.

### Smart text and translation

- `SmartTextHelper`, `SmartConverterEngine`, `CurrencyRatesCache`.
- `RichTranslateHelper`, `Translate` integration points.
- `CalcResultsSettingsActivity`, `TranslateActivity` under UI.

The inline `=` smart-input behavior should remain independent of normal Telegram text/IME handling and respect message editing/replies.

### Music and player

- `BalgramMusicTabActivity`, `MusicArtistsActivity`, `MusicRecapActivity`.
- `LocalAudioLibraryManager`, `BalgramPlaylistManager`, `BalgramQueueManager`.
- `BalgramSleepTimer`, `BalgramMusicRecapManager`, `BalgramAudioPlayerHelper`.
- `LyricsRepository` with LRCLIB integration.
- `PlaylistsActivity`, `PlayerSettingsActivity`.

Stock media hooks exist in `MediaController`, dialogs, notifications and chat views. Music state can involve local files, Telegram messages and Android Media3 session behavior.

### Proxy and network

- `TgWsProxyManager`, `TgWsProxyEngine`, `BalgramProxyService`.
- `TgWsProxyRoutes`, `TgWsProxyDiagnostics`, `TgWsProxyLogger`, `TgWsProxyNetworkMonitor`.
- `LocalWsProxyServer`, `WebSocketPacketFramer`, `WebSocketWarmPool`.
- `TgWsProxySettingsActivity`.

Proxy settings are isolated in `BalgramConfig`. Initialization occurs in `ApplicationLoader` and service classes are declared in the manifest.

### Pill Stack

- `PillStackManager`, `PillStackPresets`, `PillWidgetModels`.
- `PillStackBadgeView`, `PillStackIcons`.
- `PillStackSettingsActivity`, `PillWidgetEditorActivity`.

Pill widgets integrate unread counts, mentions and navigation/UI state.

### Wallet

- `BalgramWalletCardConfig`, `BalgramWalletCardRenderer`.
- `WalletCardCustomizerActivity`.

Native wallet engine support exists under `TMessagesProj/jni/wallet/` and `gram-wallet/`, bridged into Telegram Java/UI code.

### Community and operational features

- `BalgramRelayConfig`, `DevAdminAuth`, `DonorAuthManager`, `BetaAccessHelper`.
- `CloudBackupManager`, `DeviceSecureStorage`, `ConnectionDiagnosticsChecker`.
- `BalgramAnalyticsManager`, `BalgramCrashHandler`, `BalgramUpdateChecker`.
- `GidScamBaseManager`, `HallOfFameActivity`, `FeatureVotingActivity`.
- `BalgramCommunityHelper`, `BalgramNoticeBannerHelper`, `BalgramBanManager`.

Some of these feature areas depend on external endpoints or Telegram bots. Never hard-code private credentials, tokens or signing keys into source or documentation.

## 6. Application Initialization

The app process starts at:

- `TMessagesProj/src/main/AndroidManifest.xml`
- `org.telegram.messenger.ApplicationLoader`
- `TMessagesProj/src/main/java/org/telegram/ui/LaunchActivity.java`
- `TMessagesProj/src/main/java/org/telegram/ui/MainTabsActivity.java`
- `TMessagesProj/src/main/java/org/telegram/ui/DialogsActivity.java`
- `TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java`
- `TMessagesProj/src/main/java/org/telegram/ui/SettingsActivity.java`

`ApplicationLoader` initializes central balGram state including:

- `BalgramConfig`
- `PureFontManager`
- `SeasonalThemeManager`
- `BalgramIconPackManager`
- `GidScamBaseManager`
- `BalgramBadgeManager`
- `TgWsProxyManager`
- `BalgramCrashHandler`
- `BalgramAnalyticsManager`

Initialization must be fast and failure-tolerant. Heavy work belongs on `Utilities.globalQueue` or dedicated workers/services where possible.

## 7. Data and Persistence

Main storage categories:

1. `SharedPreferences`
   - Central balGram settings: `balgram_pure_config`.
   - Stock Telegram SharedPreferences remain under upstream names.
   - Small standalone feature managers may use feature-specific preference names.

2. SQLite/database
   - Telegram's existing database remains authoritative for messages/accounts/chats.
   - `AyuDatabaseHelper` stores custom deleted/edited message history and metadata.
   - Proxy, analytics and cache features may maintain separate local records.

3. Files/assets
   - `TMessagesProj/src/main/assets/`
   - Imported icon packs, fonts and media may use app-private storage.
   - Telegram caches and media remain in stock storage locations.

4. Build configuration
   - `gradle.properties`
   - `local.properties`, if present locally
   - `BalgramBuildInfo`
   - Gradle `BuildConfig` fields

Do not assume `local.properties` exists in a fresh checkout. It is absent in the current repository state.

## 8. Native and Native/Java Boundaries

Native source is under `TMessagesProj/jni/`.

Important areas:

- `CMakeLists.txt`: main native build entry.
- `tmessages.49` and `twidget` targets.
- `tgnet/`: MTProto/Telegram network engine.
- `voip/`: calls, broadcast, WebRTC and native audio.
- `third_party/`: FFmpeg, dav1d, libvpx, OpenH264, Opus, libyuv, BoringSSL, sqlite and WebRTC dependencies.
- `gram-wallet/`, `wallet/`: wallet Rust/C++ bridge.
- `twidget/`: Twidget Rust, client and widget sandbox.
- `rust-bundle/`: Rust native bundle.
- `prisma/`: syntax highlighting bridge.
- `tlottie/`, `tinyasr/`, `tinylid/`: native rendering/speech support.
- `prebuild/`: scripts and prebuilt native libraries.

The native build depends heavily on submodules. In a fresh checkout:

```bash
git submodule update --init --recursive
```

Submodules are not normal copy-pasted source; edit them only when explicitly intended and record the exact submodule revision/commit in the parent repository.

## 9. UI Architecture

Use the existing Telegram patterns:

- Java `org.telegram.ui.ActionBar.BaseFragment` for major fragments.
- `ActionBar`, `TextCell`, `TextCheckCell`, `TextSettingsCell`, `HeaderCell`, `ShadowSectionCell`.
- `RecyclerListView`, `LayoutHelper`, `AndroidUtilities`.
- `BalgramSettingsUi` for balGram-specific settings cards and rows.

Custom settings fragments should follow:

1. Define configuration keys in `BalgramConfig` if the setting is persistent.
2. Implement UI in `com.balgram/pure/ui/`.
3. Put reusable logic in the matching feature package.
4. Add Telegram integration hooks only where stock behavior must change.
5. Use `BalgramLocale.tr(...)` for Russian/English labels.
6. Rebuild UI on relevant config/listener changes.
7. Preserve account-ID isolation where feature state is account-specific.

Avoid placing large domain logic inside a fragment.

## 10. Telegram Integration Pattern

Custom code should generally be added in `com.balgram/pure.*`, with small calls/hooks in `org.telegram.*`.

Common integration surfaces:

- `ApplicationLoader.java`: app startup and managers.
- `SettingsActivity.java`: entry to balGram settings.
- `LaunchActivity.java`: launch, routing and deep links.
- `DialogsActivity.java` / `MainTabsActivity.java`: list, dock, menu and badge UI.
- `ChatActivity.java`: chat input, menus, ghost/privacy/history behavior.
- `ChatMessageCell.java` / `MessageObject.java`: deleted/edited rendering and filtering.
- `MediaController.java`: player and audio behavior.
- `LocaleController.java`: formatting and localization.
- `MessagesController.java`: delete, filters and archive behavior.
- `Theme.java`: colors and theme behavior.
- `ConnectionsManager.java`: proxy/network behavior.

When upstream changes a hook, the custom call may become obsolete or conflict. Keep hook changes localized and document the stock file and method touched.

## 11. Build Variants

### Regular app

`TMessagesProj_App`

```bash
./gradlew :TMessagesProj_App:assembleAfatDebug
./gradlew :TMessagesProj_App:assembleAfatRelease
```

Flavors/keys:

- `afat`: arm64-v8a for this repo; the README calls this universal/afat build.
- `bundleAfat`: multi-ABI bundle flavor.
- `debug`, `release`.

The regular app depends on the local `TMessagesProj` library and `TMessagesProj/libs/libgsaverification-client.aar`.

### Standalone app

`TMessagesProj_AppStandalone`

Used for web/standalone builds and has a separate `.web` application ID suffix.

### Tests

`TMessagesProj_AppTests` contains scheme test setup and instrumentation dependencies.

Unit tests are in `TMessagesProj/src/test/java/org/telegram/...`.

Typical test categories:

- Broadcast controller/testbench.
- Gallery change scheduler/diff/updater.

Before large work, run the smallest relevant Gradle test/task. Native changes may require NDK/CMake and are often expensive.

## 12. Build Configuration

Required for a normal build:

- JDK `17-25`; CI uses JDK `17`.
- Android SDK `36`.
- Android build tools `36.0.0`.
- NDK `27.2.12479018`.
- CMake `3.22.1`.
- Telegram `APP_ID` and `APP_HASH`.
- Signing credentials for release builds.

`gradle.properties` defines public build defaults. A developer may provide sensitive values in `local.properties`:

- `BALGRAM_STORE_FILE`
- `BALGRAM_STORE_PASSWORD`
- `BALGRAM_KEY_ALIAS`
- `BALGRAM_KEY_PASSWORD`

CI builds use GitHub secrets for signing:

- `BALGRAM_KEYSTORE_BASE64`
- `BALGRAM_STORE_PASSWORD`
- `BALGRAM_KEY_ALIAS`
- `BALGRAM_KEY_PASSWORD`

Never print or add credentials to commits.

## 13. Docker and CI

`Dockerfile` builds a Gradle/Android SDK image and previously targets:

- `TMessagesProj_App:bundleBundleAfatRelease`
- `TMessagesProj_AppStandalone:assembleAfatStandalone`
- `TMessagesProj_AppHuawei:assembleAfatRelease`

The current `settings.gradle` excludes Huawei/HockeyApp modules, so Dockerfile content should be checked against the active settings before assuming all three targets are usable.

GitHub Actions `.github/workflows/build.yml`:

- Triggers on `v*` tags or manual dispatch.
- Builds arm64 only.
- Uses JDK 17.
- Uses Android SDK/platform 36, build tools 36.0.0, NDK 27.2.12479018 and CMake 3.22.1.
- Uploads `balGram-Pure-arm64.apk` as an artifact.

## 14. Resources and Assets

Important resource areas:

- `TMessagesProj/src/main/res/`: layouts, drawables, icons, mipmaps, strings and XML.
- `TMessagesProj/src/main/assets/`: fonts, themes, models, shaders, wallet/media data and sandbox bundles.
- `TMessagesProj/src/main/res/xml/`: shortcuts, widgets, provider and network configuration.
- `TMessagesProj/src/main/assets/WidgetSandbox/`: widget JS bundles and manifests.
- `TMessagesProj/src/main/assets/models/`: 3D/visual model binaries.
- `TMessagesProj/emoji/`: Python emoji building, optimization and verification tooling.

Resource modifications must account for density, theme, RTL (the app manifest disables RTL), Android API differences and resource shrinking.

## 15. Current Repository Facts

At the time this context was created:

- Working tree was clean.
- Branch: `balgram-pure`.
- Remote: `oworg0/balGram-Pure`.
- `local.properties` was absent.
- Submodules were listed but not checked out as initialized working trees in the current environment.
- Main custom code is concentrated under `com.balgram/pure/`.

This state can change. For every implementation task, verify:

```bash
git --no-pager status --short
git --no-pager branch --show-current
git --no-pager submodule status
test -f local.properties && echo local.properties-present
```

## 16. Agent Working Rules

### Before changing code

1. Identify whether the feature belongs to custom code or upstream Telegram code.
2. Trace the entry point: UI -> manager/helper -> persistence/network/native layer.
3. Find every stock hook in `org.telegram.*` that depends on the feature.
4. Search for existing helpers before creating similar logic.
5. Preserve account separation and current Telegram thread/model behavior.
6. Prefer Kotlin for new custom modules if they fit existing patterns, but integrate Java interoperability correctly.
7. Keep custom logic behind clear helpers rather than embedding it deeply in UI.
8. Always respond to the user in Russian.

### For prompts and ideas

The agent should optimize for:

- User-visible Android behavior.
- Existing visual language and the "minimal/zero-clutter" identity.
- Small, reversible changes.
- Upstream maintenance and fork-safe isolation.
- Privacy and local-first behavior.
- Performance on low/mid-end devices.
- Backward compatibility with existing SharedPreferences/data.
- Clear migration if a preference or data format changes.

For a proposed feature, provide:

1. Goal and affected user flow.
2. Stock Telegram behavior to preserve.
3. Proposed custom module/classes.
4. Exact stock integration points.
5. Persistence and migration.
6. Android/API edge cases.
7. Security/privacy implications.
8. Tests and validation.
9. Build impact.

Do not propose a standalone app rewrite or migration away from Telegram core unless the user explicitly requests that architecture.

### For upstream synchronization

- Prefer merging only stock files that require rebasing with existing `com.balgram.pure` hooks.
- Do not bulk-reformat Java/Kotlin files.
- Search for all `com.balgram.pure` references after an upstream merge.
- Recompile the library and regular arm64 app.
- Recheck manifest aliases/services/permissions.
- Recheck `SettingsActivity`, `ApplicationLoader`, `ChatActivity`, `DialogsActivity`, `Theme`, `MediaController`, `MessagesController` and `MessageObject`.
- Recheck generated API/TLObject/native submodule compatibility.

### For native changes

- Confirm whether the change is possible in Java/Kotlin first.
- Check CMake target ownership and ABI support.
- Rebuild relevant prebuild dependencies/submodules only when necessary.
- Never silently change submodule commits.
- Consider C++ ABI, JNI names, thread safety and 32/64-bit support.

### Security and privacy

- Keep proxy, AI, speech and relay endpoints configurable and transparent.
- Avoid logging secrets, credentials or full chat content.
- Protect local backups and secure storage.
- Respect Telegram privacy semantics.
- Treat ghost/history preservation as potentially sensitive local data.
- Use Android permissions only when the feature cannot work without them.
- Preserve signed/verified update behavior.

## 17. Useful Search Hubs

Use these searches to locate implementation:

- Custom namespace: `com.balgram.pure`
- Config keys: `BalgramConfig.KEY_*`
- Main settings hub: `BalgramPureSettingsActivity`
- Startup: `ApplicationLoader`
- Chat behavior: `ChatActivity`, `ChatMessageCell`, `SendMessagesHelper`
- Dialog behavior: `DialogsActivity`, `DialogCell`, `MessagesController`
- Profile behavior: `ProfileActivity`, `BalgramTweaksHelper`
- Appearance: `Theme`, `PureThemeManager`, `PureUiStyleHelper`
- Proxy: `TgWsProxyManager`, `TgWsProxyEngine`
- AI: `BalgramAiClient`, `BalgramAiSheetHelper`
- Music: `BalgramQueueManager`, `MediaController`
- Privacy/history: `AyuGhostManager`, `AyuMessageManager`
- Native bridge: `TMessagesProj/jni/CMakeLists.txt`, `twidget`, `gram-wallet`

## 18. Standard Implementation Prompts

When preparing a coding prompt for another agent, include:

1. Exact feature description and expected behavior.
2. Target files or feature package.
3. Existing stock behavior and expected preservation.
4. Config keys and storage model.
5. UI placement and navigation.
6. Account/thread/chat edge cases.
7. Android API minimum and permissions.
8. Existing helper/classes to reuse.
9. Explicit non-goals.
10. Validation command and acceptance criteria.

Example acceptance format:

```text
Add [feature] to [location].
Reuse [existing helper].
Persist [state] under [key/database].
Integrate at [stock file/method].
Keep [existing behavior] unchanged.
Build [Gradle task].
Run [focused tests].
Do not change [unrelated area].
```
