# MuSicX Incremental Upgrades Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Execute the approved upgrades spec in four independently shippable phases — hazards, god-object decomposition, performance tuning, then ponytail-ordered features (Diagnose playback → offline mode → Wrapped → queue-sync spike) — with zero behavior change in Phases 1–2 and zero DB schema change throughout.

**Architecture:** Work inside existing files along seams that already exist. `MusicService` keeps owning session/player lifecycle and its public flows; cohesive concerns (error policy, queue assembly, audio focus, normalization, episode position) move to small internal collaborators. ViewModel route-arg access goes through one typed helper. Features reuse existing resolvers, caches, DB flows, and share plumbing — no new modules, no new DI graph, no new dependencies by default.

**Tech Stack:** Kotlin 2.4.20, Jetpack Compose 1.12.1, Media3 1.10.1 (pinned — see Global Constraints), Room 2.8.5, Hilt 2.60.1, Coil 3.6.3, Ktor 3.6.0, InnerTubeX v0.8.4 via `:innertube`, JUnit 4 / Robolectric unit tests.

**Spec:** `docs/superpowers/specs/2026-12-14-upgrades-plan-design.md`

## Global Constraints

- **No DB schema changes.** Wrapped is read-only over existing `database.events()` (`Flow<List<EventWithSong>>`, `DatabaseDao.kt:1508`). DAO reorganization must produce a zero schema diff (verify with `MusicDatabaseMigrationTest` + `git diff` on `app/schemas/`).
- **Strings only in** `app/src/main/res/values/metrolist_strings.xml` (English). Do not edit `strings.xml` or any locale files.
- **Build gate:** `./gradlew :app:assembleFossDebug` green after every task. Note: this sandbox's AAPT2 daemon fails (`Aapt2Daemon` startup), so local evidence may be limited to Kotlin compile/unit tests — record the exact blocker instead of claiming APK success. CI builds the APKs.
- **No version bumps, no README/markdown edits, no commits/pushes** without explicit human authorization (per `AGENTS.md`). Commit steps below are templates for an authorized executor; without authorization, leave changes uncommitted for human review.
- **No new dependencies** unless a task's step explicitly justifies one (ponytail ladder: reuse in-repo helper > stdlib > native platform feature > already-installed dep > minimal new code). Mark deliberate simplifications with a `ponytail:` comment naming the ceiling + upgrade path.
- **Media3 stays at 1.10.1** (`gradle/libs.versions.toml` comment: 1.11.1 hides Android 17 media controls, #4404). Do not bump in this plan.
- **Comments only for complex/non-obvious logic.** Preserve load-bearing comments (e.g. `MainActivity` player-snapshot rationale, `onStop` keep-alive for Listen Together).
- **Pull `main` first** before starting any phase; keep diffs surgical to stay mergeable with upstream Metrolist syncs.

## Review Focus

Most likely to bite a user — each line is pinned by a test in its owning task:

- **Process-death / deep-link with missing route arg:** opening an artist/album/playlist route without its `savedStateHandle` key must show an error/empty state, never crash. → Task 1 test.
- **Enhance-on playlist after queue extraction:** drag-reorder stays disabled while Enhance is on, recommendations interleave 1-per-3 (leftovers appended), and queue start index is correct. → Task 6 tests + manual checklist.
- **Prefetch during queue churn / on metered network:** prefetch must cancel on queue change and never prefetch downloads on metered connections. → Task 13 tests.
- **Listen Together host backgrounds the app:** player binding must survive `onStop()` (host keeps reporting playback); hazards cleanup must not "fix" this into a disconnect. → Task 11 audit + manual checklist.
- **Diagnose playback while offline / transient resolver failure:** must report a classified warning and leave playback untouched — never crash, never block the player. → Task 15 tests.

---

## Phase 1 — Hazards

### Task 1: Typed route-arg accessor; migrate 11 ViewModels off `savedStateHandle...!!`

**Files:**
- Create: `app/src/main/kotlin/com/metrolist/music/extensions/SavedStateHandleExt.kt`
- Modify: `app/src/main/kotlin/com/metrolist/music/viewmodels/AlbumViewModel.kt`, `ArtistAlbumsViewModel.kt`, `ArtistItemsViewModel.kt`, `ArtistViewModel.kt`, `AutoPlaylistViewModel.kt`, `LibraryViewModels.kt`, `LocalPlaylistViewModel.kt`, `OnlinePlaylistViewModel.kt`, `OnlinePodcastViewModel.kt`, `TopPlaylistViewModel.kt`, `YouTubeBrowseViewModel.kt` (each: replace `savedStateHandle.get<String>("key")!!` with the accessor + null-guard driving the existing error/empty UI state)
- Test: `app/src/test/kotlin/com/metrolist/music/extensions/SavedStateHandleExtTest.kt`

**Interfaces:**
- Produces: `fun SavedStateHandle.stringArg(key: String): String?` (null when key absent — never throws). Later tasks do not consume this; it is terminal.
- Consumes: existing ViewModel error/empty-state patterns in each migrated file (reuse, do not invent new UI states).

- [ ] **Step 1: Write the failing test**

```kotlin
class SavedStateHandleExtTest {
    @Test fun stringArg_returnsValueWhenPresent() {
        val handle = SavedStateHandle(mapOf("albumId" to "abc"))
        assertEquals("abc", handle.stringArg("albumId"))
    }
    @Test fun stringArg_returnsNullWhenMissing() {
        val handle = SavedStateHandle(emptyMap())
        assertNull(handle.stringArg("albumId"))
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.extensions.SavedStateHandleExtTest`
Expected: FAIL with unresolved `stringArg`.

- [ ] **Step 3: Implement accessor + migrate the 11 ViewModels**

Create `SavedStateHandleExt.kt` with the one-liner above (`get<String>(key)`). In each ViewModel, read via `stringArg(...)` and early-return into the file's existing error/empty state when null (do not add new UI). Keep constructor injection (`SavedStateHandle`) unchanged.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.extensions.SavedStateHandleExtTest`
Expected: PASS. Also run: `./gradlew :app:assembleFossDebug`
Expected: PASS (or record sandbox AAPT2 blocker exactly).

- [ ] **Step 5: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/extensions/SavedStateHandleExt.kt app/src/main/kotlin/com/metrolist/music/viewmodels app/src/test/kotlin/com/metrolist/music/extensions/SavedStateHandleExtTest.kt
git commit -m "fix(viewmodels): replace savedStateHandle !! with null-safe accessor"
```

### Task 2: Remove `runBlocking` from core paths (`App`, `ContextExt`, `DatabaseDao`, `DownloadUtil`)

**Files:**
- Modify: `app/src/main/kotlin/com/metrolist/music/App.kt` (`newImageLoader` cache-size fallback, ~line 339; keep the `Dispatchers.IO` pre-read)
- Modify: `app/src/main/kotlin/com/metrolist/music/extensions/ContextExt.kt` (lines 20, 26)
- Modify: `app/src/main/kotlin/com/metrolist/music/db/DatabaseDao.kt:1564`
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/DownloadUtil.kt:116`
- Test: `app/src/test/kotlin/com/metrolist/music/AppCacheSizeTest.kt` (new; pure-logic test for the extracted resolver)

**Interfaces:**
- Produces: `fun resolveCoilCacheSizeMb(prefetched: Int?): Int` in `App.kt` companion or top-level in same file — returns prefetched value or the current default (512) with **no** blocking call. `newImageLoader` uses it; main thread never blocks.
- Consumes: existing `cachedCoilCacheSize` volatile + `MaxImageCacheSizeKey` DataStore read on `Dispatchers.IO` (unchanged).

- [ ] **Step 1: Write the failing test**

```kotlin
class AppCacheSizeTest {
    @Test fun resolve_usesPrefetchedValue() = assertEquals(256, resolveCoilCacheSizeMb(256))
    @Test fun resolve_fallsBackToDefaultWithoutBlocking() = assertEquals(512, resolveCoilCacheSizeMb(null))
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.AppCacheSizeTest`
Expected: FAIL with unresolved `resolveCoilCacheSizeMb`.

- [ ] **Step 3: Implement minimal non-blocking replacements**

- `App.kt`: delete the `runBlocking` fallback; `newImageLoader` calls `resolveCoilCacheSizeMb(cachedCoilCacheSize)`.
- `ContextExt.kt`: convert the two blocking helpers to `suspend` (or `Flow`) and update callers; if a caller is genuinely synchronous legacy code, wrap only that call site in `Dispatchers.IO` + add a `ponytail:` comment (ceiling: one blocking hop; upgrade: migrate caller to suspend).
- `DatabaseDao.kt:1564` + `DownloadUtil.kt:116`: same pattern — suspend-ify or IO-hop with `ponytail:` comment. Read each call site's caller chain before editing (fix at the shared function, not per-caller).

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.AppCacheSizeTest --tests com.metrolist.music.db.MusicDatabaseMigrationTest`
Expected: PASS. Then: `./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: cold-start app — images load with correct cache size, no main-thread stall.

- [ ] **Step 5: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/App.kt app/src/main/kotlin/com/metrolist/music/extensions/ContextExt.kt app/src/main/kotlin/com/metrolist/music/db/DatabaseDao.kt app/src/main/kotlin/com/metrolist/music/playback/DownloadUtil.kt app/src/test/kotlin/com/metrolist/music/AppCacheSizeTest.kt
git commit -m "fix(core): remove runBlocking from app startup and IO paths"
```

### Task 3: Remove `runBlocking` from ViewModels + alarm store

**Files:**
- Modify: `app/src/main/kotlin/com/metrolist/music/viewmodels/BackupRestoreViewModel.kt` (lines 93, 289)
- Modify: `app/src/main/kotlin/com/metrolist/music/viewmodels/LyricsMenuViewModel.kt` (line 90)
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/alarm/MusicAlarmStore.kt` (lines 68, 83)
- Test: none new (mechanical suspend-ification; covered by compile + existing suites). If a pure helper is extracted along the way, add one focused test for it in the same task.

**Interfaces:**
- Produces: suspend-based APIs where the blocking call was removed; callers updated in the same files. No new public API.

- [ ] **Step 1: Run existing tests to establish baseline**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS before changes (or record pre-existing failures/blockers verbatim).

- [ ] **Step 2: Convert each site**

Trace each `runBlocking` caller chain; convert the enclosing function to `suspend` and its callers to coroutine calls (`viewModelScope` / alarm-store scope already present patterns). Backup/restore IO already targets `Dispatchers.IO` — keep that. No behavior change: same results, same error surfacing (`reportException` where already used).

- [ ] **Step 3: Verify**

Run: `./gradlew :app:testDebugUnitTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: backup → restore round-trip; lyrics menu actions; set/cancel music alarm.

- [ ] **Step 4: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/viewmodels/BackupRestoreViewModel.kt app/src/main/kotlin/com/metrolist/music/viewmodels/LyricsMenuViewModel.kt app/src/main/kotlin/com/metrolist/music/playback/alarm/MusicAlarmStore.kt
git commit -m "fix(viewmodels): replace runBlocking with coroutine calls"
```

### Task 4: Triage remaining `!!` by crash risk

**Files:**
- Modify (null-guard clusters): `app/src/main/kotlin/com/metrolist/music/listentogether/ListenTogetherManager.kt` (`playTarget!!`/`pauseTarget!!` → logged no-op), `app/src/main/kotlin/com/metrolist/music/listentogether/ListenTogetherClient.kt` (session token, `_roomState.value!!`), `app/src/main/kotlin/com/metrolist/music/utils/SyncUtils.kt` (`playlist.browseId!!` → skip-with-log), `app/src/main/kotlin/com/metrolist/music/lyrics/ZemerLyricsProvider.kt` + `LyricsHelper.kt` (provider-result `!!` → existing filter/early-return path), `app/src/main/kotlin/com/metrolist/music/utils/potoken/PoTokenGenerator.kt`, `app/src/main/kotlin/com/metrolist/music/utils/Updater.kt` (`cachedReleaseInfo!!` → null-aware return)
- Modify: `app/src/main/kotlin/com/metrolist/music/MainActivity.kt` (`currentRoute!!`, `pendingIntent!!` — guard with existing null checks; do not change intent handling semantics)
- Test: existing `app/src/test/kotlin/com/metrolist/music/listentogether/*` suites must stay green; add `ListenTogetherManager` null-target test only if a pure seam already exists (else skip — ponytail: no new harness for this).

**Interfaces:**
- Produces: no new API. Sites that are provably safe by construction keep `!!` + a one-line `ponytail:` justification comment; all others become safe calls. Final `grep -rn '!!' app/src/main/kotlin` count documented in the task PR/commit body.

- [ ] **Step 1: Baseline inventory**

Run: `grep -rn '!!' app/src/main/kotlin --include='*.kt' | wc -l` (expect ~166) and save the list.

- [ ] **Step 2: Apply triage per file above**

For each site: if null is reachable (async callback, cache miss, restored state) → safe-call + existing logging/`reportException`. If unreachable by invariant → keep `!!` with `ponytail:` comment stating the invariant. Do not refactor beyond the guard.

- [ ] **Step 3: Verify**

Run: `./gradlew :app:testDebugUnitTest --tests "com.metrolist.music.listentogether.*" && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Re-run Step 1 grep; count must drop materially (route-arg sites already removed in Task 1).

- [ ] **Step 4: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/listentogether app/src/main/kotlin/com/metrolist/music/utils/SyncUtils.kt app/src/main/kotlin/com/metrolist/music/lyrics app/src/main/kotlin/com/metrolist/music/utils/potoken app/src/main/kotlin/com/metrolist/music/utils/Updater.kt app/src/main/kotlin/com/metrolist/music/MainActivity.kt
git commit -m "fix(safety): null-guard remaining !! crash sites"
```

---

## Phase 2 — God-object splits (behavior-preserving)

### Task 5: Extract playback error policy from `MusicService`

**Files:**
- Create: `app/src/main/kotlin/com/metrolist/music/playback/PlaybackErrorPolicy.kt`
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt` (delegate `waitOnNetworkError`, `triggerRetry`, `skipOnError`, `stopOnError`, `updateInitialBufferRecovery` decisions to the policy; execution stays in the service)
- Test: `app/src/test/kotlin/com/metrolist/music/playback/PlaybackErrorPolicyTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  enum class PlaybackErrorAction { RETRY, SKIP, STOP, WAIT_FOR_NETWORK }
  data class PlaybackErrorDecision(val action: PlaybackErrorAction, val userMessage: String? = null)
  fun decidePlaybackError(error: Throwable, retryCount: Int, hasNetwork: Boolean, bufferedAheadMs: Long): PlaybackErrorDecision
  ```
  Thresholds (max retries, buffer floor) copied **exactly** from current `MusicService` code — read the current implementations first; this task moves logic, it does not retune it.
- Consumes: nothing new. Diagnose (Task 15) consumes `PlaybackErrorAction`/`decidePlaybackError` later.

- [ ] **Step 1: Write the failing test** (characterization: encode current ladder)

```kotlin
class PlaybackErrorPolicyTest {
    @Test fun networkErrorWithRetriesLeft_waitsOrRetries() {
        val d = decidePlaybackError(IOException("timeout"), retryCount = 0, hasNetwork = false, bufferedAheadMs = 0)
        assertEquals(PlaybackErrorAction.WAIT_FOR_NETWORK, d.action)
    }
    @Test fun fatalError_stops() {
        val d = decidePlaybackError(IllegalStateException("fatal"), retryCount = 99, hasNetwork = true, bufferedAheadMs = 0)
        assertEquals(PlaybackErrorAction.STOP, d.action)
    }
    @Test fun exhaustedRetries_skips() {
        val d = decidePlaybackError(IOException("timeout"), retryCount = 10_000, hasNetwork = true, bufferedAheadMs = 0)
        assertTrue(d.action == PlaybackErrorAction.SKIP || d.action == PlaybackErrorAction.STOP)
    }
}
```
Adjust retry threshold literals to match current code after reading it (test encodes reality, not wishes).

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.playback.PlaybackErrorPolicyTest`
Expected: FAIL with unresolved `decidePlaybackError`.

- [ ] **Step 3: Implement policy + delegate from `MusicService`**

Create `PlaybackErrorPolicy.kt` implementing the current ladder verbatim. In `MusicService`, replace decision branches with `when (decidePlaybackError(...).action)` calling the existing execute-paths (`triggerRetry()`, `skipOnError()`, `stopOnError()`, `waitOnNetworkError()` bodies unchanged). No threshold changes.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.playback.PlaybackErrorPolicyTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: force a bad stream (offline mid-play) — retry/skip/stop behavior identical to before.

- [ ] **Step 5: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/playback/PlaybackErrorPolicy.kt app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt app/src/test/kotlin/com/metrolist/music/playback/PlaybackErrorPolicyTest.kt
git commit -m "refactor(playback): extract error recovery policy from MusicService"
```

### Task 6: Extract queue/automix assembly from `MusicService`

**Files:**
- Create: `app/src/main/kotlin/com/metrolist/music/playback/QueueAssembler.kt`
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt` (`playQueue`, `adoptQueue`, `startRadioSeamlessly`, automix fns, `playNext`/`addToQueue` delegate assembly; service still owns player calls)
- Reuse (do not modify semantics): `app/src/main/kotlin/com/metrolist/music/ui/screens/playlist/PlaylistRows.kt` `buildPlaylistRows` (Enhance interleave lives here — call it, don't reimplement)
- Test: `app/src/test/kotlin/com/metrolist/music/playback/QueueAssemblerTest.kt`

**Interfaces:**
- Produces (pure list assembly; executor finalizes parameter types from current code, names fixed):
  ```kotlin
  fun assembledStartIndex(requestedIndex: Int, assembledSize: Int): Int  // clamped, never negative/OOB
  ```
  plus the moved assembly logic behind descriptive names matching current functions (e.g. `buildPlayQueueItems(...)`). Invariants pinned by test: Enhance interleave 1-per-3 with leftovers appended (via `buildPlaylistRows`), start index correct for fast-start window, empty-input → empty.
- Consumes: `buildPlaylistRows` from Task-external UI layer (note: playback→ui dependency direction — if impure, keep the pure cadence logic in playback and have UI keep calling its own; do NOT create a playback→ui import without checking current dependency flow first; prefer moving the pure cadence helper down if needed, updating the 3 screen call sites).

- [ ] **Step 1: Write the failing test**

```kotlin
class QueueAssemblerTest {
    @Test fun startIndex_clampsToBounds() {
        assertEquals(0, assembledStartIndex(-5, 10))
        assertEquals(9, assembledStartIndex(99, 10))
        assertEquals(0, assembledStartIndex(3, 0))
    }
    @Test fun emptyQueue_assemblesEmpty() {
        assertTrue(buildPlayQueueItems(emptyList(), emptyList(), enhance = true).isEmpty())
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.playback.QueueAssemblerTest`
Expected: FAIL with unresolved symbols.

- [ ] **Step 3: Extract assembly; delegate from service**

Move list-ordering/index math verbatim from `MusicService` into `QueueAssembler`. Preserve: Enhance interleave cadence, leftover append, queue-growth-to-60-after-start behavior, 5-item fast-start window semantics. Player mutation calls stay in the service.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.playback.QueueAssemblerTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual (Review Focus #2): Enhance-on playlist play — recs interleaved, reorder disabled, starts at tapped track; shuffle covers all loaded tracks.

- [ ] **Step 5: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/playback/QueueAssembler.kt app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt app/src/test/kotlin/com/metrolist/music/playback/QueueAssemblerTest.kt
git commit -m "refactor(playback): extract queue assembly from MusicService"
```

### Task 7: Extract audio-focus & volume from `MusicService`

**Files:**
- Create: `app/src/main/kotlin/com/metrolist/music/playback/AudioFocusController.kt`
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt` (`setupAudioFocusRequest`, `handleAudioFocusChange`, `requestAudioFocus`, `abandonAudioFocus`, `toggleMute`/`setMuted`/`calculateEffectiveVolume`/`applyEffectiveVolume` delegate)
- Test: none new unless a pure volume function is extracted — if `calculateEffectiveVolume`-equivalent becomes pure, add `AudioFocusControllerTest` covering mute×duck×normalization-off cases in this task.

**Interfaces:**
- Produces: controller constructed with the `ExoPlayer`/player-provider + focus-requester lambdas as needed; service calls `controller.setup()`, `controller.onFocusChange(change)`, `controller.requestFocus(): Boolean`, `controller.abandon()`, `controller.setMuted(Boolean)`. Public `MusicService` API (`isMuted` flow, `toggleMute()`, `setMuted()`) unchanged.

- [ ] **Step 1: Baseline**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS before changes (or record pre-existing failures).

- [ ] **Step 2: Move code verbatim**

Cut the listed functions into `AudioFocusController`; service keeps thin delegates so no caller changes. Preserve listener registration/unregistration points exactly (setup in `onCreate` path, abandon on teardown).

- [ ] **Step 3: Verify**

Run: `./gradlew :app:testDebugUnitTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: incoming-call duck/pause-resume, mute toggle, headphone unplug pause behavior unchanged.

- [ ] **Step 4: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/playback/AudioFocusController.kt app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt
git commit -m "refactor(playback): extract audio focus and volume handling"
```

### Task 8: Extract audio normalization from `MusicService`

**Files:**
- Create: `app/src/main/kotlin/com/metrolist/music/playback/AudioNormalizer.kt`
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt` (`seedLoudnessCacheFromPrefs`, `applyCachedAudioNormalizationNow`, `applyAudioNormalization`, `applyAudioNormalizationBeforePlayback`, `setupAudioNormalization`, `openAudioEffectSession`, `closeAudioEffectSession` delegate)
- Test: none new (effect-session code is Android-bound; covered by compile + manual loudness check).

**Interfaces:**
- Produces: `AudioNormalizer` owning loudness cache + effect session; service retains `LoudnessEnhancer` lifecycle hooks calling `normalizer.setup(player)`, `normalizer.applyBeforePlayback(item)`, `normalizer.seedFromPrefs(prefs)`, `normalizer.close(sessionId)` as applicable. No behavior/threshold changes.

- [ ] **Step 1: Baseline**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS before changes (or record pre-existing failures).

- [ ] **Step 2: Move code verbatim**

Preserve cache-seeding timing (before first playback), normalization gain math, and effect-session open/close pairing exactly. Keep `ponytail:` comment only if an existing global-lock/scan pattern is encountered and deliberately retained.

- [ ] **Step 3: Verify**

Run: `./gradlew :app:testDebugUnitTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: normalization ON vs OFF loudness jump reduced; toggling pref mid-playback applies without restart glitch.

- [ ] **Step 4: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/playback/AudioNormalizer.kt app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt
git commit -m "refactor(playback): extract audio normalization"
```

### Task 9: Extract episode-position persistence from `MusicService`

**Files:**
- Create: `app/src/main/kotlin/com/metrolist/music/playback/EpisodePositionStore.kt` (name per codebase convention; may instead fold into existing episode/prefs helper if one exists — check `playback/` + `utils/` first)
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt` (`saveEpisodePosition`, `restoreEpisodePosition` delegate)
- Test: `app/src/test/kotlin/com/metrolist/music/playback/EpisodePositionStoreTest.kt` **only if** the store wraps pure key/value logic testable without Android; otherwise compile+manual only (ponytail: no harness for its own sake).

**Interfaces:**
- Produces: `suspend fun save(episodeId: String, positionMs: Long)` / `suspend fun restore(episodeId: String): Long?` (final names from current code) over the **existing** persistence mechanism. No schema change, no new DataStore keys unless current code already uses them.

- [ ] **Step 1: Locate current persistence**

Read `saveEpisodePosition`/`restoreEpisodePosition` bodies; identify storage (DB vs prefs). If storage is already a tiny helper, this task becomes: verify + add test if pure; else extract as above.

- [ ] **Step 2: Extract/delegate verbatim**

- [ ] **Step 3: Verify**

Run: `./gradlew :app:testDebugUnitTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: play podcast episode halfway, leave, reopen — resumes at position; finished episode restarts sensibly.

- [ ] **Step 4: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/playback/EpisodePositionStore.kt app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt
git commit -m "refactor(playback): extract episode position persistence"
```

### Task 10: Section `DatabaseDao` by concern (schema-diff must be zero)

**Files:**
- Modify: `app/src/main/kotlin/com/metrolist/music/db/DatabaseDao.kt` (2,083 lines → grouped sections: songs/artists/albums/playlists/history/events/search; region banners + consistent KDoc per query group). Split into per-aggregate DAO files **only if** each resulting file still compiles to identical schema (verify below); default is in-place sectioning.
- Adopt in passing: resolve the `DatabaseDao.kt:861/873` TODO by parameterizing the local-vs-remote artist filter (query param with current behavior as default) — UI wiring lands in Task 16.
- Test: existing `app/src/test/kotlin/com/metrolist/music/db/*` suites + `MusicDatabaseMigrationTest`.

**Interfaces:**
- Produces: unchanged public DAO surface (same function names/signatures) unless a split is proven schema-identical, in which case `MusicDatabase` aggregates the same queries. Either way callers unchanged.

- [ ] **Step 1: Baseline + schema snapshot**

Run: `./gradlew :app:testDebugUnitTest --tests "com.metrolist.music.db.*"` and `git status --porcelain app/schemas/` (must be clean).
Expected: PASS.

- [ ] **Step 2: Section (and optionally split)**

Reorder/group queries with banners; do not rename functions, do not change SQL. If splitting: one DAO per aggregate, `MusicDatabase` exposes delegating members preserving today's call sites. Add the filter parameter for line 861/873 queries with default = current behavior, plus a `ponytail:` comment if the filter stays in-Kotlin post-query (ceiling: full-table scan on huge libraries; upgrade: SQL `WHERE`).

- [ ] **Step 3: Verify zero schema diff**

Run: `./gradlew :app:testDebugUnitTest --tests "com.metrolist.music.db.*" && git diff --stat app/schemas/`
Expected: tests PASS; **empty** schema diff. Any diff = stop, revert split, keep in-place sectioning only. Then: `./gradlew :app:assembleFossDebug` PASS (or record blocker).

- [ ] **Step 4: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/db
git commit -m "refactor(db): section DatabaseDao by aggregate, no schema change"
```

### Task 11: Extract `MainActivity` update-check block; audit player-binding lifecycle

**Files:**
- Create: `app/src/main/kotlin/com/metrolist/music/utils/UpdateChecker.kt` (holds the `AvailableUpdate` + check/notify flow currently inline in `MetrolistApp`)
- Modify: `app/src/main/kotlin/com/metrolist/music/MainActivity.kt` (call `UpdateChecker`; keep `playerConnectionSnapshot` pattern and `onStop` keep-alive **unchanged** unless audit proves a leak)
- Test: none new for UI; existing `Updater`-related tests must stay green. Lifecycle audit deliverable: findings recorded as comments only where a proven leak is fixed; otherwise a `ponytail:`-style note in the commit body/PR (no doc files per `AGENTS.md`).

**Interfaces:**
- Produces: `object/class UpdateChecker` with `suspend fun checkForUpdateFlow(...): AvailableUpdate?` (final signature from extracted block) + notification posting helper. `MainActivity` keeps rendering `availableUpdate` state identically.
- Review Focus #4 guardrail: do **not** move binding teardown into `onStop()`; Listen Together hosting depends on the current lifetime.

- [ ] **Step 1: Baseline + audit read**

Read `serviceConnection`, `safeUnbindService`, `onStart/onStop/onDestroy`, `DisposableEffect(activePlayerConnection...)`. Write down (in commit/PR body later) whether `dispose()` pairing is airtight. Only fix if a concrete double-dispose/leak path is found.

- [ ] **Step 2: Extract update-check block verbatim**

Move `AvailableUpdate` data class + the `LaunchedEffect(checkForUpdates)` body into `UpdateChecker`; `MainActivity` collects/exposes the same state. Preserve dismissal keys, KMP-vs-standalone priority, notification id 1001, permission gating.

- [ ] **Step 3: Verify**

Run: `./gradlew :app:testDebugUnitTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: update prompt appears/dismisses/persists correctly; Listen Together host survives backgrounding (start session, home-button away 1 min, return — guest still synced).

- [ ] **Step 4: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/utils/UpdateChecker.kt app/src/main/kotlin/com/metrolist/music/MainActivity.kt
git commit -m "refactor(activity): extract update check from MainActivity"
```

---

## Phase 3 — Performance tuning

### Task 12: Tap-to-play latency instrumentation + prewarm verification

**Files:**
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/PlayerConnection.kt` (log tap→resolved→ready marks via existing Timber patterns)
- Modify (only if a gap is found): `app/src/main/kotlin/com/metrolist/music/utils/InnerTubeXPlayer.kt` / `App.kt` prewarm path (2.5 s delay + visitorData wait loop)
- Test: none new (logging only); verification is logcat/manual + existing suites.

**Interfaces:**
- Produces: stable Timber tag (e.g. `PlaybackLatency`) with three marks: `play_requested`, `stream_resolved`, `first_buffer_ready` + elapsed ms. No new analytics backend, no user-visible change. Diagnose (Task 15) may reuse the mark names.

- [ ] **Step 1: Add marks**

Instrument the play entry points already used by UI taps; guard with the same `BuildConfig.DEBUG`/existing logging conventions used nearby (keep always-on cost ~zero: string formatting only on emit).

- [ ] **Step 2: Verify prewarm covers first play**

Cold-start the app (fresh process), tap a track immediately: confirm logs show prewarm/cipher/PO-token ready *before* `stream_resolved`, or first-play still resolves without an extra stall. If a stall exists, fix by starting prewarm earlier (same mechanism, earlier trigger) — no new warmup stack.

- [ ] **Step 3: Verify**

Run: `./gradlew :app:testDebugUnitTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: record warm (~100–500 ms) tap-to-play before/after in commit body; no regression vs Spotify deferred-engine behavior.

- [ ] **Step 4: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/playback/PlayerConnection.kt app/src/main/kotlin/com/metrolist/music/utils/InnerTubeXPlayer.kt app/src/main/kotlin/com/metrolist/music/App.kt
git commit -m "perf(playback): instrument tap-to-play latency, verify prewarm"
```

### Task 13: Bounded next-track stream prefetch

**Files:**
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/StreamUrlCache.kt` (add `prefetch` entry point over existing resolve/cache API — read its current API first)
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt` (on media-item transition / queue adopt: prefetch next ≤2 items; cancel job on queue change)
- Test: `app/src/test/kotlin/com/metrolist/music/playback/StreamPrefetchTest.kt`

**Interfaces:**
- Produces: `suspend fun StreamUrlCache.prefetch(mediaIds: List<String>)` (name from current class conventions) that no-ops for already-cached/empty input; service-side `prefetchJob: Job?` cancelled+replaced on every queue/transition change.
- Guardrails (Review Focus #3): window = next 2 only; skip when `waitingForNetworkConnection` or Data-Saver/metered (use existing connectivity checks — search for current usage, reuse it); never block current playback; failures swallowed to cache-miss (existing path).

- [ ] **Step 1: Write the failing test**

```kotlin
class StreamPrefetchTest {
    @Test fun prefetch_cachedIds_areSkipped() = runTest {
        val cache = FakeStreamUrlCache(cached = setOf("a"))
        cache.prefetch(listOf("a", "b"))
        assertEquals(listOf("b"), cache.resolveCalls)
    }
    @Test fun prefetch_empty_isNoOp() = runTest {
        val cache = FakeStreamUrlCache()
        cache.prefetch(emptyList())
        assertTrue(cache.resolveCalls.isEmpty())
    }
}
```
(Adapt fake to the real `StreamUrlCache` constructor/API after reading it; keep assertions identical in spirit.)

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.playback.StreamPrefetchTest`
Expected: FAIL with unresolved `prefetch`.

- [ ] **Step 3: Implement bounded prefetch**

Add `prefetch` to `StreamUrlCache`; wire service transitions to call it with `queue.drop(currentIndex + 1).take(2)` equivalents from current queue state. Cancel prior job on transition/adopt/clear. Reuse existing metered-network detection.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.playback.StreamPrefetchTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: skip rapidly through queue — no stale-track playback, no runaway resolves in `PlaybackLatency` logs; airplane-mode toggle shows no prefetch attempts.

- [ ] **Step 5: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/playback/StreamUrlCache.kt app/src/main/kotlin/com/metrolist/music/playback/MusicService.kt app/src/test/kotlin/com/metrolist/music/playback/StreamPrefetchTest.kt
git commit -m "perf(playback): prefetch next-track streams in bounded window"
```

### Task 14: Coil cache defaults review (evidence-based; may be no-op)

**Files:**
- Modify (only with evidence): `app/src/main/kotlin/com/metrolist/music/App.kt` (`newImageLoader` defaults: 15% memory, `MaxImageCacheSizeKey` default 512 MB disk)
- Test: `AppCacheSizeTest` (Task 2) extended only if defaults change.

**Interfaces:**
- Produces: either (a) unchanged defaults + documented rationale in commit body, or (b) adjusted default constants with before/after ANR/OOM evidence cited. No settings-UI changes in this task.

- [ ] **Step 1: Gather evidence**

Review crash/ANR reports available locally (opt-in GitHub issue dumps, `AnrWatchdog` logs if present). If no OOM/ANR signal attributable to Coil, default outcome is (a) no change — record that explicitly. Skipped-by-design beats churn (ponytail).

- [ ] **Step 2: Apply only if evidence warrants**

Change defaults in `App.kt` (+ `resolveCoilCacheSizeMb` test expectations). Keep 0 = disabled disk cache semantics.

- [ ] **Step 3: Verify**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.AppCacheSizeTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker).

- [ ] **Step 4: Commit** (only if authorized; skip commit entirely if no-op)

```bash
git add app/src/main/kotlin/com/metrolist/music/App.kt app/src/test/kotlin/com/metrolist/music/AppCacheSizeTest.kt
git commit -m "perf(images): adjust Coil cache defaults per ANR evidence"
```

---

## Phase 4 — Features (ponytail order)

### Task 15: One-tap "Diagnose playback" (smoke test + shareable report)

**Files:**
- Create: `app/src/main/kotlin/com/metrolist/music/playback/PlaybackDiagnostics.kt` (report model + smoke-test runner over existing resolvers)
- Create: `app/src/main/kotlin/com/metrolist/music/ui/screens/settings/DiagnosePlaybackScreen.kt`
- Modify: `app/src/main/kotlin/com/metrolist/music/ui/screens/settings/*` + navigation route (follow existing settings-screen + `NavigationBuilder` patterns; entry point in Player/Settings settings list per existing conventions — executor picks the exact existing menu surface)
- Strings: `app/src/main/res/values/metrolist_strings.xml` only (screen title, run button, section labels, copy/share actions)
- Test: `app/src/test/kotlin/com/metrolist/music/playback/PlaybackDiagnosticsTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  data class DiagnosticSection(val name: String, val status: DiagnosticStatus, val detail: String)
  enum class DiagnosticStatus { OK, WARNING, FAILED }
  data class DiagnosticReport(val sections: List<DiagnosticSection>, val generatedAtEpochMs: Long)
  fun formatDiagnosticReport(report: DiagnosticReport): String  // plain-text, sanitized
  suspend fun runPlaybackDiagnostics(currentMediaId: String?): DiagnosticReport
  ```
  Sections: settings/proxy sanity → visitorData/PO-token liveness → stream resolve (current track via `VideoPlaybackResolver`/`InnerTubeXPlayer` paths + `StreamUrlCache`) → first-buffer probe → error-policy classification (reuses Task 5 `decidePlaybackError`).
- Review Focus #5: resolver failure/offline/timeout → `WARNING`/`FAILED` sections with details; screen never crashes; playback never blocked (run in `viewModelScope`, cancellable). Sanitize: never include cookie/token values (reuse crash-report sanitization approach in `utils/CrashReporter` if present).

- [ ] **Step 1: Write the failing test**

```kotlin
class PlaybackDiagnosticsTest {
    @Test fun formatReport_includesAllSectionsAndNoSecrets() {
        val report = DiagnosticReport(listOf(
            DiagnosticSection("Streams", DiagnosticStatus.FAILED, "resolve timeout")
        ), generatedAtEpochMs = 0)
        val text = formatDiagnosticReport(report)
        assertTrue(text.contains("Streams"))
        assertTrue(text.contains("FAILED"))
    }
    @Test fun offlineResolve_classifiesAsWarningNotCrash() = runTest {
        val report = runPlaybackDiagnostics(mediaId = "x", resolver = FakeResolver.Offline)
        assertTrue(report.sections.any { it.status == DiagnosticStatus.WARNING || it.status == DiagnosticStatus.FAILED })
    }
}
```
(Adapt fake injection to the runner's seams after reading `VideoPlaybackResolver`/`InnerTubeXPlayer` APIs; keep assertions.)

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.playback.PlaybackDiagnosticsTest`
Expected: FAIL with unresolved diagnostic types.

- [ ] **Step 3: Implement runner + screen**

`PlaybackDiagnostics.kt`: run sections sequentially with per-section timeouts (reuse existing timeout values where present); each section isolated in `runCatching` → status mapping. Screen: "Run diagnostics" button → progress → section list (icons/colors per existing settings patterns) → Copy/Share buttons using existing share-intent patterns. Add metrolist_strings entries. Wire route + settings entry per existing conventions.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.playback.PlaybackDiagnosticsTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual (Review Focus #5): run online (all/mostly OK), run in airplane mode (WARNING/FAILED, app responsive, music keeps playing/paused state intact), copy report → paste → verify no cookie/token substrings.

- [ ] **Step 5: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/playback/PlaybackDiagnostics.kt app/src/main/kotlin/com/metrolist/music/ui/screens/settings/DiagnosePlaybackScreen.kt app/src/main/res/values/metrolist_strings.xml app/src/test/kotlin/com/metrolist/music/playback/PlaybackDiagnosticsTest.kt
git commit -m "feat(diagnostics): add one-tap diagnose playback report"
```

### Task 16: Better offline mode (download prefetch, offline-first search, download polish)

**Files:**
- Modify: `app/src/main/kotlin/com/metrolist/music/playback/DownloadUtil.kt` + `ExoDownloadService.kt` (predictive download of next tracks on unmetered only)
- Modify: search ViewModel(s) in `app/src/main/kotlin/com/metrolist/music/viewmodels/` + `YouTube` search path in `:innertube` callers (DB-first merge; do not change `:innertube` parsing APIs)
- Modify: `app/src/main/kotlin/com/metrolist/music/db/DatabaseDao.kt` (consume Task 10's local/remote filter parameter in library UI; SQL-side filter if trivial)
- Strings: `app/src/main/res/values/metrolist_strings.xml` only (offline/download labels)
- Test: focused unit test for the merge/dedupe logic if extracted pure (e.g. `OfflineSearchMergeTest`); otherwise existing suites + manual.

**Interfaces:**
- Produces: `fun mergeSearchResults(local: List<...>, remote: List<...>): List<...>` (pure, executor names types from current search models) — local hits first, remote deduped by id, remote failure → local-only result. Download prefetch reuses Task 13's guardrails (≤2 window, unmetered-only, cancel on queue change) but targets `DownloadUtil` enqueue instead of stream cache.

- [ ] **Step 1: Write the failing test** (for the pure merge function)

```kotlin
class OfflineSearchMergeTest {
    @Test fun merge_localFirstAndDedupedById() {
        val merged = mergeSearchResults(localIds = listOf("a", "b"), remoteIds = listOf("b", "c"))
        assertEquals(listOf("a", "b", "c"), merged)
    }
}
```
(Adapt to real item types after reading current search models; keep the invariant assertions.)

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.OfflineSearchMergeTest`
Expected: FAIL with unresolved `mergeSearchResults`.

- [ ] **Step 3: Implement**

(a) Pure merge + offline-first search flow in the search ViewModel (local DB query first, remote second, failure → local). (b) Predictive downloads: on transition, enqueue next ≤2 **only when unmetered** (reuse connectivity check from Task 13), cancel stale prefetches on queue change. (c) Wire Task 10's filter param into library UI (Songs/Artists screens) with existing preference patterns. (d) Download-management polish strictly over existing state (retry/remove/storage display) — no new download engine.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.OfflineSearchMergeTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: airplane-mode search returns local songs/history; queue a playlist on Wi-Fi → next tracks download; switch to metered → prefetch stops.

- [ ] **Step 5: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/playback/DownloadUtil.kt app/src/main/kotlin/com/metrolist/music/viewmodels app/src/main/kotlin/com/metrolist/music/db/DatabaseDao.kt app/src/main/res/values/metrolist_strings.xml
git commit -m "feat(offline): predictive downloads and offline-first search"
```

### Task 17: Wrapped / year-in-review (read-only aggregation + shareable card)

**Files:**
- Create: `app/src/main/kotlin/com/metrolist/music/ui/screens/wrapped/WrappedAggregator.kt` (pure aggregation; screen in existing `wrapped/` package — check current contents first and extend, don't duplicate)
- Modify: `app/src/main/kotlin/com/metrolist/music/ui/screens/wrapped/*` (render summary + share card via existing share/image patterns)
- Strings: `app/src/main/res/values/metrolist_strings.xml` only
- Test: `app/src/test/kotlin/com/metrolist/music/ui/screens/wrapped/WrappedAggregatorTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  data class WrappedSummary(val totalMinutes: Long, val topTracks: List<Pair<String, Int>>, val topArtists: List<Pair<String, Int>>)
  fun summarizeWrapped(events: List<EventWithSong>, sinceEpochMs: Long): WrappedSummary
  ```
  (final field types from `Event`/`EventWithSong` entities — read `db/entities/Event.kt` + `EventWithSong.kt` first). Empty/short history → zeroes + empty lists (screen shows "not enough history" empty state, reusing existing patterns).
- Consumes: `database.events()` (`DatabaseDao.kt:1508`). No new queries, no schema change.

- [ ] **Step 1: Write the failing test**

```kotlin
class WrappedAggregatorTest {
    @Test fun emptyHistory_yieldsZeroSummary() {
        val s = summarizeWrapped(emptyList(), sinceEpochMs = 0)
        assertEquals(0L, s.totalMinutes); assertTrue(s.topTracks.isEmpty())
    }
    @Test fun countsPlayMinutesAndRanks() {
        val s = summarizeWrapped(/* fixtures: song A x3 @180s, song B x1 @60s */, sinceEpochMs = 0)
        assertEquals(3, s.topTracks.first().second)
        assertEquals(10, s.totalMinutes)
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.ui.screens.wrapped.WrappedAggregatorTest`
Expected: FAIL with unresolved `summarizeWrapped`.

- [ ] **Step 3: Implement aggregator + screen**

Pure aggregation in `WrappedAggregator.kt`; screen collects `database.events()`, filters by `since`, renders top lists + minutes, share button exports card/text via existing intents. Respect `PauseListenHistoryKey` (already used for history-button visibility — Wrapped with paused history shows empty state).

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew :app:testDebugUnitTest --tests com.metrolist.music.ui.screens.wrapped.WrappedAggregatorTest && ./gradlew :app:assembleFossDebug`
Expected: PASS (or record exact blocker). Manual: fresh install → empty state; seeded history → correct tops; share intent opens chooser.

- [ ] **Step 5: Commit** (only if authorized)

```bash
git add app/src/main/kotlin/com/metrolist/music/ui/screens/wrapped app/src/main/res/values/metrolist_strings.xml app/src/test/kotlin/com/metrolist/music/ui/screens/wrapped/WrappedAggregatorTest.kt
git commit -m "feat(wrapped): add year-in-review from local history"
```

### Task 18: Cross-device queue sync — spike note only (no production code)

**Files:**
- Create: `docs/superpowers/specs/2026-12-14-queue-sync-spike.md` (spike findings; NOT code)

**Interfaces:**
- Produces: spike doc answering: synced state (queue ids/order, index, positionMs, play state, shuffle/repeat), conflict rule (recommend host-wins with position-tolerance window, justified from Listen Together behavior), transport options (extend Listen Together protobuf channel vs MediaSession cross-device — pros/cons), failure modes (diverged queues, clock skew, offline peer), estimated implementation tasks if go.
- Consumes: `listentogether/` message/playback-sync code + tests as reference patterns. No production files touched.

- [ ] **Step 1: Study Listen Together sync**

Read `ListenTogetherManager`/`ListenTogetherClient` sync loops, `MessageCodec`/`PlaybackSync`/`QueueSync` tests, protobuf definitions under `listenTogetherProto/`.

- [ ] **Step 2: Write spike doc with go/no-go**

Recommendation + exit criteria per spec. If no-go, state what evidence would flip it.

- [ ] **Step 3: Verify**

Run: `./gradlew :app:testDebugUnitTest` (unchanged — spike adds no code).
Expected: PASS (or record exact blocker). Human reviews spike doc; implementation (if any) becomes a future spec+plan.

- [ ] **Step 4: Commit** (only if authorized)

```bash
git add docs/superpowers/specs/2026-12-14-queue-sync-spike.md
git commit -m "docs: queue sync spike findings and recommendation"
```

### Task 19: Phase close-out verification & handoff

**Files:**
- Modify (only if needed): none planned — verification only. Report in commit body/PR (no markdown edits per `AGENTS.md` unless a human authorizes doc updates).

- [ ] **Step 1: Full local verification**

Run: `./gradlew :app:testDebugUnitTest && ./gradlew :innertube:testDebugUnitTest && ./gradlew :app:assembleFossDebug`
Expected: PASS each. If sandbox AAPT2 blocks assemble/testDebugUnitTest resource steps, capture the exact failure (`Aapt2Daemon` startup) and state that APK verification is CI's (per user guidance) — never claim local APK success without an APK.

- [ ] **Step 2: Invariant checks**

Run: `git diff --stat app/schemas/` (must be empty) and `grep -rn '!!' app/src/main/kotlin --include='*.kt' | wc -l` (report before/after vs Task 1 baseline ~166) and `grep -rn 'runBlocking' app/src/main/kotlin --include='*.kt'` (expect only justified `ponytail:`-marked sites, if any).

- [ ] **Step 3: Manual checklist handoff** (human/emulator — cannot run in sandbox)

- Cold start → tap-to-play latency sanity (Task 12 marks).
- Enhance playlist interleave + reorder-disabled + shuffle-all (Task 6).
- Listen Together host background-survival (Task 11).
- Diagnose online/offline runs + report sanitization (Task 15).
- Offline search + Wi-Fi prefetch downloads + metered stop (Task 16).
- Wrapped empty/seeded states + share (Task 17).
- Backup/restore, alarm, lyrics menu smoke (Task 3).

- [ ] **Step 4: Commit** (only if authorized; skip if verification-only with no changes)

```bash
git commit -m "chore(verify): upgrades plan verification notes"
```



