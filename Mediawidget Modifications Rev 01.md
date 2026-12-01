# MediaWidget Modification Plan — Revision 01

## Execution Profile & Antigravity Pool Rules
- **Project**: MediaWidget (`com.droid.mediawidget`, v1.32.0 / versionCode 33)
- **Plan File**: `MediaWidget_modifications_rev_01.md`
- **Execution Mode**: **Single Agent** — **NEVER spawn subagents.** Execute all edits, builds, and tests directly in the main agent loop.
- **Target Model**: **Gemini 4 Neon — Medium thinking** (Google AI Pro plan).
- **Pool Efficiency Rules**:
  - Read referenced files once per phase in batched reads; avoid speculative repo sweeps or re-reading unchanged files.
  - Batch independent edits within a phase before running Gradle verification once per phase gate.
  - Do not add new Gradle dependencies or perform web searches; all verified Android 14–16 platform rules are embedded below.

---

## 1. Current Codebase Context & Blast Radius

### Verified Stack & Versions (`app/build.gradle.kts`)
- **Android SDK**: `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`, Java/Kotlin JVM 17
- **UI**: Jetpack Compose BOM `2026.03.01` (`material3`), `androidx.activity:activity-compose:1.13.0`, `androidx.window:window:1.5.0`
- **Core & Media**: `androidx.core:core-ktx:1.18.0`, `androidx.media:media:1.7.0`, `kotlinx-coroutines-android:1.10.2`
- **Tests**: JUnit `4.13.2`, Robolectric `4.14.1` (offline cache configured in `build.gradle.kts`), `androidx.test:core:1.7.0`, `compose-ui-test-junit4`, JaCoCo `0.8.13`
- **Existing Test Suite (12 files)**: `MainActivityLaunchTest`, `WidgetSettingsRepositoryTest`, `AndroidMediaSystemBridgeTest`, `InstalledMediaAppScannerTest`, `MediaPlaybackControllerTest`, `ActiveMediaSessionRegistryTest`, `SleepTimerManagerTest`, `SettingsScreenUiTest`, `SettingsViewModelTest`, `FormFactorLayoutResolverTest`, `MediaControlWidgetProviderRobolectricTest`, `WidgetVisualRendererTest`.

### Verified Root Causes to Fix
1. **Cross-source breakage from tangled heuristics**: Hardcoded app branches (`isAmazonMusic` in `ActiveMediaSessionRegistry.kt`, `AudioSource.LIBBY` in `AndroidMediaSystemBridge.kt`) and shared English-only string-matching lists (`interpretShuffleText`, `interpretLikeText`) cause edits for one source to invert or break others.
2. **State races & silent Spotify grace-period bug**:
   - `AudioSource.fromId(switchedAwayId)` returns `AudioSource.SPOTIFY` when `switchedAwayId` is empty/null (`MediaPlaybackController.kt`, `ActiveMediaSessionRegistry.kt`, `MediaSessionListenerService.kt`).
   - `MediaPlaybackController.togglePlayPause()` writes `KEY_SWITCHED_AWAY_TIME = now`, re-arming the 15-second suppression window without switching sources.
   - `KEY_SWITCHED_AWAY_SOURCE` ignores `customPackageName`, breaking switches between custom apps (`AudioSource.OTHER`), and `MediaSessionListenerService.prefsChangeListener` does not observe `KEY_CUSTOM_PKG`.
   - `AudioSource.AMAZON_MUSIC.packageName` is hardcoded to `com.amazon.mp3`, missing `com.amazon.music` (already declared in `AndroidManifest.xml`).
3. **Unreliable one-click background activation & source switching**:
   - `dispatchPlayPause()` calls `sendMediaKeyEvent()` before `tryMediaBrowserPlay()`, causing immediate `launchSourceApp()` foreground yanks on apps without a `MediaButtonReceiver`, or firing up to 4 competing play signals (including a global `AudioManager` key event after 500ms that can wake the wrong app).
   - `dispatchNext()`, `dispatchPrevious()`, and `dispatchSkip()` never wake inactive sources.
   - `startSourceInBackground()` disconnects `MediaBrowser` after 500ms and sends `KeyEvent.KEYCODE_UNKNOWN` (ignored by apps).
   - `MediaControlWidgetProvider.onReceive()` posts 300ms/500ms/1000ms delayed `Handler` callbacks without `goAsync()` or routing through `MediaSessionListenerService`.
   - `setActiveSource()` / `setActiveCustomApp()` only pauses `previousSource`, leaving other playing sessions running.
4. **Flaky Shuffle & Like controls/indicators**:
   - `ActiveMediaSessionRegistry.getOrCreateCompatController()` connects asynchronously, so `compatController.shuffleMode` returns `SHUFFLE_MODE_INVALID` on first read (hiding the button), never evicts destroyed session tokens, and only listens to `onSessionReady` / `onShuffleModeChanged`.
   - `AndroidMediaSystemBridge.dispatchLike()` double-dispatches both `compatController.transportControls.setRating()` and `controller.transportControls.setRating()`.
5. **Rough/squashed widget corners & dropped taps**:
   - `widget_media_standard.xml` uses `scaleType="fitXY"` on `widget_backdrop_image` while `MediaControlWidgetProvider` renders `backdropBitmap` using `maxHeightDp` (full launcher cell height) instead of the content's actual `wrap_content` height—squashing corners into ovals and thinning top/bottom borders.
   - Both `widget_card_container` and `widget_backdrop_image` apply `@drawable/bg_widget_clip` (`android:radius="22dp"`) with `clipToOutline="true"`, slicing off the 4 corners whenever the user sets a corner radius below `22dp`.
   - `MediaSessionListenerService.progressTickRunnable` triggers full `updateAllWidgets()` rebuilds every 2 seconds while playing, which can drop launcher taps.

### Must-Not-Regress Features
- Existing theme presets (`SYSTEM_DEFAULT`, `DYNAMIC`, `ALBUM_ART`, `GREYSCALE`, `LIQUID_GLASS`, `CUSTOM` + sub-presets)
- Sleep timer (`SleepTimerManager`), volume slider & hardware volume sync (`SystemVolumeObserver`), custom discovered apps (`InstalledMediaAppScanner`), foldable & GooglebookOS wide-screen multi-window support

---

## 2. Finalized Design Decisions

- **Priority Sources (Dedicated Isolated Adapters)**: **Spotify**, **Libby**, **Audible**, **YouTube**, **Apple Music**, **Amazon Music** — plus `GenericMediaSourceAdapter` for Tidal, Qobuz, YouTube Music, Musicolet, and custom apps.
- **One-Tap Source Switching**: Pause **all** other currently playing sessions, switch active source, save outgoing source state, and pre-warm the newly selected source in the background (remain paused until Play is tapped).
- **One-Tap Background Activation & Fallback**: When any transport button (Play/Pause, Next, Previous, Skip) is tapped for an inactive source, run a single serialized wake pipeline: `MediaBrowser` connect (2500ms timeout) → `MediaSessionService` bind → targeted `ACTION_MEDIA_BUTTON`. Only if **all** background wake paths fail, fall back to `launchSourceApp()`. Never fire a global `AudioManager` media key when targeting a specific source.
- **Shuffle & Like Policy**: Hide unsupported buttons per source (zero dead buttons). Every adapter explicitly declares whether the source supports Shuffle/Like and owns its own action/state detection and dispatch rules.
- **Keep Dependencies Lean**: Do **not** add `androidx.media3:media3-session` and do **not** add a new Foreground Service. Reuse the system-bound `MediaSessionListenerService` (with `BroadcastReceiver.goAsync()` fallback if unbound).
- **Widget Edges & Responsiveness**: Remove hardcoded `22dp` `bg_widget_clip.xml` clipping and `fitXY` distortion; compute content-matched backdrop height so all radii (`0dp`–`32dp`) render crisp, uniform corners and borders on GooglebookOS and phones. Use `partiallyUpdateAppWidget()` strictly for text + progress bar updates on 2-second ticks.
- **Settings UI Overhaul**: Reorganize `SettingsScreen` into clean collapsible sections/tabs (**Sources**, **Appearance & Theme**, **Layout & Controls**, **Diagnostics**) with dropdowns/chips + a collapsible **Active Session Inspector** card (with Copy Debug Info).

---

## 3. Embedded Verified Technical Research

- **Partial Widget Updates (`AppWidgetManager.partiallyUpdateAppWidget`)** — Per [Android Developers: Create an advanced widget](https://developer.android.com/develop/ui/views/appwidgets/advanced), `partiallyUpdateAppWidget` merges actions into the previously cached `RemoteViews` and is ignored until at least one full `updateAppWidget` has run. **Hard constraint**: *never* call `setImageViewBitmap`, `setImageViewIcon`, or `setImageViewUri` inside `partiallyUpdateAppWidget` because prior image allocations stay retained in `system_server` memory until the next full update. Use `partiallyUpdateAppWidget` **exclusively** for `setTextViewText(R.id.widget_time_elapsed, ...)`, `setTextViewText(R.id.widget_time_total, ...)`, and `setProgressBar(R.id.widget_progress_bar, ...)` on 2-second progress ticks.
- **Android 12+ Widget Corner Clipping** — Per [Android 12 widgets improvements](https://developer.android.com/about/versions/12/features/widgets), launchers on API 31+ automatically clip views marked as `@android:id/background` or clipped via `clipToOutline`. Removing `@drawable/bg_widget_clip` (`22dp`) and `clipToOutline="true"` from `widget_card_container` and `widget_backdrop_image`, and rendering the anti-aliased rounded rectangle + border stroke directly onto an aspect-matched `backdropBitmap` with `scaleType="fitCenter"` (or exact-height `ImageView`) ensures user-chosen `0dp`–`32dp` radii are never chopped off or squashed.
- **Android 15/16 Background Execution & Bound Services** — Per [Android 15 foreground service changes](https://developer.android.com/about/versions/15/changes/foreground-service-types) and [Bound services overview](https://developer.android.com/develop/background-work/services/bound-services), `bindService()` (used by `MediaBrowser`) is permitted from background contexts without foreground service exemptions. Routing async wake/retry/session-sync callbacks through the already system-bound `MediaSessionListenerService` (and guarding widget `onReceive()` with `goAsync()` when the listener isn't bound) prevents Android from killing 300ms–2500ms wakeups mid-flight.

---

## 4. UI/UX & Code Quality Standards

- **Adapter Isolation Invariant**: No source-specific `if (source == AudioSource.X)` conditionals may remain in `ActiveMediaSessionRegistry.kt` or `AndroidMediaSystemBridge.kt`. All per-app quirks live exclusively inside `domain/adapters/`.
- **Visual Polish**: Uniform border stroke thickness on all 4 sides and smooth circular corners at every radius (`0dp`, `8dp`, `16dp`, `22dp`, `32dp`) on both GooglebookOS desktop launchers and Android phones.
- **Settings Ergonomics**: Preserve the GooglebookOS wide-screen two-pane layout (live preview pinned on the left, structured settings on the right) and compact single-column layout on phones. Every interactive control must retain clear content descriptions, accessible tap targets, and clean empty/loading/disconnected states (e.g., when Notification Access is disabled or no session is active in the Inspector).

---

## Pre-Phase 1 Mandatory Checkpoint (STOP BEFORE EDITING)

Before modifying any code:
1. Read this plan in full.
2. Inspect the referenced existing files in `app/src/main/java/com/droid/mediawidget/` and `app/src/main/res/layout/widget_media_standard.xml`.
3. **STOP without editing any files.** Briefly confirm your understanding of the existing architecture, finalized decisions, UI/UX standards, single-agent rule (no subagents), and Phase 1 scope, then **wait for explicit user permission** before starting Phase 1.

---

## Phase 1: Per-Source Adapter Registry & Model Cleanup

### Deliverables
1. **Update `app/src/main/java/com/droid/mediawidget/model/MediaModels.kt`**:
   - Add `val packageAliases: List<String> = listOfNotNull(packageName.takeIf { it.isNotBlank() })` to `AudioSource`.
   - Set `AMAZON_MUSIC` `packageAliases = listOf("com.amazon.mp3", "com.amazon.music")`.
   - Add a helper `fun AudioSource.matchesPackage(pkg: String?): Boolean` used consistently across install checks, session matching, and wakeups.
   - Add `fun AudioSource.fromIdOrNull(id: String?): AudioSource?` (returning `null` instead of silently defaulting to `SPOTIFY`) so grace-period and lookup callers never misattribute empty IDs to Spotify.
2. **Create `app/src/main/java/com/droid/mediawidget/domain/adapters/`**:
   - `MediaSourceAdapter.kt`: Interface defining:
     - `val source: AudioSource`
     - `val supportsShuffleCapability: Boolean`
     - `val supportsLikeCapability: Boolean`
     - `val preferNativeSkipAction: Boolean`
     - `val wakeTimeoutMs: Long` (default `2500L`)
     - `fun detectShuffleState(controller: MediaController, compat: MediaControllerCompat?, notifActions: List<Notification.Action>, context: Context?): Boolean?`
     - `fun detectCanShuffle(controller: MediaController, compat: MediaControllerCompat?, notifActions: List<Notification.Action>, detectedState: Boolean?): Boolean`
     - `fun findShuffleCustomAction(state: PlaybackState?): PlaybackState.CustomAction?`
     - `fun findShuffleNotificationAction(notifActions: List<Notification.Action>): Notification.Action?`
     - `fun detectLikeState(controller: MediaController, notifActions: List<Notification.Action>, context: Context?): Boolean?`
     - `fun detectCanLike(controller: MediaController, notifActions: List<Notification.Action>, detectedState: Boolean?): Boolean`
     - `fun findLikeCustomAction(state: PlaybackState?): PlaybackState.CustomAction?`
     - `fun findLikeNotificationAction(notifActions: List<Notification.Action>): Notification.Action?`
     - `fun preferredRatingType(controller: MediaController): Int`
   - `GenericMediaSourceAdapter.kt`: Clean base/fallback implementation (used by Tidal, Qobuz, YouTube Music, Musicolet, and custom apps) with strict, non-colliding action matching (excluding `"bookmark"`, `"queue"`, `"playlist"`, `"chapter"`, `"dislike"`, `"thumb_down"`).
   - 6 dedicated, isolated adapters extending or composing `GenericMediaSourceAdapter`:
     - `SpotifyAdapter.kt`: `supportsShuffleCapability = true`, `supportsLikeCapability = true`; handles Spotify custom actions (`ADD_TO_COLLECTION` / `REMOVE_FROM_COLLECTION`, `TURN_SHUFFLE_ON` / `TURN_SHUFFLE_OFF`, `TOGGLE_SHUFFLE`) and `PlaybackState` / `MediaControllerCompat` shuffle mode.
     - `LibbyAdapter.kt`: `supportsShuffleCapability = false`, `supportsLikeCapability = false`, `preferNativeSkipAction = true` (15s native skip/custom action before `seekTo`).
     - `AudibleAdapter.kt`: `supportsShuffleCapability = false`, `supportsLikeCapability = false`, `preferNativeSkipAction = false` (30s `seekTo` / skip, never misidentifying "Save bookmark" as Like).
     - `YouTubeAdapter.kt`: `supportsShuffleCapability = false`, `supportsLikeCapability = true` (only when session/notification exposes thumb-up rating or like action; `RATING_THUMB_UP_DOWN`).
     - `AppleMusicAdapter.kt`: `supportsShuffleCapability = true`, `supportsLikeCapability = true` (`MediaControllerCompat.shuffleMode`, `RATING_HEART` / favorite/love custom actions).
     - `AmazonMusicAdapter.kt`: `supportsShuffleCapability = true`, `supportsLikeCapability = true`; encapsulates Amazon Music's state-labeled shuffle action semantics *strictly inside this adapter* and supports both `com.amazon.mp3` and `com.amazon.music`.
   - `MediaSourceAdapterRegistry.kt`: Resolves the adapter by `(AudioSource?, packageName?)`, returning the dedicated adapter for the 6 priority apps and `GenericMediaSourceAdapter` for all others.
3. **Add `app/src/test/java/com/droid/mediawidget/domain/adapters/MediaSourceAdapterRegistryTest.kt`**:
   - Unit tests verifying each of the 6 priority adapters independently (shuffle/like detection, Amazon Music non-leakage to Spotify/Apple Music, Audible/Libby bookmark exclusion and hidden shuffle/like, Amazon Music dual-package matching, `AudioSource.fromIdOrNull(null) == null`).

### Verification & Exit Gate
- Run `./gradlew testDebugUnitTest --tests "com.droid.mediawidget.domain.adapters.*" --tests "com.droid.mediawidget.model.*"` and full `./gradlew testDebugUnitTest`.
- **Exit Gate**: Zero compile errors, zero warnings in touched files, all tests green.
- **STOP**: Summarize verification results, confirm understanding of **Phase 2**, and wait for explicit user permission.

---

## Phase 2: Session Registry, Grace-Period Fixes & Shuffle/Like Reliability

### Deliverables
1. **Update `app/src/main/java/com/droid/mediawidget/domain/MediaPlaybackController.kt`**:
   - Add `KEY_SWITCHED_AWAY_PKG = "media_switched_away_pkg"` alongside `KEY_SWITCHED_AWAY_SOURCE`.
   - Replace `AudioSource.fromId(switchedAwayId)` with `AudioSource.fromIdOrNull(switchedAwayId)`. Only suppress broadcasts if `switchedAwaySource != null` AND (for `AudioSource.OTHER`, `switchedAwayPkg` matches `sourcePackageName`).
   - **Remove** `store.putLong(KEY_SWITCHED_AWAY_TIME, now)` from `togglePlayPause()` so play/pause never re-arms the 15-second switch suppression window.
   - Add `KEY_LAST_SHUFFLE_TOGGLE_MS` and `KEY_LAST_LIKE_TOGGLE_MS` (with a short `1500L` settle window) so optimistic shuffle/like toggles aren't immediately snapped back by a stale 300ms sync before the player updates its session.
   - Add `MediaSystemBridge.pauseAllOtherPlayingSources(exceptSource: AudioSource, exceptPackage: String?)` and call it in `setActiveSource()` and `setActiveCustomApp()` instead of only pausing `previousSource`.
   - Update `FakeMediaSystemBridge` accordingly.
2. **Update `app/src/main/java/com/droid/mediawidget/service/ActiveMediaSessionRegistry.kt`**:
   - Remove all hardcoded `isAmazonMusic` checks and global shuffle/like keyword lists; delegate `detectShuffleState`, `detectCanShuffle`, `findShuffleCustomAction`, `findShuffleNotificationAction`, `detectLikeState`, `detectCanLike`, `findLikeCustomAction`, and `findLikeNotificationAction` to `MediaSourceAdapterRegistry`.
   - Fix `AudioSource.fromId(switchedAwayId)` → `AudioSource.fromIdOrNull(switchedAwayId)` + check `KEY_SWITCHED_AWAY_PKG` when `AudioSource.OTHER`.
   - Fix `selectBestController(controllers, preferredSource, preferredPackage, inSwitchGracePeriod)` to honor `preferredPackage` when `preferredSource == AudioSource.OTHER`.
   - Fix `compatControllersByToken` lifecycle: register callbacks for `onSessionReady`, `onShuffleModeChanged`, `onMetadataChanged`, `onPlaybackStateChanged`, `onExtrasChanged`, and `onSessionDestroyed` (removing destroyed tokens from `compatControllersByToken` and pruning stale tokens during `refreshControllers()`).
   - Add a read-only `inspectActiveSession(context: Context): SessionDiagnosticSnapshot?` helper (returning active package, playback state, `ratingType`, `compatShuffleMode`, custom action IDs/names, and notification action titles) for Phase 5's Diagnostics Inspector.
3. **Update `app/src/main/java/com/droid/mediawidget/domain/AndroidMediaSystemBridge.kt`**:
   - Fix `dispatchLike()` double-dispatch bug: when using rating fallback, dispatch via `compatController.transportControls.setRating(...)` if compat session is ready, **or** `controller.transportControls.setRating(...)` as fallback—never both on the same tap.
   - Delegate `dispatchShuffle()`, `dispatchLike()`, and `dispatchSkip()` (`preferNativeSkipAction`) to `MediaSourceAdapterRegistry`.
   - Update `isSourceInstalled()` and `resolveTargetPackage()` to check `AudioSource.packageAliases` (resolving whichever of `com.amazon.mp3` or `com.amazon.music` is actually installed).
4. **Update `app/src/test/java/com/droid/mediawidget/service/ActiveMediaSessionRegistryTest.kt` and `MediaPlaybackControllerTest.kt`**:
   - Add regression tests for: empty `switchedAwayId` not suppressing Spotify; `togglePlayPause()` not re-arming switch grace period; switching between two custom apps (`AudioSource.OTHER`); pause-all-other-sessions on switch; single rating dispatch on like.

### Verification & Exit Gate
- Run `./gradlew testDebugUnitTest`.
- **Exit Gate**: Zero errors, zero warnings in touched files, all unit tests passing.
- **STOP**: Summarize verification results, confirm understanding of **Phase 3**, and wait for explicit user permission.

---

## Phase 3: One-Click Background Activation, Pause-All Switching & Service-Backed Execution

### Deliverables
1. **Update `app/src/main/java/com/droid/mediawidget/domain/AndroidMediaSystemBridge.kt`**:
   - Implement `pauseAllOtherPlayingSources(exceptSource, exceptPackage)` iterating `ActiveMediaSessionRegistry.allControllers` and sending `pause()` to every controller whose state is `STATE_PLAYING` or `STATE_BUFFERING` and does not match `(exceptSource, exceptPackage)`.
   - Replace the competing 4-signal `dispatchPlayPause()` wake path with a clean, single-signal sequential wake pipeline `wakeAndDispatch(targetSource, targetPackage, command)`:
     1. If an active `MediaController` exists, dispatch directly via `transportControls` (single command, no duplicate key event unless the session explicitly omits the action flag).
     2. Otherwise, try **Step A**: `connectMediaBrowser(pkg)` with adapter `wakeTimeoutMs` (`2500L` timeout before disconnect) → once connected, obtain `MediaController(appCtx, browser.sessionToken)` and dispatch the command (`play`, `skipToNext`, `skipToPrevious`, or `seekTo`/skip).
     3. If no `MediaBrowserService` exists or connection fails, try **Step B**: bind `androidx.media3.session.MediaSessionService` (2500ms window) → refresh controllers → dispatch command.
     4. If still no controller, try **Step C**: targeted explicit `ACTION_MEDIA_BUTTON` broadcast to the resolved package's `MediaButtonReceiver` with the actual requested `KeyEvent` (remove `KeyEvent.KEYCODE_UNKNOWN`).
     5. **Launch Fallback**: Only if Steps A, B, and C all fail (no background wake route succeeded), fall back to `launchSourceApp(targetSource, pkg)`. Never dispatch a global `AudioManager.dispatchMediaKeyEvent()` when a specific source is targeted.
   - Extend `dispatchNext()`, `dispatchPrevious()`, and `dispatchSkip()` to use `wakeAndDispatch(...)` when no active controller exists so *every* transport control works in one tap on an inactive source.
   - Keep `startSourceInBackground()` strictly background-only (used when tapping a source button to pre-warm without launching the UI or starting playback), using `2500L` `MediaBrowser` / `MediaSessionService` connection lifetime and removing `KeyEvent.KEYCODE_UNKNOWN`.
2. **Update `app/src/main/java/com/droid/mediawidget/service/MediaSessionListenerService.kt`**:
   - Observe **both** `KEY_ACTIVE_SOURCE` and `KEY_CUSTOM_PKG` in `prefsChangeListener`.
   - Expose a lightweight companion hook `schedulePostCommandSync(delayMs: Long)` that posts onto the bound service's `mainHandler` (canceling prior pending syncs to coalesce bursts) when the listener service is running.
   - Pass `preferredPackage` into `ActiveMediaSessionRegistry.selectBestController(...)`.
   - In `extractFromStatusBarNotification()`, do not blindly overwrite `ActiveMediaSessionRegistry.activeController` when `MediaSessionManager` already has an actively playing session for the preferred source.
3. **Update `app/src/main/java/com/droid/mediawidget/widget/MediaControlWidgetProvider.kt`**:
   - In `onReceive()`, route post-command `scheduleSessionSync` through `MediaSessionListenerService.schedulePostCommandSync()` when bound, and wrap fallback delayed work in `goAsync()` (always calling `pendingResult.finish()` in `finally`) so Android never kills delayed wake/sync callbacks.
4. **Update `app/src/test/java/com/droid/mediawidget/domain/AndroidMediaSystemBridgeTest.kt`**:
   - Add tests covering: single-signal wake ordering (`MediaBrowser` before `MediaButton` before `launchSourceApp`), launch fallback only when all background routes fail, `pauseAllOtherPlayingSources` pausing multiple active controllers, and wake support on `dispatchNext`/`dispatchPrevious`/`dispatchSkip`.

### Verification & Exit Gate
- Run `./gradlew testDebugUnitTest`.
- **Exit Gate**: Zero errors, zero warnings in touched files, all unit tests passing.
- **STOP**: Summarize verification results, confirm understanding of **Phase 4**, and wait for explicit user permission.

---

## Phase 4: Crisp Widget Edges, Accurate Corner Radius & Lightweight Progress Ticks

### Deliverables
1. **Fix `app/src/main/res/layout/widget_media_standard.xml`**:
   - Remove `android:background="@drawable/bg_widget_clip"` and `android:clipToOutline="true"` from both `widget_card_container` and `widget_backdrop_image` so low corner radii (`0dp`–`21dp`) are never sliced off by a hardcoded `22dp` outline.
   - Change `widget_backdrop_image` from `android:scaleType="fitXY"` to `android:scaleType="centerCrop"` (or match exact content dimensions with `fitXY` eliminated) so circular corners and border strokes are never stretched asymmetrically.
2. **Update `app/src/main/java/com/droid/mediawidget/widget/MediaControlWidgetProvider.kt` & `WidgetVisualRenderer.kt`**:
   - Add `estimateContentHeightDp(elementsToRender, settings, visibleLauncherCount, maxVisibleSourceRows)` so `targetHeightPx` matches the actual rendered `widget_content_container` height instead of the launcher's inflated `maxHeightDp`. This keeps the backdrop bitmap's aspect ratio 1:1 with the widget card on GooglebookOS and phones so corners are perfectly circular and border strokes are uniform on all 4 edges at every radius (`0dp`–`32dp`).
   - Ensure `WidgetVisualRenderer.renderWidgetBackdrop()` insets the stroke rect by `strokeWidth / 2f + 1f` and renders anti-aliased `addRoundRect` cleanly at `0dp` (crisp square corners, no clipped strokes) through `32dp`.
   - Add `MediaControlWidgetProvider.requestProgressOnlyUpdate(context: Context)` using `AppWidgetManager.partiallyUpdateAppWidget(appWidgetId, partialViews)` that updates **only** `R.id.widget_time_elapsed`, `R.id.widget_time_total`, and `R.id.widget_progress_bar` (zero bitmaps, zero `removeAllViews`/`addView`). Track a boolean flag `hasCompletedFullUpdate` so partial updates fall back to a full update if no full update has occurred yet.
3. **Update `app/src/main/java/com/droid/mediawidget/service/MediaSessionListenerService.kt`**:
   - Switch `progressTickRunnable` to call `MediaControlWidgetProvider.requestProgressOnlyUpdate(applicationContext)` instead of full `requestWidgetUpdate(...)`, eliminating full `RemoteViews` replacements every 2 seconds and stopping dropped widget taps.
4. **Update `app/src/test/java/com/droid/mediawidget/widget/WidgetVisualRendererTest.kt` and `MediaControlWidgetProviderRobolectricTest.kt`**:
   - Add tests verifying `0dp`, `12dp`, `22dp`, and `32dp` corner radius rendering without clipping, content-matched backdrop height estimation, and `requestProgressOnlyUpdate()` invoking `partiallyUpdateAppWidget` without bitmap calls.

### Verification & Exit Gate
- Run `./gradlew testDebugUnitTest`.
- **Exit Gate**: Zero errors, zero warnings in touched files, all unit & Robolectric tests passing.
- **STOP**: Summarize verification results, confirm understanding of **Phase 5**, and wait for explicit user permission.

---

## Phase 5: Streamlined Settings UI, Collapsible Sections & Active Session Inspector

### Deliverables
1. **Update `app/src/main/java/com/droid/mediawidget/ui/SettingsViewModel.kt`**:
   - Add `val sessionDiagnostics: SessionDiagnosticSnapshot? = null` to `SettingsUiState` and refresh it in `refreshFromSystem()` via `ActiveMediaSessionRegistry.inspectActiveSession(context)`.
   - Expose `refreshSessionDiagnostics()` callback/method.
2. **Restructure `app/src/main/java/com/droid/mediawidget/ui/SettingsScreen.kt` (and supporting cards)**:
   - Replace the long flat vertical stack of expanded cards with a clean **segmented category bar / tabs or collapsible accordion sections**:
     - **Sources** (`AudioSourcesCard` — priority sources, toggle visibility, reorder, installed-only filter, custom apps dropdown/drawer)
     - **Appearance** (`ThemeCustomizationCard` — theme picker dropdown/chips, corner radius slider with live preview, opacity, blurred artwork toggle, custom color presets)
     - **Layout & Controls** (`LayoutAndControlsCard` — section visibility/ordering, skip interval dropdown/chips, Shuffle & Like smart toggles with concise explanation that unsupported apps hide automatically)
     - **Diagnostics** (new collapsible **Active Session Inspector** card showing current active package, adapter name, playback state, `canShuffle`/`isShuffled`, `canLike`/`isLiked`, `ratingType`, raw `CustomAction`s, and notification actions, plus a **Refresh** and **Copy Debug Info** button using `LocalClipboardManager`)
   - Keep the **Live Widget Preview** (`LiveWidgetPreviewCard`) pinned in the left column on GooglebookOS / wide screens (`maxWidth >= 680.dp`) and collapsible/pinned cleanly at top on compact phones.
   - Keep `SettingsScreenUiTest` test tags intact (or update them cleanly in `SettingsScreenUiTest.kt`) so UI tests cover tab/section switching and the Diagnostics card.
3. **Final Regression & Hardening**:
   - Run full test suite: `./gradlew testDebugUnitTest`
   - Run Android Lint: `./gradlew lintDebug`
   - Build debug APK: `./gradlew assembleDebug`
   - Verify zero compile errors, zero warnings in modified/new files, and all 13 test suites green.

### Verification & Exit Gate
- Run `./gradlew testDebugUnitTest lintDebug assembleDebug`.
- **Exit Gate**: Zero errors, zero warnings in touched files, all unit/Robolectric/Compose UI tests passing, debug APK builds cleanly.
- **STOP**: Present final summary of all completed phases, verification results, and manual on-device test checklist (covering Spotify, Libby, Audible, YouTube, Apple Music, Amazon Music, and GooglebookOS corner radius 0dp–32dp).
