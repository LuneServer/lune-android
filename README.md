# Lune for Android TV

A native Android TV client for your [Lune](https://github.com/LuneServer/lune) media server, built in Kotlin with Jetpack Compose for TV and Media3 ExoPlayer.

## Features

- **10-foot living-room design:** Follows `lune-brand` Obsidian / Lunar Silver design tokens with System, Dark, and Light appearance. Playback always stays cinema-dark.
- **Direct Play with Media3 + FFmpeg audio:** Hardware H.264 / HEVC / VP9 / AV1, HDR10 / HDR10+ / Dolby Vision capability probing, MKV / WebM / TS / MP4 Direct Play, and Jellyfin's Media3 FFmpeg audio decoder for DTS / TrueHD / AC-3 / E-AC-3 / FLAC.
- **Synced preferences & subtitles:** Synced subtitle style (size, colour, background, outline), Anime Subbed/Dubbed mode, default audio/subtitle languages, and opt-in poster badges.
- **Skip segments & Up Next:** Skip Intro, Recap, Credits, and Preview with per-segment auto-skip (Off, 5s countdown, Instant) and automatic Up Next credits takeover.
- **Easy sign-in:** RFC 8628 QR code device pairing or username/password with TOTP 2FA, stored securely with `EncryptedSharedPreferences`.
- **Full Lune experience:** Focus-driven Home hero, Continue Watching / Next Up, Movies / TV Shows / Anime libraries with infinite scroll & filters, Search & Genre Discovery, Cast pages, My List, Media Requests, and Settings.

## Requirements

- Android Studio (with JDK 17/21) and Android SDK 35
- An Android TV / Google TV device or emulator running **Android 8.0 (API 26)** or later
- A running [Lune Server](https://github.com/LuneServer/lune)

## Building

```bash
./gradlew :core:network:testDebugUnitTest
./gradlew :app:tv:assembleDebug
```

The debug APK is written to `app/tv/build/outputs/apk/debug/tv-debug.apk`.
