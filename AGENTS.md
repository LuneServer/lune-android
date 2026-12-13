# AGENTS.md — `LuneServer/lune-android` (Native Android Clients)

This document describes the architecture, conventions, design invariants, and build workflow for **Lune Android** (`github.com/LuneServer/lune-android`), starting with the native **Android TV** client (`minSdk 26`, `compileSdk 35`, `targetSdk 35`).

> **Branch Workflow (keep it simple):**
> - **One task at a time, in this checkout.** Start with `git status`, fetch, fast-forward `main`, and branch with `git switch -c <type>/<short-topic> main`. Never commit directly to `main`.
> - **Cross-repo features land server-first.** Make the `lune` change on its branch and merge to `main` before building the `lune-android` side against `main`.
> - Do not merge, rebase onto, or push unless the user asks.

> **Mandatory Maintenance Rule:** Whenever you implement new functionality or change existing architecture (Gradle modules, DTOs, playback behavior, UI tokens/components, or build tooling), **update this `AGENTS.md` in the same change**.

---

## 1. Lune Platform Ecosystem

| Repo | Local Path | Role |
|---|---|---|
| **`LuneServer/lune-android`** (this repo) | `../lune-android` | Native Android clients (Android TV first; future Android phone/tablet) built with Kotlin, Jetpack Compose for TV, Media3 ExoPlayer, and shared Gradle modules (`:core:network`, `:core:ui`). |
| **`LuneServer/lune`** | `../lune` | Core Go media server exposing `/api/v1/*`, `/stream/*`, `/healthz`, RFC 8628 device pairing, Bearer + rotating refresh token auth, and signed Direct Play / HLS streaming. |
| **`LuneServer/lune-apple`** | `../lune-apple` | Native Apple TV (tvOS 26+) client — primary reference for TV feature parity and UX semantics. |
| **`LuneServer/lune-brand`** | `../lune-brand` | Source of truth for visual identity (`BRAND.md`), Horizon SVG/PNG marks, and design tokens (`tokens.json`). |

---

## 2. Technology Stack & Tooling

- **Language & Concurrency:** Kotlin 2.1, Coroutines + `StateFlow`, `kotlinx.serialization`
- **UI Framework:** Jetpack Compose for TV (`androidx.tv:tv-material`, `androidx.tv:tv-foundation`), Coil 3 (`coil-compose` + `coil-network-okhttp`), ZXing core for RFC 8628 pairing QR codes
- **Video Playback:** Unified **Media3 ExoPlayer** (`androidx.media3`) with **Jellyfin's `media3-ffmpeg-decoder`** (`EXTENSION_RENDERER_MODE_ON`) for MKV/WebM/TS/MP4 Direct Play, DTS/TrueHD/AC-3/E-AC-3/FLAC audio decoding, HDR10/HDR10+/Dolby Vision device capability probing (`AndroidTvCapabilities`), ASS/WebVTT/SRT subtitle rendering with synced `SubtitleStyle`, `SkipSegmentTracker` auto-skip, `UpNextTiming` credits takeover, and a custom cinema-dark TV HUD (`LunePlayerScreen`).
- **Build System:** Multi-module Gradle 8.11.1 + Version Catalog (`gradle/libs.versions.toml`), AGP 8.7.3, `minSdk 26`, `compileSdk 35`, `targetSdk 35`, application ID `dev.luneserver.lune.tv`.

---

## 3. Repository Layout

```text
lune-android/
├── AGENTS.md                           # Architecture, invariants & maintenance rules (this file)
├── README.md                           # Project overview and build instructions
├── LICENSE                             # AGPL-3.0 (same as lune, lune-web, lune-apple)
├── settings.gradle.kts                 # Multi-module project (:core:network, :core:ui, :app:tv)
├── gradle/libs.versions.toml           # Centralized dependency versions
├── core/
│   ├── network/                        # Shared Kotlin networking, OpenAPI DTOs, RFC 8628 + Bearer/Refresh auth, EncryptedTokenStore, SkipSegmentTracker, UpNextTiming
│   └── ui/                             # Shared Compose design system, LuneTheme/LuneColors/LuneFont, LuneHorizonMark, LunePosterCard, LuneBackdropCard, LuneHeroScrim, LuneArtworkImage
└── app/
    └── tv/                             # Android TV application (MainActivity, AppRouter, SignedInShell, Onboarding, Home, Libraries, Detail, Search, My List, Requests, Settings, Media3 Player)
```

---

## 4. Visual Design, Brand & TV Invariants

Follow `../lune-brand/BRAND.md` and `../lune-apple/AGENTS.md`:
- **Appearance (Match Android TV / Dark / Light):** `LuneAppearance` is stored per device in `SharedPreferences` (`lune_tv_appearance`, default `.SYSTEM`). Dark canvas is Obsidian (`#09090B`), surfaces Graphite (`#141417`) and Charcoal (`#1E1E22`), hairlines `#2C2C31`; Light values match `lune-web`/`lune-apple` (`#F5F5F7` / `#FFFFFF` / `#E8E8ED` / `#D2D2D7`, ink `#1D1D1F`, telemetry `#0071E3`).
- **Playback Is Always Cinema-Dark:** `LunePlayerScreen` wraps its entire UI in `LuneTheme(forceDark = true)` regardless of the device appearance setting.
- **Monochrome Chrome, Artwork-First Color:** Primary CTAs use Pure White (`#FFFFFF`) with Obsidian (`#09090B`) ink. Focused glass pills flip to a bright white platter with Obsidian ink. Lunar Blue (`#64D2FF` dark / `#0071E3` light) is reserved strictly for restrained telemetry (`DUAL` audio, pairing code, hardware/remux telemetry in Media Info). Favorite active state uses `danger` (`#FF6961`).
- **Poster Badges Opt-In Only:** Default to no poster overlay badges, honoring `UserPreferences.poster_badges`.
- **Navigation & Content Refresh:** `AppRouter.navigate` pops back to an existing destination instead of pushing duplicates. Every data screen observes `libraryRefreshEpoch`, which bumps after playback, after mutations, on tab re-selection (>30s), and on `ON_RESUME` (>5s).
- **Origin-Scoped Auth & Signed Streaming:** `LuneClient` strips `Authorization` on cross-origin redirects and coalesces rotating refresh-token calls under a `Mutex`. Media playback streams signed `/stream/*` URLs without Bearer headers.

---

## 5. Build & Verification Commands

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"

# Run core:network unit tests
./gradlew :core:network:testDebugUnitTest

# Build Android TV debug APK
./gradlew :app:tv:assembleDebug
```
