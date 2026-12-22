# AGENTS.md — `LuneServer/lune-android` (Native Android Clients)

This document describes the architecture, conventions, design invariants, and build workflow for **Lune Android** (`github.com/LuneServer/lune-android`), starting with the native **Android TV** client (`minSdk 26`, `compileSdk 37.1`, `targetSdk 35`).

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

- **Language & Concurrency:** Kotlin 2.4, Coroutines + `StateFlow`, `kotlinx.serialization`
- **UI Framework:** Jetpack Compose for TV (`androidx.tv:tv-material`, `androidx.tv:tv-foundation`), Coil 3 (`coil-compose` + `coil-network-okhttp`), ZXing core for RFC 8628 pairing QR codes, `androidx.tvprovider` for the home-screen Watch Next row
- **Video Playback:** Unified **Media3 ExoPlayer** (`androidx.media3`) with **Jellyfin's `media3-ffmpeg-decoder`** (`EXTENSION_RENDERER_MODE_ON`) for MKV/WebM/TS/MP4 Direct Play, DTS/TrueHD/AC-3/E-AC-3/FLAC audio decoding, HDR10/HDR10+/Dolby Vision device capability probing (`AndroidTvCapabilities`), ASS/WebVTT/SRT subtitle rendering with synced `SubtitleStyle`, `SkipSegmentTracker` auto-skip, `UpNextTiming` credits takeover, and a custom cinema-dark TV HUD (`LunePlayerScreen`).
- **Build System:** Multi-module Gradle 9.6.0 + Version Catalog (`gradle/libs.versions.toml`), AGP 9.5.3 (built-in Kotlin), `minSdk 26`, `compileSdk 37.1`, `targetSdk 35`, application ID `dev.luneserver.lune.tv`.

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
│   ├── network/                        # Shared Kotlin networking, OpenAPI DTOs, RFC 8628 + Bearer/Refresh auth, EncryptedTokenStore, Airlock (airlock/), ArtworkSizing (artwork/), HomeTitleKeys (home/), AutoQuality + StallTracker + AutoStepDownController + SkipSegmentTracker + UpNextTiming (playback/)
│   └── ui/                             # Shared Compose design system (brand v3 "The Screen-Lit Room"), LuneTheme/LuneColors/LuneFont/LuneDetailTitle/LuneMotion/LuneShadow, LuneAmbientWash (ambient/), LuneHorizonMark, LuneChip/LuneMetaLine/LuneStatusDot/LuneSurfaceCard, LunePosterCard/LuneBackdropCard/LuneHeroScrim, LuneFormat
└── app/
    └── tv/                             # Android TV application (MainActivity, AppRouter, SignedInShell, Onboarding, Home + MediaShelf, Libraries + LibraryPreviewBand, Detail + DetailTabStrip + EpisodeCard, Search, My List, Requests, Settings, Media3 Player)
        └── src/main/kotlin/dev/luneserver/lune/tv/
            ├── common/                 # LuneForm (SettingsGroup, SettingRow, FormActionRow, LuneAlert, LunePickerDialog), TvInputField (IME Next/Done + D-pad focus routing)
            ├── collections/            # Collections grid + Collection detail (full-bleed hero locked to hero ambient wash)
            ├── detail/                 # ItemDetailScreen, SeriesDetailScreen, DetailTabStrip, EpisodeCard (3-line description clamp)
            ├── home/                   # HomeScreen (eager vertical scroll, HomeTitleKeys dedupe, daily unwatched picks) + MediaShelf (trailing See all, per-shelf focus memory)
            ├── library/                # LibraryBrowseScreen + LibraryPreviewBand (Play/Pause quick-play, pinned filters), MyListScreen, SearchScreen, DiscoverAndRecentScreens
            ├── notifications/          # NotificationsStore (inbox state) + NotificationsScreen
            ├── onboarding/             # ServerConnect, DevicePairing (friendly error mapper), PasswordLogin (Down → Sign in), AirlockPairing/Approval (LuneSurfaceCard)
            ├── profiles/               # "Who's Watching?" switcher (PIN / owner password), avatar picker, create profile, ProfileIcon assets
            ├── requests/               # RequestsBrowseModel (Discover tabs, filters, paging) + RequestsScreen (request / cancel / search sheets)
            ├── together/               # Watch Together: session, coordinator, settings screens (join, people & groups), player overlays
            ├── player/                 # LunePlayerScreen, PlayerHudComponents (Apple-matched HUD, unified quality ladder, Transcoding-off Original-only menu, Info/Chapters/Media Info), PlayerPauseSynopsis, ExoTogetherSync, TrickplayPreview
            └── watchnext/              # WatchNextSync + WatchNextArtworkProvider (Android counterpart of the tvOS Top Shelf)
```

---

## 4. Visual Design, Brand & TV Invariants

Follow `../lune-brand/BRAND.md` and `../lune-apple/AGENTS.md`:
- **Appearance & Brand v3 ("The Screen-Lit Room"):** `LuneAppearance` is stored per device in `SharedPreferences` (`lune_tv_appearance`, default `.SYSTEM`). Dark canvas is Obsidian (`#09090B`), surfaces Graphite (`#141417`) and Charcoal (`#1E1E22`), hairlines `#2C2C31`; Light matches `lune-web`/`lune-apple` (`#F5F5F7` / `#FFFFFF` / `#E8E8ED` / `#D2D2D7`, ink `#1D1D1F`, telemetry `#0071E3`, healthy `#157A37`, warning `#945800`). Pill Ink is `#0C0D12` (`onAccent`) and Scrim Ink is `#06070E` (`scrimInk`, fixed). `LuneTheme` also provides `LocalReduceMotion` from `Settings.Global.ANIMATOR_DURATION_SCALE == 0f` ("The Still Room Rule").
- **Ambient Wash (`LuneAmbientWash`):** Mounted once behind `SignedInShell` via `LocalLuneAmbientFocus`. Artwork is requested at `ArtworkSizing.AMBIENT_BUCKET` (`w=160`), decoded at 64px, and CPU-baked off-thread into a 256×144 bitmap (1.6× saturation, 3-pass separable box blur, Dark 95th-percentile luma cap `0.22`, and 3-stop canvas veil `38/62/80%` dark / `55/78/90%` light) so it runs identically on `minSdk 26–35` with zero per-frame GPU blur cost. Hero bands dissolve into the room in Dark mode and end cleanly in Light mode; `LuneAmbientWashSlice` backs `LibraryPreviewBand`.
- **Sized Artwork Requests (`ArtworkSizing`):** All same-origin Lune item, series, and collection poster/backdrop URLs are resolved through `ArtworkSizing` / `LuneClient.resolveArtworkUrl` (`?w=<bucket>`, buckets `160, 360, 720, 1280, 1920, 2560` matching server `NormalizeArtworkWidth`). `LuneArtworkImage` requires `targetWidth: Dp` and rounds `targetWidth * density` up to the next bucket, so 1080p TVs ask for `360`/`720`/`1920` and 4K TVs ask for `720`/`1280`/`2560` (capped at `2560`, never omitting `w=`). `LuneAmbientWash` uses `w=160`, and `WatchNextSync` sizes by display density and hashes the sized URL into its cache filename. Coil memory/disk cache keys include `?w=<bucket>` so smaller thumbnails never satisfy larger hero slots. Endpoints that do not support `?w=` (`/artwork/chapters/`, `/artwork/people/`, `/trickplay/`, `/users/.../avatar`, and external URLs) are left untouched.
- **Playback Is Always Cinema-Dark:** `LunePlayerScreen` wraps its entire UI in `LuneTheme(forceDark = true)` regardless of the device appearance setting.
- **Monochrome Chrome, Live Blue Rule & Sentence Case:** Primary CTAs use Pure White (`#FFFFFF`) with Pill Ink (`#0C0D12`) over dark/artwork (adaptive `inkStrong` / `onInkStrong` on Light canvas). **The Live Blue Rule:** Lunar Blue (`#64D2FF` dark / `#0071E3` light) is reserved strictly for *live* server activity (downloading requests, active Watch Together room/invites, unread badge, awaiting pairing approval, active transcode/remux telemetry) — never static content (`DUAL`, pairing codes, settled statuses). Copy is sentence case everywhere with no uppercase eyebrows (`LuneMetaLine` replaces hero kickers; `LuneDetailTitle` provides length-banded Bold detail titles; anime libraries use a flower icon `LocalFlorist`, never sparkles).
- **Hero Scrim (matches lune-apple `LuneHeroScrim`):** `LuneHeroScrim(leftScrim = …, opensIntoRoom = …)` builds every layer on fixed Scrim Ink (`#06070E`), with a base dim, eased bottom fade, left fade (`STANDARD` on Home/Requests, `SOFT` on item/series/collection heroes), and top vignette.
- **Poster Captions & Opt-In Badges:** Poster captions follow `LuneShellFormat` / `lune` #125 (`LuneFormat.cardSubtitle`, `recentCardSubtitle`, `newEpisodesSubtitle`): single-line, sentence case, whole minutes rounded down (`Ns` under 1 min), episodes written `S1 E2` / `E5` / `EP 5` (via `LuneFormat.episodeCode`, dropping titles that only repeat the code), and **never** include ratings. Ratings stay on Hero/Detail/Preview (`LuneRatingBadgesRow` using `LuneRatingColors` brand colours) and opt-in `PosterRatingChip` honoring `UserPreferences.poster_badges` (default none).
- **Back Button & Frosted Sidebar (matches tvOS Menu):** pushed page → back one page; tab root → Home; Home → open the floating frosted sidebar (Home focused, background subtly blurred on API 31+ and scaled to `0.985x`); sidebar open on Home → leave the app. Back in a sidebar opened elsewhere closes it and goes Home, so Back never loops. Nav rows use full-pill (`999.dp`) geometry with Outlined→Filled icons, and the footer is Settings above the active profile pill and circular Notifications bell (Right from the profile reaches the bell).
- **Home, Shelves & Detail Ergonomics:** Home uses an eager vertical `Column(verticalScroll)` (bounded shelves, lazy horizontal `LazyRow`s) with `20.dp` bottom padding so fast Down presses never leave an empty bottom gap (`lune-apple` #48/#49). `HomeTitleKeys` deduplicates titles across Hero/Up Next → My List → Recently Added, and an empty queue features a daily-shuffled rated unwatched movie (`HomeUnwatchedPicks`). `MediaShelf` puts `"See all"` at the trailing end of each Recently Added row (`lune-apple` #50, zero focusable header controls) and remembers each row's last-focused card via `focusProperties { enter }` so Up/Down entry lands on the remembered card or first card, never mid-row (`lune-apple` #52). `enter` only redirects to a card that is composed (`listState.layoutInfo.visibleItemsInfo`): a scrolled-out card's `FocusRequester` is detached and focusing it throws. When the remembered card leaves the row or a refresh adds cards before it, the shelf forgets it and scrolls back to the start; Recently Added shelves are `key(library.id)`-ed so scroll and focus memory never move between shelves. Item and Series Detail screens use full-bleed heroes (`LuneDetailTitle`), a 4-pill action bar (`Play`/`Resume`, `Watch Together`, `My List`, `More`), and `DetailTabStrip` below (a plain `Row`; focusing a tab selects it, and entering the strip from above or below always lands on the selected tab); `EpisodeCard` clamps episode descriptions to 3 lines (`lune` #120) and updates the hero/room on focus. Libraries pin `LibraryPreviewBand` (2-line safe title clamp per `lune` #124, Play/Pause quick-play, pinned filter row) above the 6-column poster wall.
- **Unified Quality Ladder & Smart Remote Quality (`lune` #123):** `AutoQuality` matches `internal/stream/quality_ladder.go` (`Original`, `4K · 40 Mbps`, `1080p · 20 Mbps`, `1080p · 10 Mbps`, `720p · 4 Mbps`, `480p · 1.5 Mbps`, `360p · 0.7 Mbps`) filtered to source resolution. **Auto** is the default: `resolveLoadQuality` probes `GET /api/v1/playback/probe` (`LuneClient.playbackProbe()`, 1500ms timeout, 10-min cache, 0.8× headroom) once per title, and again only when the viewer picks Auto; the pick lives in `AutoQualityState`, which is never a key of the load effect (storing it must not re-negotiate). `AutoStepDownController` owns the stall wiring and the step-down: `StallTracker` (2 stalls/60s or a ≥5s stall after the 8s grace) is fed from the Player.Listener, where only a real pause ends a stall (entering buffering also reports "not playing"), every seek discontinuity (viewer, auto-skip, Watch Together sync) resets it, and a stall seen while the gate is closed is dropped. The gate matches web: Auto, `plan.remote`, `transcodeEnabled && canTranscode`, not in Watch Together, playing, not in flight, and not already refused for this session. A step-down negotiates the lower rung first and switches only on success (a failure keeps the current stream; a refused Direct Play step-down stops the unused session), renegotiates at the new position after a seek, and clears the probe cache so the next play re-probes (no mid-play step-up). The player listener reads per-title state through `rememberUpdatedState` because the ExoPlayer outlives a next-episode switch, and the final progress report runs on a scope that outlives the player composition. `plan.transcodeEnabled` defaults to `true` so older servers still get the ladder; when a server reports `false`, the TV quality sheet hides transcode rungs and offers only `Original` with a quiet note.
- **Scrubbing, Pause Synopsis & Player HUD (matches lune-apple `AetherPlayerView`):** Default HUD focus lands on the full-width scrubber; format pills (`4K`, `HDR`, `Atmos`/`5.1`, `CC`) appear below the `LuneFont.overlayTitle` only while the scrubber is focused; the HUD Skip button is a white `LunePrimaryButton` and Watch Together carries a live pulsing `LuneStatusDot`. Pausing with the HUD idle transitions after 4s into `PlayerPauseSynopsisOverlay` over a Scrim Ink wash (any key restores HUD, Play/Pause resumes). Onboarding screens use opaque `LuneSurfaceCard`s with friendly sentence-case pairing errors (`DevicePairingErrors`, `lune-apple` #49) and `TvInputField` IME Next/Done + Down → Sign in focus routing (`lune-apple` #52).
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
