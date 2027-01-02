# Stage 1 Merge 13.5.0 Audit & Hook Skeleton

- **Branch:** `merge-13.5.0` (HEAD base `281c833`, `APP_VERSION_NAME=13.4.6`, `APP_VERSION_CODE=7423` in `gradle.properties`)
- **Mode:** Cloud / no-build static audit
- **Upstream `org.telegram.tlgen` status:** **Not present in repository.** `rg -n "tlgen" .` returned zero matches. All TL definitions currently reside in `org.telegram.tgnet.TLRPC` and `org.telegram.tgnet.tl.*` (`TL_account`, `TL_phone`, `TL_stories`, etc.). No speculative `org.telegram.tlgen` imports or symbol renames were fabricated or applied.

---

## 1. Legacy `TLRPC` Import & Reference Audit (`com.balgram.pure.*`)

### Summary
- **Before Stage 1 cleanup:** 24 files referencing `TLRPC` (320 lines, 110 distinct `TLRPC.*` symbols; `TLRPC.java` comment hit accounted for separately).
- **Safe Stage 1 action applied:** Removed unused `import org.telegram.tgnet.TLRPC` from `TMessagesProj/src/main/java/com/balgram/pure/utils/BalgramTweaksHelper.kt` (line 25).
- **Remaining `TLRPC` references:** **23 files, 319 lines** (explicitly listed below).
- **Additional non-`TLRPC` `org.telegram.tgnet` files:** 5 files (listed separately below).
- **Migration rule:** Every `TLRPC.*` and `org.telegram.tgnet.tl.*` symbol rename to `org.telegram.tlgen` is marked **unconfirmed (pending 13.5.0 upstream merge)** rather than guessed.

### Migration Status Table (`com.balgram.pure.*`)

| File (under `TMessagesProj/src/main/java/com/balgram/pure/`) | TLRPC Lines | Key `TLRPC.*` / `tgnet.tl.*` Symbols | Status | `needs-device-verify` |
| --- | ---: | --- | --- | --- |
| `utils/BalgramTweaksHelper.kt` | 0 (was 1) | *(unused `import org.telegram.tgnet.TLRPC` removed)*; still imports `ConnectionsManager` | Cleaned (unused import removed) | No (build check only) |
| `badges/BalgramBadgeManager.kt` | 16 | `Chat`, `User` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — dialog/header badge resolution |
| `data/ayu/AyuGhostManager.kt` | 64 | 35 `TLRPC.*` symbols (`TL_channels_readHistory`, `TL_channels_readMessageContents`, `TL_messages_*`, `TL_updates_*`, `TL_userStatus*`, `User`, `UserStatus`), `TLRPC.java` comment + `TL_account`, `TL_phone`, `TL_stories` + hardcoded TL constructor IDs (L100–L119) & `WRAPPER_SIMPLE_NAMES` (L121–L129) | Pending `13.5.0` merge — **HIGH RISK** (unconfirmed `tlgen` mapping + TL layer/constructor ID audit required) | Yes — ghost blocking, `saveDraft`, `updateStatus`, `updateDeviceLocked`, story views |
| `data/ayu/AyuMediaManager.kt` | 17 | `Message`, `TL_messageMediaDocument`, `TL_messageMediaPhoto`, `TL_messageMediaWebPage`, `TL_photoPathSize`, `TL_photoStrippedSize` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — deleted media caching & restore |
| `data/ayu/AyuMessageManager.kt` | 25 | `Dialog`, `Message`, `TL_dialog`, `TL_message`, `TL_peerChannel`, `TL_peerNotifySettings`, `TL_peerUser`, `TL_userStatusOffline`, `TL_userStatusOnline`, `User`, `UserStatus` (`TLRPC.Message.TLdeserialize` at L796) | Pending `13.5.0` merge — **HIGH RISK** (`TLdeserialize` signature & `raw_tl` BLOB compatibility) | Yes — preserved deleted chats & message deserialization |
| `data/filters/MessageFiltersManager.kt` | 8 | `Chat`, `TL_messageEntityTextUrl`, `TL_messageEntityUrl`, `TL_messageMediaWebPage`, `TL_messageService` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — link/service message filter rules |
| `data/gid/GidScamBaseManager.kt` | 4 | `User` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — scam badge check |
| `data/pins/LocalPinsManager.kt` | 2 | `Dialog` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — local pin comparator in `MessagesController` |
| `deeplink/SettingsDeeplinkPreviewHelper.kt` | 4 | `TL_webPage`, `WebPage` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — synthetic settings link preview in `ChatMessageCell` |
| `media/PureDocumentOpener.kt` | 2 | `Document` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — PDF/HTML document opener |
| `player/BalgramPlaylistManager.kt` | 5 | `TL_channels_getMessages`, `TL_messages_getMessages`, `messages_Messages` + `org.telegram.tgnet.TLObject` + `ConnectionsManager` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — remote audio fetch for playlists |
| `player/LocalAudioLibraryManager.kt` | 7 | `TL_document`, `TL_documentAttributeAudio`, `TL_documentAttributeFilename`, `TL_message`, `TL_messageMediaDocument`, `TL_peerUser` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — synthetic local audio message playback |
| `profile/BalgramRegDateEstimator.kt` | 3 | `User` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — reg date tooltip |
| `relay/BetaAccessHelper.kt` | 4 | `TL_chatInviteAlready`, `TL_messages_checkChatInvite`, `TL_messages_importChatInvite` + `ConnectionsManager` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — beta invite check/join |
| `relay/DonorAuthManager.kt` | 3 | `User` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — bot resolution & `.min` check |
| `ui/DevAdminActivity.kt` | 8 | `Chat`, `TL_inputUser`, `TL_users_getUsers`, `User` + `org.telegram.tgnet.Vector` + `ConnectionsManager` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — `Vector<*>` response handling & admin lookup |
| `ui/chat/ChatSearchFilterBar.kt` | 11 | `MessagesFilter`, `TL_inputMessagesFilterDocument`, `TL_inputMessagesFilterMusic`, `TL_inputMessagesFilterPhotos`, `TL_inputMessagesFilterRoundVoice`, `TL_inputMessagesFilterUrl`, `TL_inputMessagesFilterVideo` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — in-chat search filter chips |
| `ui/community/BalgramCommunityHelper.kt` | 8 | `Chat`, `TL_channels_getFullChannel`, `TL_contacts_resolveUsername`, `TL_contacts_resolvedPeer`, `TL_messages_chatFull` + `ConnectionsManager` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — linked community lookup |
| `ui/theme/PureGraphicsHelper.kt` | 4 | `Dialog` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — pinned boundary separator rendering |
| `ui/theme/PureNicknameBadgeDrawable.kt` | 12 | `Chat`, `User` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — badge drawable binding |
| `utils/BalgramChatUtils.kt` | 23 | `Chat`, `EncryptedChat`, `TL_channels_deleteMessages`, `TL_error`, `TL_inputMessagesFilterEmpty`, `TL_messageMediaEmpty`, `TL_messageMediaWebPage`, `TL_messages_deleteMessages`, `TL_messages_getHistory`, `TL_messages_search`, `User`, `messages_Messages` + `TLObject` + `ConnectionsManager` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — delete-all-my-messages & scroll-to-first |
| `utils/ProfileToolsHelper.kt` | 18 | `TL_contacts_resolveUsername`, `TL_contacts_resolvedPeer`, `TL_emojiStatus`, `TL_emojiStatusCollectible`, `TL_peerColor`, `TL_peerColorCollectible`, `User` + `TL_account` (`updateColor`, `updateEmojiStatus`) + `ConnectionsManager` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — import profile appearance |
| `utils/RichTranslateHelper.kt` | 66 | `MessageEntity`, `TL_textWithEntities`, `TL_inputMessageEntityMentionName`, 20 `TL_messageEntity*` subtypes | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — rich entity preservation after translation |
| `utils/StickerEmojiSaver.kt` | 5 | `Document` | Pending `13.5.0` merge — unconfirmed `tlgen` mapping | Yes — sticker/emoji export |

### Non-`TLRPC` `org.telegram.tgnet` References in `com.balgram.pure.*`

| File (under `TMessagesProj/src/main/java/com/balgram/pure/`) | Reference | Status | `needs-device-verify` |
| --- | --- | --- | --- |
| `network/TgWsProxyManager.kt` | `import org.telegram.tgnet.ConnectionsManager` | Keep / verify API after 13.5.0 merge | Yes — WS proxy hook |
| `network/wsproxy/LocalWsProxyServer.kt` | `import org.telegram.tgnet.ConnectionsManager` | Keep / verify API after 13.5.0 merge | Yes — local WS proxy loop |
| `ui/AnimationsPerformanceActivity.kt` | `import org.telegram.tgnet.ConnectionsManager` | Keep / verify API after 13.5.0 merge | No (UI smoke test) |
| `network/WebSocketPacketFramer.java` | Comment only (`regram-ref`) | No migration needed | No |
| `network/WebSocketWarmPool.java` | Comment only (`regram-ref`) | No migration needed | No |

### Upstream `org.telegram.tgnet.tl.*` Symbols Used by `com.balgram.pure.*`

- `AyuGhostManager.kt`:
  - `TL_account`: `updateStatus`, `updateDeviceLocked`, `updateEmojiStatus`, `updateProfile`, `updateUsername`, `updateNotifySettings`, `registerDevice`
  - `TL_stories`: `TL_stories_readStories`, `TL_stories_incrementStoryViews`, `TL_stories_sendStory`, `TL_stories_sendReaction`
  - `TL_phone`: `requestCall`, `acceptCall`, `confirmCall`, `joinGroupCall`
- `ProfileToolsHelper.kt`:
  - `TL_account`: `updateColor`, `updateEmojiStatus`

### Hardcoded TL Constructor IDs Requiring Post-Merge Re-Verification (`AyuGhostManager.kt:99-119`)
`CONSTRUCTOR_UPDATE_STATUS (0x6628562c)`, `CONSTRUCTOR_BOOL_TRUE (0x997275b5)`, `CONSTRUCTOR_BOOL_FALSE (0xbc799737)`, `CONSTRUCTOR_INVOKE_WITH_LAYER (0xda9b0d0d)`, `CONSTRUCTOR_INIT_CONNECTION (0xc1cd5ea9)`, `CONSTRUCTOR_INVOKE_AFTER_MSG (0xcb9f372d)`, `CONSTRUCTOR_INVOKE_AFTER_MSGS (0x3dc4b4f0)`, `CONSTRUCTOR_INVOKE_WITHOUT_UPDATES (0xbf9459b7)`, `CONSTRUCTOR_INVOKE_WITH_MESSAGES_RANGE (0x365275f2)`, `CONSTRUCTOR_INVOKE_WITH_TAKEOUT (0xaca9fd2e)`, `CONSTRUCTOR_VECTOR (0x1cb5c415)`, `CONSTRUCTOR_MESSAGE_RANGE (0x0ae30253)`, `CONSTRUCTOR_JSON_NULL (0x3f6d7b68)`, `CONSTRUCTOR_JSON_BOOL (0xc7345e6a)`, `CONSTRUCTOR_JSON_NUMBER (0x2be0dfa4)`, `CONSTRUCTOR_JSON_STRING (0xb71e767a)`, `CONSTRUCTOR_JSON_ARRAY (0xf7444763)`, `CONSTRUCTOR_JSON_OBJECT (0x99c1d49d)`, `CONSTRUCTOR_JSON_OBJECT_VALUE (0xc0de1bd9)`, `CONSTRUCTOR_UPDATE_DEVICE_LOCKED (0x38df3532)`.

After 13.5.0 is merged, verify all 20 IDs against the updated TL scheme headers / generated classes, and verify `WRAPPER_SIMPLE_NAMES` (`AyuGhostManager.kt:121-129`) still match generated wrapper class names.

---

## 2. Hook Mapping & `TODO(13.5.0, needs-device-verify)` Markers

All 129 upstream files referencing `com.balgram.pure` remain untouched except for minimal `// TODO(13.5.0, needs-device-verify): ...` comment markers added in the 4 target files (21 markers total; zero behavioral changes).

### Annotated Target Files

| File | Total `balgram` / Style Hook Lines (pre-annotation) | Annotated `TODO(13.5.0, needs-device-verify)` Lines | Verification Focus |
| --- | ---: | --- | --- |
| `TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java` | 125 | L4557, L4711, L21134, L49556 | `headerItem.lazilyAddSubItem` custom menu items under `SimpleActionBarMenuOverlay`; `actionBar.setupGlass` vs `applyActionBarStyle` & `ChatActivityTopPanelLayout`; `avatarContainer` badges (`GidScamBaseManager` / `BalgramBadgeManager`); `selectedBackgroundDelegateThemeColors()` flat header refresh |
| `TMessagesProj/src/main/java/org/telegram/ui/DialogsActivity.java` | 136 | L967, L3317, L3596, L5466, L7227, L14518, L14572, L14974 | `drawBlurRect` flat header suppression; `pureThemeToggleItem` / `balgramQuickItem` sizing & spacing; custom header title / ghost header; Old Classic `MenuDrawable` / `titlesContainer` translation & search icon; `onResume()` header & drawer restore; `updatePillStackPlacement()` slot/fade math; `checkUi_balgramHeaderItems()` ordering; `applyPureDialogsStyle()` search/tabs/`DialogsActivityTopPanelLayout` |
| `TMessagesProj/src/main/java/org/telegram/ui/ActionBar/ActionBarLayout.java` | 29 | L1429, L1469, L1690, L2006, L2465 | `ClassicDrawerHelper` root unlock/lock after slide & stack pop; `PredictiveBackHelper.resetActionBarLayoutViews` overlay reset; `PredictiveBackHelper.applyActionBarLayoutProgress` horizontal translation; `PureGraphicsHelper.applyScreenTransitionFrame` header clipping/alignment |
| `TMessagesProj/src/main/java/org/telegram/ui/Cells/ChatMessageCell.java` | 44 | L6975, L15793, L20205, L20222 | `TLRPC.TL_webPage` / `SettingsDeeplinkPreviewHelper` `tlgen` mapping; `AyuMessageManager.applyDeletedLabel` / `getDeletedIconExtraWidthPx` & forward count text measurement; `PureThemeManager.isOverrideActive()` outgoing & incoming reply tint contrast |

### Adjacent Header-Bar Files (Audited, Not Modified)

Check these during the actual 13.5.0 merge commit:
- `TMessagesProj/src/main/java/org/telegram/ui/ActionBar/ActionBar.java` (L1311, L1315, L2547 — `PureUiStyleHelper.isOldClassic()` glass gating)
- `TMessagesProj/src/main/java/org/telegram/ui/ActionBar/SimpleActionBar.java` (L172, L247, L986 — `shouldDisableSimpleActionBarGlass`, `updateFlatHeaderDrawableIfNeeded`)
- `TMessagesProj/src/main/java/org/telegram/ui/ActionBar/SimpleActionBarMenuOverlay.java` (L730, L731 — `isOldClassic()`, `getClassicPopupRadiusDp()`)
- `TMessagesProj/src/main/java/org/telegram/ui/Components/ChatActivityTopPanelLayout.java` (L69, L116 — `isOldClassic()`)
- `TMessagesProj/src/main/java/org/telegram/ui/Components/DialogsActivityTopPanelLayout.java` (L61, L112 — `isOldClassic()`)

---

## 3. `AndroidManifest.xml`, Submodule & Database Migration Audit

### Manifests Located (8 files)
1. `TMessagesProj/src/main/AndroidManifest.xml` (primary)
2. `TMessagesProj_App/src/main/AndroidManifest.xml` (`ApplicationLoaderImpl`, Google Voice client activity/service)
3. `TMessagesProj_AppStandalone/src/main/AndroidManifest.xml` (`ApplicationLoaderImpl`, Google Voice + `SMSJobsNotification`)
4. `TMessagesProj/config/debug/AndroidManifest.xml` (location/alarm/full-screen intent perms, `AppNameBeta`)
5. `TMessagesProj/config/release/AndroidManifest.xml` (same perms, `AppName`)
6. `TMessagesProj_AppTests/src/main/AndroidManifest.xml` (`ApplicationLoaderImpl`)
7. `TMessagesProj_AppHuawei/src/main/AndroidManifest.xml` *(present on disk; excluded in `settings.gradle`)*
8. `TMessagesProj_AppHockeyApp/src/main/AndroidManifest.xml` *(present on disk; excluded in `settings.gradle`)*

### Key `TMessagesProj/src/main/AndroidManifest.xml` Findings
- **`allowBackup` / backup rules (L101–L103):** `android:allowBackup="true"`, `android:restoreAnyVersion="true"`, `android:backupAgent=".BackupAgent"`. **Risk:** No `android:fullBackupContent` or `android:dataExtractionRules` attribute is declared. `BackupAgent.java` only registers `SharedPreferencesBackupHelper` for `"saved_tokens"` and `"saved_tokens_login"`, but on Android 6.0+ Auto Backup may include `balgram_ayu.db`, `balgram_pure_config`, `balgram_pure_local_pins`, and `balgram_pure_bans` unless explicitly excluded. Re-verify backup policy during 13.5.0 merge (especially `DeviceSecureStorage.kt` key separation, alias `balgram_pure_device_secure_v1`).
- **`usesCleartextTraffic` & network security (L114–L115):** `android:usesCleartextTraffic="true"` and `android:networkSecurityConfig="@xml/network_security_config"`. `TMessagesProj/src/main/res/xml/network_security_config.xml` sets `<base-config cleartextTrafficPermitted="true">` trusting system CAs globally (comment L125 notes in-app browser opening `http://` links). Verify upstream 13.5.0 does not tighten this or conflict with `LocalWsProxyServer`.
- **`activity-alias` inventory (22 total):**
  - 1 default launcher alias (`enabled="true"`): `org.telegram.messenger.DefaultIcon` -> `org.telegram.ui.LaunchActivity` (`@mipmap/ic_launcher_balgram_pure`)
  - 15 balGram alternate icon aliases (`enabled="false"`): `BalgramWinterIcon`, `BalgramSummerIcon`, `BalgramSpringIcon`, `BalgramAutumnIcon`, `BalgramRdr2Icon`, `BalgramGtaviIcon`, `BalgramNasaIcon`, `BalgramSunsetIcon`, `BalgramAmongusIcon`, `BalgramCyberpunkIcon`, `BalgramGithubIcon`, `BalgramAmethystIcon`, `BalgramGoldIcon`, `BalgramDiamondIcon`, `BalgramEmeraldHoloIcon` — all 16 match `BalgramIconManager.kt` L53–L144.
  - 5 stock icon aliases (`enabled="false"`): `VintageIcon`, `AquaIcon`, `PremiumIcon`, `TurboIcon`, `NoxIcon` — match `BalgramIconManager.kt` L160–L164 and `LauncherIconController.java` L41–L45.
  - 1 non-launcher alias: `org.telegram.ui.CallsActivity` -> `org.telegram.ui.LaunchActivity` (`android.permission.CALL_PHONE`, `exported="true"`).
- **Custom intent filters & services to preserve on merge:**
  - `LaunchActivity` custom deep link scheme: `<data android:scheme="balgram" />` (L518–L523). Keep alongside `tg`, `tonsite`, `ton://transfer`, `tc`, and `t.me`/`telegram.me`/`telegram.dog`.
  - Custom services: `com.balgram.pure.network.BalgramProxyService` (`exported="false"`, `foregroundServiceType="dataSync"`, L929–L934) and `com.balgram.pure.analytics.BalgramDailyStatsJobService` (`permission="android.permission.BIND_JOB_SERVICE"`, `exported="false"`, L936–L940).
  - Upstream elements to preserve carefully: `androidx.media3.session.BluetoothValidationActivity` `tools:node="remove"` (L121–L123), `WidgetEngineService` / `WidgetEngineService$Forked` isolated process (`:widgets`, L692–L706), `WidgetConformanceActivity` (`DUMP` permission, L567–L573), `android:zygotePreloadName="org.telegram.utils.twidget.WidgetEnginePreload"` (L112), `android:enableOnBackInvokedCallback="true"` (L116), `android:supportsRtl="false"` with `tools:replace="android:supportsRtl"` (L108, L113).

### Submodules Audit (28 entries in `.gitmodules` / `git submodule status`)
All 28 submodules are currently **uninitialized** (`-` prefix) in this cloud checkout. Record and diff each pinned SHA against upstream 13.5.0 before building:

| Path | Pinned Commit (current 13.4.6 base) | Notes |
| --- | --- | --- |
| `TMessagesProj/jni/mtproto-engine` | `0ba93d87ea300178ad8d2c0f6acdf636163d0000` | Native MTProto engine |
| `TMessagesProj/jni/td` | `022d60202e446ad1287b9fb68e687c8a0760788b` | TDLib dependency |
| `TMessagesProj/jni/tgcalls` | `acbf59f0b6108af3afff0d64c7125ac25a27884a` | Calls engine |
| `TMessagesProj/jni/tlottie` | `59164037c284f877c75b9b791d2cdd098b4352a9` | Rust bundle component |
| `TMessagesProj/jni/tinyasr` | `70dc7786290e6481693242ab9f296b6e446576e1` | Rust bundle component |
| `TMessagesProj/jni/tinylid` | `5fea3f090665ecec763589a5b1c5af43595e3e6d` | Rust bundle component |
| `TMessagesProj/jni/wallet-engine` | `5c65e47cb8d68727c20d89382d0bc51292486b9a` | Rust bundle component |
| `TMessagesProj/jni/twidget/nova-safe` | `a0d05eaabffd719627c9e7304604d60af04acb32` | `.gitmodules` tracks branch `tdesktop-perf` (section name `twidget/nova`) |
| `TMessagesProj/jni/twidget/twidget` | `fc24c4ebaf8cbdf4ffb4efa9b5ef2fbe504c11f4` | `libtwidget.so` target |
| `TMessagesProj/jni/twidget/widget-sandbox` | `e4601ae1873e5421d46eb4020124241531460adf` | Widget sandbox |
| `TMessagesProj/jni/voip/webrtc` | `f52456fd658c01de0551d23a44ebfffe0f35c128` | `.gitmodules` tracks branch `telegram-m159` |
| `TMessagesProj/jni/third_party/absl` | `d9b93ccc244c39cb02fc9a3413dbeeed0ac95e70` | Third-party C++ |
| `TMessagesProj/jni/third_party/boost-regex` | `4cbcd3078e6ae10d05124379623a1bf03fcb9350` | Third-party C++ |
| `TMessagesProj/jni/third_party/boringssl` | `3dc4b63808921e914a3fb1fa61869abc3938781b` | TLS/crypto |
| `TMessagesProj/jni/third_party/dav1d` | `6c7bee685677fd997a431302be4fea8ea4017606` | AV1 decoder |
| `TMessagesProj/jni/third_party/ffmpeg` | `74e4393595cf2b5857f0da925c4e0dd74ea306e5` | Media codecs |
| `TMessagesProj/jni/third_party/libprisma` | `94640c63c20eacdf70e37e23198d9ab53c802ebd` | Syntax highlighting |
| `TMessagesProj/jni/third_party/libsrtp` | `cd5d177bf1fde755ddb4c7f0d9ff7693f8b49e5e` | WebRTC SRTP |
| `TMessagesProj/jni/third_party/libvpx` | `6df3ec34557879fff673706f4a1d9fbd0f3a6f0e` | VPX codec |
| `TMessagesProj/jni/third_party/libyuv` | `1e2e3a35993609da1d89ac170b907719d555f4b3` | YUV conversion |
| `TMessagesProj/jni/third_party/openh264` | `1bca62311e447fd9c39fc93de2c4b96cd5ce971c` | H.264 codec |
| `TMessagesProj/jni/third_party/sframe` | `6a37f061f4eda0c6594c91ecf99b5ff498c8c124` | WebRTC SFrame |
| `TMessagesProj/jni/third_party/sqlite` | `57520227c95396ce39ba6ecaac8d475b78dd3964` | SQLite C library |
| `TMessagesProj/jni/third_party/xiph/ogg` | `be05b13e98b048f0b5a0f5fa8ce514d56db5f822` | Audio container |
| `TMessagesProj/jni/third_party/xiph/opus` | `22244de5a79bd1d6d623c32e72bf1954b56235be` | Audio codec |
| `TMessagesProj/jni/third_party/xiph/opusfile` | `a55c164e9891a9326188b7d4d216ec9a88373739` | Audio reader |
| `TMessagesProj_Modules/jlatexmath` | `7f5bf74af829081093b01155dbdd85acd2ee7c90` | Included Gradle module (`.gitmodules` section name `TMessagesProj/lib/jlatexmath`) |
| `TMessagesProj_Modules/media` | `393837e1b6f2591d0fa943c176fefeb5952955ad` | Included build; `media3Version = '1.11.1'` in `TMessagesProj/build.gradle` |

- **Build configuration discrepancy noted:** `settings.gradle` comments out `:TMessagesProj_AppHuawei` and `:TMessagesProj_AppHockeyApp` (L13–L14), while `Dockerfile` (L40, L47–L48, L52) still invokes `:TMessagesProj_AppHuawei:assembleAfatRelease`. Reconcile after 13.5.0 merge.
- **Native targets:** `TMessagesProj/build.gradle:153` builds `tmessages.49` and `twidget`. Do not silently bump submodule commits during conflict resolution.

### Database & Persistence Audit
- **Stock Telegram DB (`TMessagesProj/src/main/java/org/telegram/messenger/MessagesStorage.java`):**
  - File: `cache4.db` (+ `-wal`, `-shm`, L321–L323).
  - Current schema version in repo: `LAST_DB_VERSION = 186` (L127). *(No 13.5.0 schema version is present yet; do not assume a version number before pulling upstream.)*
  - Migration entry: `PRAGMA user_version` checked at L344 -> `updateDbToLastVersion(version)` at L384 -> updated at L807.
  - Existing balGram hooks in `MessagesStorage.java` (5 lines): L15565, L15638, L15738, L16317, L16361 (all `AyuMessageManager` deleted/cleared message capture).
- **Custom SQLite DB (`TMessagesProj/src/main/java/com/balgram/pure/data/ayu/AyuDatabaseHelper.kt`):**
  - File: `balgram_ayu.db` (`DB_NAME`, L674); version: `DB_VERSION = 2` (L675); WAL enabled in `onConfigure` (L149).
  - Tables: `deleted_messages`, `edited_messages`, `user_activity`, `read_dates`, `preserved_deleted_dialogs`.
  - **Migration gap:** `onUpgrade(db, oldVersion, newVersion)` (L142–L144) only calls `onCreate(db)` (`CREATE TABLE IF NOT EXISTS ...`). Adding new columns in future versions requires explicit `ALTER TABLE` migrations keyed on `oldVersion`.
  - **Cross-DB coupling:** `AyuMessageManager.kt:255` executes raw SQL `SELECT COUNT(*) FROM messages_v2 WHERE uid = $did` against Telegram's `SQLiteDatabase`. Verify `messages_v2.uid` column/table name unchanged in 13.5.0!
  - **TL blob compatibility:** `deleted_messages.raw_tl` stores serialized `TLRPC.Message` bytes deserialized via `TLRPC.Message.TLdeserialize(buf, constructor, false)` (`AyuMessageManager.kt:796`). Confirm legacy constructor IDs still deserialize cleanly after 13.5.0 `tlgen` migration.
- **SharedPreferences inventory:**
  - Custom: `balgram_pure_config` (`BalgramConfig.kt`), `balgram_pure_local_pins` (`LocalPinsManager.kt`), `balgram_pure_bans` (`BalgramBanManager.kt`), `balgram_currency_rates` (`CurrencyRatesCache.kt`).
  - Stock read/write from `com.balgram.pure`: `themeconfig` (`PureThemeManager.kt:288,1678`), `mainconfig` (`TgWsProxyManager.kt:338`).
  - Keystore: `balgram_pure_device_secure_v1` (`DeviceSecureStorage.kt:27`).

---

## 4. Isolated Post-Merge Fix Plans (Commit Checklists)

> These fixes are **not** applied to `org.telegram.*` yet in Stage 1 because upstream 13.5.0 has not been merged onto this branch. Land each as its own isolated commit immediately after resolving the 13.5.0 merge.

### Fix A — Light Theme Reset on Launch
**Target commit:** `fix(theme): preserve light theme choice on launch`
**Verified root-cause locations in current 13.4.6 base:**
1. `TMessagesProj/src/main/java/org/telegram/ui/ActionBar/Theme.java:4059` — `selectedAutoNightType` defaults to `AUTO_NIGHT_TYPE_SYSTEM` on API 29+ when unset.
2. `TMessagesProj/src/main/java/org/telegram/ui/ActionBar/Theme.java:4120-4125` — static initializer switches `applyingTheme = currentNightTheme` when `needSwitchToTheme() == 2` and posts `Theme::checkAutoNightThemeConditions`.
3. `TMessagesProj/src/main/java/org/telegram/ui/ActionBar/Theme.java:6482-6485` — `applyDayNightThemeMaybe` returns early for non-`EMERALD` modes, **leaving `PureThemeMode.EMERALD` exposed** to automatic system-dark flips on launch (`Theme.java:4125`), `onResume` (`LaunchActivity.java:7312`), and `onConfigurationChanged` (`LaunchActivity.java:7495`).
4. `TMessagesProj/src/main/java/com/balgram/pure/ui/theme/PureThemeManager.kt:1672-1693` (`toggleDayNight`) — switches `Emerald` <-> `Emerald Dark` via `Theme.applyTheme(target, toDark)` without disabling/syncing `Theme.selectedAutoNightType` or calling `Theme.saveAutoNightThemeConfig()`, and note `syncNativeThemeForMode` (`L286-L321`) only updates `themeconfig` `lastDayTheme`/`lastDarkTheme`.
5. `TMessagesProj/src/main/java/org/telegram/messenger/ApplicationLoader.java:209,364` — `BalgramConfig.init()` runs in `onCreate()` (L364), whereas `PureThemeManager.init()` is intentionally deferred to `postInitApplication()` after `NativeLoader.initNativeLibs()` (commit `10f2a97`). Check after 13.5.0 merge that `Theme` static init does not evaluate `PureThemeManager.isDarkThemeOverride()` before `PureThemeManager.init()` completes.
6. `TMessagesProj/src/main/java/org/telegram/messenger/SharedConfig.java` — confirmed no `PureTheme` or active theme-polarity preference lives here (only `dayNightThemeSwitchHintCount`, `dayNightWallpaperSwitchHint`, and `PureGraphicsHelper` perf/anim hooks at L1627, L1744, L1777). Verify 13.5.0 upstream did not introduce a new dark-mode default in `SharedConfig`.

**Checklist & guarded stub pattern:**
- [ ] Re-check `Theme.java` static init (`L4059`, `L4120-L4125`, `L6259-L6273`, `L6478-L6508`) after merging 13.5.0.
- [ ] In `PureThemeManager.toggleDayNight()` (and `syncNativeThemeForMode()` when explicitly toggling light/dark), disable system auto-night (`Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_NONE; Theme.saveAutoNightThemeConfig()`) *or* persist explicit user polarity in `BalgramConfig` so `EMERALD` light mode survives cold launch when Android system dark mode is ON.
- [ ] Guard `LaunchActivity.java` `onResume` (`L7312`) / `onConfigurationChanged` (`L7495`) so `Theme.checkAutoNightThemeConditions()` respects explicit `PureThemeManager` light override (`if (PureThemeManager.isDarkThemeOverride() == null)` or explicit manual toggle flag).
- [ ] Confirm `PureThemeManager.init()` stays after `NativeLoader.initNativeLibs()` (preserve `10f2a97` crash fix).
- [ ] **Device verify:** Set Android system Dark Mode ON -> pick Light (`WHITE` and `EMERALD`) -> force-stop & cold-launch 3x -> verify light theme persists; toggle Day/Night button -> cold-launch -> verify toggled state persists; rotate & background/resume.

### Fix B — Pin Limit > 2 in "All Chats"
**Target commit:** `fix(dialogs): resolve All Chats pin limit mismatch and local-pin count`
**Verified findings in current 13.4.6 base:**
1. **No hardcoded `2` limit exists in 13.4.6 code:** `AppGlobalConfig.java:259-260` defines `maxPinnedDialogsCountDefault = 5` and `maxPinnedDialogsCountPremium = 5` (server-driven via `pinned_dialogs_count_max_default` / `_premium`); `L265-266` defines `dialogFiltersPinnedLimitDefault = 5`, `dialogFiltersPinnedLimitPremium = 10`.
2. **Config-key mismatch in `DialogsActivity.java`:**
   - Preview context menu (`L9078-L9083`) checks `config.maxPinnedDialogsCountPremium.get()` / `config.maxPinnedDialogsCountDefault.get()` for "All Chats" (`folderId == 0 && filter == null`).
   - Multi-select action mode (`L9773`) checks `config.dialogFiltersPinnedLimitPremium.get()` / `config.dialogFiltersPinnedLimitDefault.get()` for the exact same "All Chats" branch!
3. **Early `break` bug when local pins are ordered before server pins:**
   - `MessagesController.dialogComparator` (`L1496`) calls `LocalPinsManager.compareDialogs()`. When `BalgramConfig.isLocalPinsBeforeServer()` is enabled (default `false` at `BalgramConfig.kt:1753-1754`), locally pinned dialogs (`dialog.pinned == false`) appear ahead of server-pinned dialogs.
   - `DialogsActivity.java:9042-9056`, `L9650-L9659`, and `L9732-L9746` all iterate `dialogs`, check `isDialogPinned(dialog1)` (which only checks `dialog.pinned` at `L9677`), and hit `else break;` on the first non-server-pinned item — miscounting server pins!
   - `MessagesController.java:15507-15519` (`pinDialog`) has the same `if (!d.pinned) break;` early exit when computing `maxPinnedNum`.
4. **`DialogsAdapter.java`:** Contains **no** pin-count limit check (`L368-L370` only populates `ItemInternal.pinned` from `filter.pinnedDialogs` or `dialog.pinned`; `L1041` calls `PureGraphicsHelper.applyDialogDividerState`).

**Checklist & guarded stub pattern:**
- [ ] After merging 13.5.0, grep `maxPinnedDialogsCount|dialogFiltersPinnedLimit|pinned_dialogs_count_max` across `DialogsActivity`, `DialogsAdapter`, `AppGlobalConfig`, and `MessagesController` to verify whether 13.5.0 introduced a new `<= 2` clamp or changed `DialogsAdapter` pin behavior.
- [ ] Align `DialogsActivity.java:9773` with `maxPinnedDialogsCountDefault`/`Premium` (matching `L9079-L9081`) when `folderId == 0 && filter == null`.
- [ ] Replace premature `break` with `if (LocalPinsManager.isPinnedActive(currentAccount, d.id)) continue;` (guarded by `BalgramConfig.isLocalPinsEnabled()`) in `DialogsActivity` pin-counting loops (`L9042-L9056`, `L9650-L9659`, `L9732-L9746`) and `MessagesController.pinDialog` (`L15507-L15519`).
- [ ] Keep Telegram's server-side pin limit respected for `TL_messages_toggleDialogPin`; route > server-limit pins through `LocalPinsManager` if UX requires pinning beyond the server cap.
- [ ] **Device verify:** In "All Chats" (non-Premium & Premium), test pinning 3, 5, and 6+ chats via both single long-press preview menu and multi-select action bar, with `isLocalPinsBeforeServer` both `false` and `true`; verify pinned divider placement via `PureGraphicsHelper.applyDialogDividerState` and restart persistence.

---

## 5. Static Verification Commands

```bash
# Confirm remaining TLRPC references in com.balgram.pure.* (expected: 23 files, 319 lines)
rg -l "\bTLRPC\b" TMessagesProj/src/main/java/com/balgram/pure/ | sort
rg -n "\bTLRPC\b" TMessagesProj/src/main/java/com/balgram/pure/ | wc -l

# Confirm org.telegram.tlgen does not exist yet on this base
rg -n "tlgen" . || echo "absent"

# Confirm all 13.5.0 device-verify markers (expected: 21 markers across 4 files)
rg -n "TODO\(13\.5\.0, needs-device-verify\)" TMessagesProj/src/main/java/

# Verify diff scope
git diff --stat
```
