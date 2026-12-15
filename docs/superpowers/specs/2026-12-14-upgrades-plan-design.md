# MuSicX Incremental Upgrades Plan — Design

## Goal

Stabilize and incrementally upgrade MuSicX (Android app + `innertube` + `spotify` + `desktop`) through low-risk, behavior-preserving refactors and ponytail-ordered feature work, prioritized as **performance/stability first, feature upgrades second**, without DB schema changes, without new dependencies by default, and without breaking upstream-Metrolist mergeability. Every step must keep `./gradlew :app:assembleFossDebug` green (CI builds APKs; local verification is compile/unit-test scoped where the sandbox lacks a working AAPT2/emulator).

## Scope

- **In scope:**
  - Hazard removal: `runBlocking` elimination, `!!` (`savedStateHandle` + other crash-risk sites) cleanup, player-binding lifecycle audit.
  - Behavior-preserving decomposition of god-objects: `MusicService.kt` (5,796 lines), `DatabaseDao.kt` (2,083 lines), `MainActivity.kt` (1,728 lines).
  - Performance tuning: tap-to-play latency budget/instrumentation, predictive stream prefetch, ANR-watchdog-driven main-thread audits, Coil cache review.
  - Features in dependency order: (1) one-tap "Diagnose playback", (2) better offline mode (predictive prefetch + offline-first search + download management), (3) Wrapped / year-in-review (read-only aggregation), (4) cross-device queue sync **spike/design only** (implementation deferred until validated).
- **Out of scope for this plan:**
  - `:wear` revival (tracked follow-up: add `include(":wear")` to `settings.gradle.kts`; module + phone-side `WearMediaBridgeService` already exist and are functional, just orphaned from the build).
  - DB schema changes (per `AGENTS.md`: only if absolutely necessary — none planned here; Wrapped must be read-only over existing `events()`).
  - New third-party dependencies without explicit justification (ponytail ladder: reuse > stdlib > native platform > already-installed dep > minimal new code).
  - Media3 bump past 1.10.1 until the Android 17 media-controls regression (#4404: 1.11.1 hides Android 17 media controls) is fixed upstream.
  - Version bumps, README/markdown edits, commits/pushes (all require explicit human authorization per `AGENTS.md`).

## User-Approved Decisions

- **Priorities:** Performance & stability + Feature upgrades (roadmap order respected in phasing below). Code-health-only and DevEx/CI-only plans were offered and not selected.
- **Wear:** deferred ("fix wear later"). The one-line re-enable is recorded as a follow-up, not in this plan's critical path.
- **Aggressiveness:** Incremental wins. No deep restructure, no new feature modules, no DI/navigation overhaul.
- **Approach:** A — Stabilize → tune → ship features (B = features-first and C = hazards+Diagnose-only were offered and declined in favor of A with ponytail discipline inside each phase).
- **Design approval:** Sections 1–4 + phasing approved in chat before this spec was written. This spec's approval gates implementation planning (writing-plans), per the brainstorming hard-gate.

## Current State (evidence from deep look, 2026-12-14)

### Modules & flavors

- `settings.gradle.kts` includes `:app`, `:innertube`, `:spotify`, `:desktop`. The `:wear` module (`wear/`, Wear OS companion using Compose for Wear + Data Layer `PhoneBridge`) is **not included**, so it never builds — this is why "the wear part is broken". Its phone-side counterpart (`app/src/gms/kotlin/com/metrolist/music/wear/WearMediaBridgeService.kt` + `MediaItemJson.kt` + `wear_capabilities.xml`) exists and is GMS-flavor-only by design (keeps FOSS/Izzy F-Droid-clean).
- App flavors: `foss` (default; updater, no Cast), `gms` (Cast + wear bridge), `izzy` (F-Droid-compliant: no Cast, no updater). Build gate per `AGENTS.md`: `:app:assembleFossDebug`.
- Stack: Kotlin 2.4.20, AGP 9.4.1, Compose 1.12.1, Material3 1.5.0-alpha28, Media3 1.10.1 (pinned, see #4404), Room 2.8.5, Hilt 2.60.1, Ktor 3.6.0, Coil 3.6.3, InnerTubeX v0.8.4 (stream extraction; local `innertube` module wraps/extends it).

### God-objects

- `app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt` — **5,796 lines**. Single class owns: `MediaSession` lifecycle, `ExoPlayer` creation (`createExoPlayer`), audio focus (`setupAudioFocusRequest`/`handleAudioFocusChange`/`requestAudioFocus`/`abandonAudioFocus`), effective volume/mute, queue + automix (`playQueue`, `adoptQueue`, `startRadioSeamlessly`, `getAutomix`, `playNext`/`addToQueue`), library/like toggles, audio normalization + loudness cache + effect session, error/recovery policy (`waitOnNetworkError`, `triggerRetry`, `skipOnError`, `stopOnError`, `updateInitialBufferRecovery`), episode position save/restore, notification updates, Cast handler, video stream targets. Clear seams already exist by function grouping.
- `app/src/main/kotlin/com/metrolist/music/db/DatabaseDao.kt` — **2,083 lines** (Room DAO covering songs/artists/albums/playlists/history/events).
- `app/src/main/kotlin/com/metrolist/music/MainActivity.kt` — **1,728 lines**. Contains a load-bearing pattern: `PlayerConnection` is held in a plain field while a separate `playerConnectionSnapshot` `mutableStateOf` drives Compose, specifically to avoid recomposition when the service unbinds (see comments in `serviceConnection`/`safeUnbindService`). `onStop()` intentionally keeps the binding alive while backgrounded so Listen Together hosting doesn't break; full teardown is in `onDestroy()`.

### Hazard inventory

- **`!!` operators: 166** in `app/src/main/kotlin`. Highest risk: 11 ViewModels dereference `savedStateHandle.get<String>(...)!!` for route args (e.g. `albumId`, `artistId`, `playlistId`, `browseId`, `top`, `podcastId`) — a missing/restored arg crashes instead of degrading. Other clusters: lyrics providers (`ZemerLyricsProvider`, `LyricsHelper`), `PoTokenGenerator`, `Updater` cache, Listen Together (`playTarget!!`/`pauseTarget!!`), `SyncUtils` playlist browseId.
- **`runBlocking`:** `App.kt` Coil cache-size fallback in `newImageLoader` (mitigated by a background pre-read on `Dispatchers.IO`, but the blocking fallback remains), `DatabaseDao.kt:1564`, `ContextExt.kt` (x2), `DownloadUtil.kt:116`, plus `BackupRestoreViewModel`, `LyricsMenuViewModel`, `MusicAlarmStore`.
- **TODOs (only 4 in app main):** `LyricsUtils.kt:860` (language picker — speculative, skip per ponytail), `DatabaseDao.kt:861/873` (filter local vs remote artists in UI — small, adoptable in offline/library work), `ui/theme/Type.kt:15` (M3 Expressive fonts — cosmetic, defer).

### Testing

- 64 `*Test*.kt` files. Strong: `innertube` parser regression suites (`ParserRegressionTest`, `PageHelperTest`, album/artist/playlist/podcast page tests). App side: DB/logic unit tests exist (`MusicDatabaseMigrationTest`, `PlaybackSyncTest`, `QueueSyncTest`, Discord token/reconnect, TTML parser, etc.) but playback/UI paths are largely untested. No instrumented test source set was found in the fast pass; verification relies on unit tests + manual checklists + CI APK builds.

### Existing performance wins to preserve

- Deferred Spotify recommendation engine: tap-to-play ~100–500 ms warm (engine moved to `nextPage()` background work) — don't regress this pattern when touching queues.
- `InnerTubeXPlayer.prewarm()` runs off the first-play path after a 2.5 s delay + visitorData wait.
- ANR watchdog (debug builds) + opt-in crash reporting to GitHub Issues already instrument main-thread stalls; Phase 3 builds on these rather than adding a new observability stack.
- Coil `MemoryCache` at 15% + configurable disk cache (0 = disabled) in `App.newImageLoader`.

## Architecture & Component Isolation

Principle: **carve along existing seams, keep public surfaces identical.** No new Gradle modules, no DI graph changes, no navigation changes. `MusicService` remains the `MediaSessionService`/`MediaLibraryService` owner; extracted units are plain internal collaborators (ponytail: no interface-over-abstraction unless a second implementation/test double actually needs it — unit tests may justify a narrow seam, decided per extraction).

### MusicService decomposition (behavior-preserving)

Extract, in this order (each step independently buildable/testable):

1. **Audio-focus & volume** (`setupAudioFocusRequest`, `handleAudioFocusChange`, `requestAudioFocus`, `abandonAudioFocus`, mute/effective-volume helpers) → `AudioFocusController` (or equivalent name fitting codebase conventions). Owns focus listener registration + volume application against the player.
2. **Error/recovery policy** (`waitOnNetworkError`, `triggerRetry`, `skipOnError`, `stopOnError`, `updateInitialBufferRecovery`) → pure-ish policy object: given `(error, retryCount, networkState, bufferedMs)` decides `Retry/Skip/Stop/WaitForNetwork`. `MusicService` executes the decision. This becomes the single source of truth Diagnose Playback reports against.
3. **Queue/automix assembly** (`playQueue`, `adoptQueue`, `startRadioSeamlessly`, automix fetch/add fns, `playNext`/`addToQueue` ordering) → queue-builder collaborator. Must preserve: Enhance interleave semantics (1 rec after every 3 songs, unified `buildPlaylistRows` across Local/YT/Spotify), drag-reorder disabled while Enhance on, correct queue start indices, background queue growth to 60 with 5-item fast-start window.
4. **Audio normalization** (loudness cache seeding, `applyAudioNormalization*`, `setupAudioNormalization`, effect-session open/close) → `AudioNormalizer`.
5. **Episode position** (`saveEpisodePosition`/`restoreEpisodePosition`) → small store collaborator over existing DB/prefs (no schema change).

Left in `MusicService`: service lifecycle (`onCreate`/`onDestroy`), player creation, session callback wiring, notification updates, Cast/video registration, state flows exposed to UI (`currentMediaMetadata`, `isPlayerReady`, `playerFlow`, `automixItems`, …).

### DatabaseDao organization

Prefer **in-place sectioning** (region comments + consistent query grouping) over splitting DAOs, since Room multi-DAO splits risk schema/export churn. Only split into per-aggregate DAOs if it can be done with zero schema diff (`room.schemaLocation` output unchanged — verified by `MusicDatabaseMigrationTest` + schema file diff). Adopt the `DatabaseDao.kt:861/873` TODO (local-vs-remote artist filter) as a query-parameter/UI concern in the library work, not a schema change.

### MainActivity extraction

Extract only the two self-contained blocks: (a) update-check + notification posting (`AvailableUpdate`, `Updater.checkForUpdate`/`getLatestKmpRelease`/`getDownloadUrlForCurrentVariant` flow), (b) the service bind/unbind + `PlayerConnection` snapshot management **only if** it can move without touching the recomposition guard semantics. If (b) proves load-bearing in place, leave it and document why (ponytail: don't fix what the comments warn is fragile).

## Data Flow

### Playback path (unchanged externally)

UI (`PlayerConnection`) → `MusicService` (now delegating) → `ExoPlayer` with stream URLs from `InnerTubeXPlayer`/`StreamUrlCache`; queue supplied by `Queue` implementations (`YouTubeQueue`, Spotify queues) built by the extracted queue collaborator. Android Auto / Cast / wear-bridge (when revived) still hit the same `MediaLibrarySessionCallback` (`onGetChildren`/`onSearch`) — decomposition must not change its contract.

### Tap-to-play latency budget (Phase 3)

- Instrument: time from play-tap → stream-resolved → first-buffer (`STATE_READY`), logged via existing Timber/ANR-watchdog channels (no new analytics backend).
- Warm: ensure `InnerTubeXPlayer.prewarm()` + visitorData/PO-token readiness complete before first play (already implemented; verify no regression path where first play blocks on cipher/PO-token init).
- Prefetch: while a track plays, resolve stream URLs for the *next* 1–2 queue items into `StreamUrlCache` (bound the prefetch window; respect metered-network/Data-Saver and download-only constraints; cancel on queue change). Extend the existing Spotify fast-start pattern rather than inventing a new cache.
- Coil: re-validate `MaxImageCacheSizeKey` default (512 MB disk, 15% memory) against ANR/OOM reports; adjust defaults only with evidence.

### Feature data flows

- **Diagnose playback:** synchronous-on-demand smoke test over *existing* resolvers: settings sanity (proxy parse, locale/country) → `YouTube.visitorData`/PO-token liveness → resolve current track stream (via `VideoPlaybackResolver`/`InnerTubeXPlayer` paths + `StreamUrlCache`) → first-buffer probe → error-policy classification. Output: structured sections rendered in-app + copy/share as text (reuse crash-report sanitization patterns; never log cookies/tokens). No network backend, no new deps.
- **Offline mode:** (a) predictive prefetch of *downloads* for next tracks on unmetered connections using existing `DownloadUtil`/`ExoDownloadService`; (b) offline-first search: query local DB (songs/artists/playlists/history) before network, merge/dedupe when online returns; (c) download-management polish (queue visibility, retry, storage info) over existing download state. Local-artist filter TODO folds in here.
- **Wrapped:** read-only aggregation over existing `database.events()` (+ `eventCount()` flow already used for the history button): top tracks/artists, listening minutes, streaks; shareable card via existing image export/share patterns (`UCrop`/share intents already in app). No new tables, no sync.
- **Queue sync spike (design-only in this plan):** prototype protocol sketch reusing Listen Together message patterns (`MessageCodec`/`PlaybackSync` tests exist as reference): what state (queue IDs/order, index, position, play state) syncs, conflict rule (host-wins vs last-writer-wins), transport options. Exit criteria: a written spike note + go/no-go recommendation. No production code.

## Error Handling & Stability

- **`runBlocking` removal, per site:**
  - `App.newImageLoader`: keep background pre-read; fallback becomes a constant default (or `runCatching` non-blocking cached value) — `newImageLoader` is called on the main thread by Coil's singleton init, so it must never block.
  - `DatabaseDao:1564`, `ContextExt`, `DownloadUtil:116`, `BackupRestoreViewModel`, `LyricsMenuViewModel`, `MusicAlarmStore`: convert callers to proper `suspend`/`Flow` collection or `lifecycleScope`/`applicationScope` launches. Where a truly synchronous legacy API forces a block, isolate it behind a `Dispatchers.IO` boundary with a `ponytail:` comment naming the ceiling and upgrade path.
- **`!!` cleanup, triaged:**
  - *Route args (11 ViewModels):* introduce one tiny typed accessor (e.g. `savedStateHandle.requireString(key)` / `argFlow`) in existing `extensions`/utils, returning `null` → ViewModel exposes an error/empty state instead of crashing. One helper, reused everywhere.
  - *Provider/cache sites* (`ZemerLyricsProvider` timing validation, `LyricsHelper`, `PoTokenGenerator`, `Updater`): replace with `?.let`/early-return + existing `reportException` where the value is genuinely optional; keep `!!` only where an invariant is proven and add a `ponytail:` comment saying why it's safe.
  - *Listen Together* (`playTarget!!`/`pauseTarget!!`, session token): null → logged no-op/reconnect path, never crash the sync loop.
- **Error taxonomy:** formalize the existing retry → skip → stop ladder (see §Architecture item 2) so UI toasts, notifications, and Diagnose share one mapping from error class → user message + recovery action.
- **Lifecycle:** audit `PlayerConnection.dispose()` call sites (`onServiceDisconnected`, `safeUnbindService`, `onDestroy`) preserving current intentional behavior: binding survives `onStop()` (Listen Together hosting), teardown only on finish/destroy. Any change here requires a manual Listen Together smoke check.

## Testing & Verification

- **Build gate:** `./gradlew :app:assembleFossDebug` must stay green after every phase (per `AGENTS.md`). Note: this sandbox lacks a functional AAPT2 daemon (observed `Aapt2Daemon` startup failures) and emulator; APK assembly is CI's job — local verification = Kotlin compile + unit tests, with exact manual steps reported for human/CI follow-through. Do not claim APK success from local runs alone.
- **Unit tests (new, minimal per ponytail — one runnable check per non-trivial extracted unit):**
  - Error-policy decisions (retry/skip/stop/wait matrix).
  - Queue/automix assembly invariants (interleave cadence, start-index correctness, Enhance-on reorder guard).
  - `savedStateHandle` accessor (present → value; missing → null/error state, no crash).
  - Wrapped aggregation (empty history, single-track, date-boundary cases).
  - Keep all existing suites green, especially `innertube` parser tests and `MusicDatabaseMigrationTest` (schema-unchanged proof for DAO work).
- **Manual checklists (human/emulator):** tap-to-play latency sanity, queue growth/shuffle across loaded tracks, Enhance interleave on Local/YT/Spotify playlists, Listen Together host/guest sync, downloads offline playback, Diagnose report accuracy offline vs online, Wrapped card export.
- **String changes:** only `app/src/main/res/values/metrolist_strings.xml` (English). No locale mass-edits, no `strings.xml` edits.

## Phasing

1. **Phase 1 — Hazards.** `runBlocking` removal + `!!` triage (route-arg accessor first) + lifecycle audit (observe/document; change only if a leak is proven). Smallest diffs, immediate crash/ANR risk reduction. Shippable alone.
2. **Phase 2 — God-object splits.** MusicService extractions in listed order, then DatabaseDao sectioning (schema-diff-checked), then MainActivity block extractions (update-check first; binding last/never-if-fragile). Behavior-preserving; tests land with each extraction.
3. **Phase 3 — Performance.** Latency instrumentation → prewarm verification → bounded next-track prefetch → Coil defaults review (evidence-based only).
4. **Phase 4 — Features.** Diagnose playback → offline mode → Wrapped → queue-sync spike (design note only).

Expose nothing behind new feature flags unless a phase proves risky in testing; prefer shipping incrementally on `main` per established fork workflow (no version bumps in this plan).

## Risks

- **MusicService split regressions:** playback is the product. Mitigation: extract pure policy/assembly first (testable without a player), keep `MusicBinder`/flows untouched, manual queue/Enhance/Listen-Together checklists per step.
- **Upstream merge pain:** Metrolist syncs land frequently (see chore branches). Mitigation: keep diffs surgical, avoid renaming public surfaces, no schema churn. If a split conflicts heavily with an incoming sync, pause that extraction and rebase strategy with a human.
- **Prefetch cost:** over-eager prefetch burns data/battery. Mitigation: bounded window (next 1–2), unmetered-only for downloads, cancel-on-queue-change, respect existing user toggles.
- **Diagnose false alarms:** smoke tests can flake on transient network. Mitigation: classify as warning vs failure, retry-once semantics matching the error policy, never block playback on Diagnose results.
- **Sandbox verification limits:** AAPT2/emulator unavailable locally. Mitigation: honest reporting — compile/unit-test evidence here, APK + GUI checklists executed in CI/by human per `AGENTS.md` §Building and testing.

## Implementation Notes

- Follow `AGENTS.md` strictly: pull `main` first; clear `type(scope): description` commit messages (only when a human authorizes committing); strings only in `metrolist_strings.xml`; no DB schema edits; comments only for complex/non-obvious logic; performance/battery/maintainability first; ask a human when requirements are ambiguous; build after changes; no version bumps; ponytail minimalism throughout (reuse > stdlib > native > installed dep > minimal new code; `ponytail:` comments where a simplification has a known ceiling).
- Prefer existing patterns: `reportException`, Timber tags, `safeDataStoreEdit`, `StreamUrlCache`, `InnerTubeXPlayer`, `VideoModeController`/`VideoPlaybackResolver` shapes from the audio/video-toggle work.
- Wear follow-up (out of scope, one line when scheduled): add `include(":wear")` to `settings.gradle.kts`, build `:wear:assembleDebug` + GMS phone APK with matching `applicationId`/signing, pair-test browse/search/play via `WearMediaBridgeService`.
