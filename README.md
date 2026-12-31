<div align="center">
  <img src="TMessagesProj/src/main/res/drawable-nodpi/ic_launcher_balgram_pure.webp" width="128" height="128" alt="balGram Pure logo" />
  <h1>balGram Pure</h1>
  <p>A lightweight, Zero-Clutter third-party Telegram client for Android, built on the <a href="[https://github.com/DrKLO/Telegram](https://github.com/DrKLO/Telegram)">official sources</a>.</p>

  <p>
    <a href="[https://t.me/balGramPure](https://t.me/balGramPure)"><img src="[https://img.shields.io/badge/Channel-Telegram-26A5E4?style=flat&logo=telegram&logoColor=white](https://img.shields.io/badge/Channel-Telegram-26A5E4?style=flat&logo=telegram&logoColor=white)" alt="Channel" /></a>
    <a href="[https://t.me/balGramForum](https://t.me/balGramForum)"><img src="[https://img.shields.io/badge/Forum-Telegram-26A5E4?style=flat&logo=telegram&logoColor=white](https://img.shields.io/badge/Forum-Telegram-26A5E4?style=flat&logo=telegram&logoColor=white)" alt="Forum" /></a>
    <a href="[https://t.me/balGramReleases](https://t.me/balGramReleases)"><img src="[https://img.shields.io/badge/Download-Telegram-26A5E4?style=flat&logo=telegram&logoColor=white](https://img.shields.io/badge/Download-Telegram-26A5E4?style=flat&logo=telegram&logoColor=white)" alt="Releases" /></a>
    <a href="[https://t.me/balGramBot](https://t.me/balGramBot)"><img src="[https://img.shields.io/badge/Support-Bot-26A5E4?style=flat&logo=telegram&logoColor=white](https://img.shields.io/badge/Support-Bot-26A5E4?style=flat&logo=telegram&logoColor=white)" alt="Support" /></a>
    <a href="[https://t.me/balGramAppBot](https://t.me/balGramAppBot)"><img src="[https://img.shields.io/badge/Profile-Bot-26A5E4?style=flat&logo=telegram&logoColor=white](https://img.shields.io/badge/Profile-Bot-26A5E4?style=flat&logo=telegram&logoColor=white)" alt="Client Profile" /></a>
    <a href="LICENSE"><img src="[https://img.shields.io/badge/License-GPL--2.0-D9534F?style=flat](https://img.shields.io/badge/License-GPL--2.0-D9534F?style=flat)" alt="License" /></a>
  </p>
</div>

## What it adds

- **PureTheme & customization:** segmented settings UI, `Classic` / `Old Classic` / `Minimal Pill` styles, Google & local fonts, 7 built-in global vector icon packs (plus custom `.zip` import and seasonal sync), and alternative app icons.
- **Ghost mode & history:** flexible Ghost mode, local history for deleted/edited messages, and automatic preservation of peer-deleted chats.
- **AI Chat & smart tools:** custom AI services and roles, Speech (STT/TTS), inline `=` smart input, `Pill Stack` widgets (including unread & mentions counter), and built-in PDF/HTML viewers.
- **Music & network:** dedicated Music tab with device audio import, Artists, LRCLIB lyrics, and Music Recap, plus a built-in WebSocket proxy.
- **Zero-Clutter performance:** stripped bloat, WebP assets, and smooth rendering tuned for low- and mid-end Android devices.

Releases are published in [@balGramReleases](https://t.me/balGramReleases).

## System Requirements

- **OS:** Android 6.0 (API 23) or higher *(Android 10+ recommended for full theming and predictive back support)*
- **Architecture:** `arm64-v8a` / `armeabi-v7a` (universal `afat` builds)
- **RAM:** 2 GB minimum (4 GB+ recommended)

## Building

### Requirements

- **Android Studio** or command-line tools with **JDK 17–25**
- **Android SDK** and **NDK** (matching `TMessagesProj/build.gradle`)
- Your own `APP_ID` and `APP_HASH` from [my.telegram.org](https://my.telegram.org)

### Steps

1. Clone the repository:
   ```bash
   git clone --recursive https://github.com/oworg0/balgram-pure.git
   cd balgram-pure
   ```
   If you cloned without `--recursive`:
   ```bash
   git submodule update --init --recursive
   ```

2. Configure your Telegram `APP_ID`, `APP_HASH`, and signing config in `local.properties` / `gradle.properties`.

3. Build the APK:
   ```bash
   ./gradlew :TMessagesProj_App:assembleAfatRelease
   ```
   For a debug build, use `:TMessagesProj_App:assembleAfatDebug`.

## Forking

Forks of **balGram Pure** are welcome under the terms of **GNU GPL v2**. When creating your own fork:

- Use your own `applicationId`, `APP_ID` / `APP_HASH`, and signing keystore.
- Replace the app name, logo, and community links so your fork is clearly distinct from official **balGram Pure**.
- Keep your source code open under **GNU GPL v2** and preserve upstream attributions.
- All client-specific code is isolated in `com.balgram.pure.*` with minimal hooks in `org.telegram.*`, making upstream syncs and maintenance straightforward.

## Community

- **Official Channel:** [@balGramPure](https://t.me/balGramPure)
- **Releases:** [@balGramReleases](https://t.me/balGramReleases)
- **Forum:** [@balGramForum](https://t.me/balGramForum)
- **Support:** [@balGramBot](https://t.me/balGramBot)
- **Client Profile:** [@balGramAppBot](https://t.me/balGramAppBot)

## Thanks

- [Telegram for Android](https://github.com/DrKLO/Telegram)

## License

[GNU General Public License v2.0](LICENSE)

