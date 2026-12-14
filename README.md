# Lune for Android TV

A native Android TV client for your [Lune](https://github.com/LuneServer/lune) media server, built in Kotlin with Jetpack Compose for TV and Media3 ExoPlayer.

## Features

- **10-foot living-room design:** Follows `lune-brand` Obsidian / Lunar Silver design tokens with System, Dark, and Light appearance. Playback always stays cinema-dark.
- **Direct Play with Media3 + FFmpeg audio:** Hardware H.264 / HEVC / VP9 / AV1, HDR10 / HDR10+ / Dolby Vision capability probing, MKV / WebM / TS / MP4 Direct Play, and Jellyfin's Media3 FFmpeg audio decoder for DTS / TrueHD / AC-3 / E-AC-3 / FLAC.
- **Synced preferences & subtitles:** Synced subtitle style (size, colour, background, outline), Anime Subbed/Dubbed mode, default audio/subtitle languages, and opt-in poster badges.
- **Skip segments & Up Next:** Skip Intro, Recap, Credits, and Preview with per-segment auto-skip (Off, 5s countdown, Instant) and automatic Up Next credits takeover.
- **Easy sign-in:** RFC 8628 QR code device pairing or username/password with TOTP 2FA, stored securely with `EncryptedSharedPreferences`.
- **Lune Airlock:** remote servers behind `lune-airlock` pair the TV with one short code from your phone, which also signs you in. Pending admin approval is handled with an automatic waiting screen.
- **Full Lune experience:** Focus-driven Home hero, Continue Watching / Next Up, Recently Added, Movies / TV Shows / Anime libraries with infinite scroll & filters, Collections, Search & Genre Discovery, Cast pages, My List, Media Requests (Discover filters, search, request status), and Settings.
- **Watch Together:** Create or join a room from a title's page, invite people by username or saved groups, and watch in sync with a shared lobby, host controls, and rejoin after a restart.
- **Profiles & notifications:** "Who's Watching?" profile switching with PIN / owner password, avatar picker, and an in-app notifications inbox that refreshes live.
- **Ratings:** IMDb, Rotten Tomatoes, Metacritic and TMDB ratings on detail pages and poster badges, following your chosen rating sources.
- **Scrub previews & home screen:** Trickplay thumbnails while scrubbing, and Continue Watching / Next Up in the Android TV home screen's Watch Next row.

## Requirements

- Android Studio (with JDK 17/21) and Android SDK 35
- An Android TV / Google TV device or emulator running **Android 8.0 (API 26)** or later
- A running [Lune Server](https://github.com/LuneServer/lune)

## Building

```bash
./gradlew :core:network:testDebugUnitTest :app:tv:testDebugUnitTest
./gradlew :app:tv:assembleDebug
```

The debug APK is written to `app/tv/build/outputs/apk/debug/tv-debug.apk`.
