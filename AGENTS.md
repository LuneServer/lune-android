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
- **UI Framework:** Jetpack Compose for TV (`androidx.tv:tv-material`, `androidx.tv:tv-foundation`), Coil 3 (`coil-compose` + `coil-network-okhttp`), ZXing core for RFC 8628 pairing QR codes, `androidx.tvprovider` for the home-screen Watch Next row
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
├── .github/workflows/                  # ci.yml (unit tests, lint, debug APK), release.yml (manual SemVer APK release)
├── core/
│   ├── network/                        # Shared Kotlin networking, OpenAPI DTOs, RFC 8628 + Bearer/Refresh auth, EncryptedTokenStore, Airlock (airlock/), SkipSegmentTracker, UpNextTiming
│   └── ui/                             # Shared Compose design system, LuneTheme/LuneColors/LuneFont, LuneHorizonMark, LunePosterCard, LuneBackdropCard, LuneHeroScrim, LuneArtworkImage
└── app/
    └── tv/                             # Android TV application (MainActivity, AppRouter, SignedInShell, Onboarding, Home, Libraries, Detail, Search, My List, Requests, Settings, Media3 Player)
        └── src/main/kotlin/dev/luneserver/lune/tv/
            ├── common/                 # LuneForm (SettingsGroup, SettingRow, FormActionRow, LuneAlert, LunePickerDialog), TvInputField
            ├── collections/            # Collections grid + Collection detail
            ├── notifications/          # NotificationsStore (inbox state) + NotificationsScreen
            ├── profiles/               # "Who's Watching?" switcher (PIN / owner password), avatar picker, create profile, ProfileIcon assets
            ├── requests/               # RequestsBrowseModel (Discover tabs, filters, paging) + RequestsScreen (request / cancel / search sheets)
            ├── together/               # Watch Together: session, coordinator, settings screens (join, people & groups), player overlays
            ├── player/                 # LunePlayerScreen, PlayerHudComponents (Apple-matched HUD, Info/Chapters/Media Info panel, track/subtitle-style/quality pickers), ExoTogetherSync, TrickplayPreview
            └── watchnext/              # WatchNextSync + WatchNextArtworkProvider (Android counterpart of the tvOS Top Shelf)
```

---

## 4. Visual Design, Brand & TV Invariants

Follow `../lune-brand/BRAND.md` and `../lune-apple/AGENTS.md`:
- **Appearance (Match Android TV / Dark / Light):** `LuneAppearance` is stored per device in `SharedPreferences` (`lune_tv_appearance`, default `.SYSTEM`). Dark canvas is Obsidian (`#09090B`), surfaces Graphite (`#141417`) and Charcoal (`#1E1E22`), hairlines `#2C2C31`; Light values match `lune-web`/`lune-apple` (`#F5F5F7` / `#FFFFFF` / `#E8E8ED` / `#D2D2D7`, ink `#1D1D1F`, telemetry `#0071E3`).
- **Playback Is Always Cinema-Dark:** `LunePlayerScreen` wraps its entire UI in `LuneTheme(forceDark = true)` regardless of the device appearance setting.
- **Monochrome Chrome, Artwork-First Color:** Primary CTAs use Pure White (`#FFFFFF`) with Obsidian (`#09090B`) ink. Focused glass pills flip to a bright white platter with Obsidian ink. Lunar Blue (`#64D2FF` dark / `#0071E3` light) is reserved strictly for restrained telemetry (`DUAL` audio, pairing code, hardware/remux telemetry in Media Info). Favorite active state uses `danger` (`#FF6961`).
- **Hero Scrim (matches lune-apple `LuneHeroScrim`):** `LuneHeroScrim(leftScrim = …)` layers a base dim, bottom fade, left fade and top vignette. The Home hero and the Requests sheet use `LuneLeftScrim.STANDARD`; item, series and collection headers use `SOFT` (lune-web's `.lune-scrim-left-soft`: clear by 60%), since their text sits low where the bottom fade covers it.
- **Poster Badges Opt-In Only:** Default to no poster overlay badges, honoring `UserPreferences.poster_badges`.
- **Back Button & Frosted Sidebar (matches tvOS Menu):** pushed page → back one page; tab root → Home; Home → open the floating frosted sidebar (Home focused, background subtly blurred on API 31+ and scaled to `0.985x`); sidebar open on Home → leave the app. Back in a sidebar opened elsewhere closes it and goes Home, so Back never loops. Nav rows use full-pill (`999.dp`) geometry with Outlined→Filled icons, and the footer is Settings above the active profile pill and circular Notifications bell (Right from the profile reaches the bell).
- **Home & Detail Ergonomics:** Home sizes the hero (`296.dp`) and Continue Watching (`220.dp` cards, with bottom breathing room so lower shelves stay completely off-screen at the top) to frame the 540dp viewport cleanly, keeping scroll pinned at the top while focus is in either the hero or the first Continue Watching shelf so sweeping horizontally updates the full hero banner in view. Item Detail places Audio & Subtitles and Media Info as circular icon buttons in the hero action bar that toggle inline collapsible panels below the buttons.
- **Navigation & Content Refresh:** `AppRouter.navigate` pops back to an existing destination instead of pushing duplicates. Every data screen observes `libraryRefreshEpoch`, which bumps after playback, after mutations, on tab re-selection (>30s), and on `ON_RESUME` (>5s).
- **tvOS Parity Is the Baseline:** `lune-apple` (tvOS) is the reference for features and wording. Canvas sizes are roughly half of tvOS points (960×540 dp vs 1920×1080 pt).
- **Ratings:** Use `ratingBadges(...)` / `LuneRatingBadgesRow` / `PosterRatingChip` with `LocalActiveRatingSources` (provided by `SignedInShell`); never draw a raw ★ value. TMDB needs ≥50 votes (≥10 for episodes).
- **Account Changes:** `AuthSession.willEndServerSession` runs before sign-out, server switch (`signOutAndSwitchServer`) and profile switch; `AppContainer` uses it to leave Watch Together, clear the notifications inbox, and clear Watch Next. Add any new per-account state there.
- **Live Refresh:** `SignedInShell` holds one `/api/v1/events` SSE stream while resumed: `together.invites` refreshes invites, `user.notifications` refreshes the inbox, anything else calls `router.refreshIfStale(2000)` when not playing.
- **Watch Together:** Same-server rooms only. `WatchTogetherCoordinator` (app-scoped, in `AppContainer`) owns membership; `LunePlayerScreen` binds an `ExoTogetherSync` (200 ms tick, rate nudges, seek debounce) and shows the lobby (Start votes, host Start Now), the status pill, and the room panel. In a room, play/pause, seeks, skips and next episode go through the room (host-only rooms refuse member control); leaving the player leaves the room.
- **Scrubbing, Chapter Ticks & Player HUD (matches lune-apple `AetherPlayerView`):** Default HUD focus lands on the full-width scrubber (Select toggles play/pause or commits scrub, Up reaches the top-right action bar: Skip pill, Watch Together, circular Audio / Subtitles / Quality picker buttons, Down opens the frameless Info / Chapters / Media Info panel). Format pills (`4K`, `HDR`, `5.1`, `CC`) appear below the title only while the scrubber is focused. Chapter ticks render on the scrubber when `showChapterMarkers` is on. D-pad left/right with the HUD hidden (or on the focused timeline) moves a scrub target with accelerating steps, an origin marker, and a trickplay thumbnail (`TrickplayPreviewStore`, ≤3 decoded sheets); the seek lands on Select or after 900 ms of quiet, Back cancels.
- **TV Focus & Pickers:** Cards and primary buttons use theme-adaptive `colors.tone` focus rings with negative inset so focus stays legible in both Dark and Light modes; text inputs (`TvInputField`, Search, Server Connect) draw a 2dp `colors.tone` focus border. Multi-choice selectors (Library Sort/Genre/Year, Settings Audio/Subtitle Language & Invite Policy, Player Audio/Subtitles/Quality) use `LunePickerDialog` / `PlayerSheetDialog` rather than click-to-cycle; Settings uses a two-pane category rail + uniform `FormActionRow` pane.
- **Watch Next & Deep Links:** Home (and the shell, off Home) syncs Continue Watching / Next Up into the launcher's Watch Next row (`WatchNextSync`, ≤12 per section, artwork pre-fetched with the user's token and served by the read-only `WatchNextArtworkProvider`). Programs open `lune://play?id=` (resume); `lune://item?id=` opens the detail page. `MainActivity` is `singleTask` and forwards both to `AppContainer.pendingDeepLink`.
- **Lune Airlock (`lune-airlock`):** Remote servers may sit behind Airlock, which answers every path with a stealth `404 page not found` until the device is admitted. `AuthSession.connectServer`/`bootstrap` treat a clean HTTP 404 from `/api/v1/system/info` as `AuthState.NeedsAirlockPairing` (`deviceRemoved = true` when a stored token stopped working), never a network error. `AirlockPairingScreen` takes the code (`AirlockCode.normalize` mirrors `airlock.NormalizePairingCode`), `LuneClient.airlockPair` posts `POST /_airlock/pair` (JSON), and `AuthSession.pairWithCode` then redeems the same code at `POST /api/v1/auth/pair/redeem` (one-code sign-in, falling back to QR/password with `NeedsAuth.notice`). `pending: true` → `AuthState.AwaitingAirlockApproval` / `AirlockApprovalScreen`, polling `awaitAirlockApproval` (5→10 s, 30 s offline) only while resumed. Redeem failures are keyed on the `X-Lune-Pair-Error` header, never on `detail` text (`pair_ticket_invalid`, `pair_ticket_wrong_device`, `account_disabled`) and keep the device token; `429` waits out `Retry-After`. The device token is a per-origin `AirlockDeviceCredential` in `EncryptedTokenStore`: sign-out keeps it, `AuthSession.forgetServer` (Settings → Server → Forget This Server) signs out first, then calls `DELETE /_airlock/device` (retrying a `503`; `404` means already gone) and deletes it. `AirlockInterceptor` on `LuneClient.httpClient` adds `X-Lune-Airlock-Token` only for the paired origin, never on stream passes (`/_airlock/s/…`, signed and header-free) or `/_airlock/pair`; every HTTP consumer must derive from `httpClient` so it inherits the header. Airlock statuses key on status + `X-Lune-Airlock-Error` (body `error` as fallback): `403 pending_approval` → waiting screen (poll `GET /api/v1/system/info` until `200`); `410 device_revoked` is definitive removal (a bare `410` is Lune's own stream refusal, not a revocation). The Airlock never answers a token holder with `401`, so a `401` is always Lune's session and refreshes as usual. On revocation sessions are kept, SSE loops stop, the token is cleared at once and `onAirlockDeviceRemoved` returns the user to pairing (`deviceRemoved = true`). A plain-text 404 (unknown token after a server reset) is confirmed against `/api/v1/system/info` (≤1 probe / 30 s) first. Contract source of truth: `lune/docs/security/AIRLOCK_CLIENT_CONTRACT.md`. LAN URLs have no token and send no header.
- **Origin-Scoped Auth & Signed Streaming:** `LuneClient` strips `Authorization` on cross-origin redirects and coalesces rotating refresh-token calls under a `Mutex`. Media playback streams signed `/stream/*` URLs without Bearer headers.

---

## 5. Build & Verification Commands

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"

# Run unit tests
./gradlew :core:network:testDebugUnitTest :app:tv:testDebugUnitTest

# Lint (must pass; tvprovider's RestrictedApi false positive is suppressed on WatchNextSync)
./gradlew :app:tv:lintDebug

# Build Android TV debug APK
./gradlew :app:tv:assembleDebug
```
