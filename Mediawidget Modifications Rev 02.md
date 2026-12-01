# MediaWidget Modification Plan — Revision 02

## Execution Profile & Antigravity Pool Rules
- **Project**: MediaWidget (`com.droid.mediawidget`, v1.32.0 / versionCode 33)
- **Plan File**: `MediaWidget_modifications_rev_02.md`
- **Execution Mode**: **Single Agent** — **NEVER spawn subagents.** Execute all file reads, edits, builds, and tests directly in the main agent loop.
- **Target Model**: **Gemini 4 Hydrogen — Medium thinking** (Google AI Pro plan).
- **Pool Efficiency Rules**:
  - Read only the files explicitly referenced in each phase (batch reads once per phase; do not sweep unrelated packages).
  - Batch independent edits within a phase before running Gradle verification once per phase gate.
  - Do not add new Gradle dependencies or perform web searches; all verified Android AppWidget API details are embedded below.
- **Start Immediately & Auto-Progress**:
  - Read this plan in full, inspect the referenced files in Phase 1, and **begin Phase 1 immediately without stopping to confirm understanding**.
  - After each phase passes its exit gate with **zero errors and zero warnings**, briefly report verification results and **automatically start the next phase** without waiting for user permission (stop only if blocked by a genuine ambiguity or unresolvable failure).

---

## 1. Current Codebase Context & Root-Cause Diagnosis

### Verified Stack & Versions (`app/build.gradle.kts`)
- **Android SDK**: `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`, Java/Kotlin JVM 17
- **Core**: `androidx.core:core-ktx:1.18.0` (includes `androidx.core.os.BundleCompat`), Jetpack Compose BOM `2026.03.01`
- **Tests**: JUnit `4.13.2`, Robolectric `4.14.1` (offline cache already configured in `app/build.gradle.kts`), `androidx.test:core:1.7.0`

### Verified Root Causes (Confirmed Against Live Screenshots)
1. **`scaleType="centerCrop"` + portrait `MIN_WIDTH` slices off top & bottom borders and bottom corners**:
   - In `app/src/main/res/layout/widget_media_standard.xml` (line 23), `widget_backdrop_image` uses `android:scaleType="centerCrop"`.
   - In `app/src/main/java/com/droid/mediawidget/widget/MediaControlWidgetProvider.kt` (lines 458–477), `effectiveWidthDp` reads only `OPTION_APPWIDGET_MIN_WIDTH` (ignoring `OPTION_APPWIDGET_SIZES` and landscape `OPTION_APPWIDGET_MAX_WIDTH`).
   - On wide landscape/desktop launchers (where actual widget width is much wider than `OPTION_APPWIDGET_MIN_WIDTH`), the rendered `backdropBitmap` has a taller/narrower aspect ratio than the actual `widget_backdrop_image` view. `centerCrop` zooms the bitmap to fill the width and **crops large strips off both the top and bottom**, erasing both horizontal borders and the bottom rounded corners (the top corners only appear rounded because the launcher's `AppWidgetHostView` masks the outer top widget boundary).
2. **Inaccurate `estimateContentHeightDp()`**:
   - Current estimates (`TRACK_INFO = 76`, `PROGRESS_BAR = 28`, `VOLUME_SLIDER = 46`, `SOURCE_LAUNCHERS = shownRows * 40 + 8`) diverge from actual XML dimensions (`widget_section_track_info.xml` is `72dp`, `widget_section_progress_bar.xml` is `~24dp`, `widget_section_volume_slider.xml` is `44dp`, and `widget_section_source_launchers.xml` uses `42dp` per row + `6dp` margin on row 2 + `34dp` pager bar when `totalRows > maxVisibleSourceRows`).
3. **No tight-fit overflow guard when expanded content nears the launcher's allocated box height**:
   - `widget_card_container` intentionally uses `layout_height="wrap_content"` so there is no dead empty space below the card when collapsed and the backdrop expands when the volume slider or extra source rows are shown. However, if expanding the volume slider or enabling multiple source rows exceeds the launcher cell height, vertical padding (`14dp` top/bottom) and 2 source rows can push the bottom border past the launcher bounds.

### Must-Not-Regress Features
- Dynamic `wrap_content` card hugging (no empty dead space at the bottom when collapsed; backdrop grows when volume controls expand or more sources are shown).
- Lightweight 2-second progress ticks via `AppWidgetManager.partiallyUpdateAppWidget()` (`requestProgressOnlyUpdate`).
- All 6 widget themes (`SYSTEM_DEFAULT`, `DYNAMIC`, `ALBUM_ART`, `GREYSCALE`, `LIQUID_GLASS`, `CUSTOM`), custom corner radii (`0dp`–`32dp`), backdrop opacity, and blurred artwork backdrop.
- Compact `4×1` tier filtering (`FormFactorLayoutResolver`), settings gear toggle, and per-source adapter behavior from Rev 01.

---

## 2. Finalized Design Decisions

- **Keep `wrap_content` on `widget_card_container`**: Preserves tight vertical hugging when collapsed and automatic backdrop expansion when the volume slider or additional source rows are shown.
- **Switch `widget_backdrop_image` from `centerCrop` to `fitXY`**: Guarantees all 4 borders and all 4 rounded corners map 1:1 to the container bounds and can never be cropped off. Pairing `fitXY` with exact launcher-matched width and accurate content height keeps corners circular and border strokes uniform.
- **Orientation- and `OPTION_APPWIDGET_SIZES`-aware width/height resolution (single `RemoteViews`)**: Read `OPTION_APPWIDGET_SIZES` via `BundleCompat.getParcelableArrayList` on API 31+ (falling back to landscape `OPTION_APPWIDGET_MAX_WIDTH` / portrait `OPTION_APPWIDGET_MIN_WIDTH`), and return a **single `RemoteViews`** (do **not** wrap in `RemoteViews(Map<SizeF, RemoteViews>)` so `partiallyUpdateAppWidget()` continues working reliably).
- **Accurate `estimateContentHeightDp()` + automatic tight-fit overflow guard**: Match real XML heights (including row gaps and source pager bar). When estimated content height exceeds the launcher's available height, tighten `widget_content_container` vertical padding from `14dp` to `8dp` via `RemoteViews.setViewPadding()` (and cap visible source rows to `1` only if content still overflows) so everything fits inside the backdrop with all 4 borders intact.
- **Density-aware border stroke**: Scale border stroke width cleanly by display density in `WidgetVisualRenderer.renderWidgetBackdrop()` with safe `strokeWidth / 2f + 1f` inset so top and bottom borders remain crisp and unclipped across high-DPI desktop and mobile screens.

---

## 3. Embedded Verified Technical Research

- **`OPTION_APPWIDGET_SIZES` & Landscape Sizing (API 31+)** — Per [Android Developers: Provide flexible widget layouts](https://developer.android.com/develop/ui/views/appwidgets/layouts), `AppWidgetManager.getAppWidgetOptions()` provides `OPTION_APPWIDGET_SIZES` (a `List<SizeF>` of exact `(widthDp, heightDp)` pairs the widget can take in portrait and landscape) on Android 12+ (API 31+), and cell width is larger in landscape than in portrait (`OPTION_APPWIDGET_MAX_WIDTH` corresponds to landscape width while `OPTION_APPWIDGET_MIN_WIDTH` corresponds to portrait width). Use `androidx.core.os.BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)` (available in `androidx.core:core-ktx:1.18.0`) to avoid API 33 `Bundle.getParcelableArrayList` deprecation warnings.
- **Why NOT `RemoteViews(Map<SizeF, RemoteViews>)`** — Per [Google Issue Tracker #375937564](https://issuetracker.google.com/issues/375937564), `AppWidgetManager.partiallyUpdateAppWidget()` fails to merge updates when the widget was populated with a size-mapped `RemoteViews(Map<SizeF, RemoteViews>)`. Returning a single `RemoteViews` sized to the active orientation's `SizeF` preserves 2-second progress ticks (`requestProgressOnlyUpdate`).
- **`RemoteViews.setViewPadding`** — Per [Android Developers: RemoteViews](https://developer.android.com/reference/android/widget/RemoteViews), `setViewPadding(int viewId, int left, int top, int right, int bottom)` (px overload) is supported since API 16 and is safe across the project's full `minSdk = 26` to `targetSdk = 36` range without API-level branching.

---

## 4. UI/UX & Code Quality Standards

- **Zero Cropped Borders**: Top, bottom, left, and right borders and all 4 rounded corners must be completely visible at every corner radius (`0dp`–`32dp`), in both collapsed and expanded volume states, and on both landscape desktop and portrait phone grids.
- **No Dead Empty Space**: Keep `widget_card_container` hugging content (`wrap_content`), expanding smoothly when volume controls or extra source rows are visible.
- **Clean Modular Helpers**: Keep dimension resolution (`resolveWidgetDimensionsDp`) and height estimation (`estimateContentHeightDp`) as pure, unit-testable `internal`/`public` companion helpers in `MediaControlWidgetProvider.kt` with zero Android launcher side effects.

---

## Phase 1: Layout, Dimension Resolution, Overflow Guard & Backdrop Polish

### Files to Inspect & Edit
1. `app/src/main/res/layout/widget_media_standard.xml`
2. `app/src/main/java/com/droid/mediawidget/widget/MediaControlWidgetProvider.kt`
3. `app/src/main/java/com/droid/mediawidget/widget/WidgetVisualRenderer.kt`

### Exact Deliverables
1. **Update `app/src/main/res/layout/widget_media_standard.xml`**:
   - On `R.id.widget_backdrop_image`, change `android:scaleType="centerCrop"` to `android:scaleType="fitXY"`.
   - Keep `widget_card_container` as `android:layout_height="wrap_content"` with `android:layout_gravity="top"` and keep `widget_backdrop_image` aligned to `@id/widget_content_container` top and bottom with no `bg_widget_clip` or `clipToOutline`.
2. **Update `app/src/main/java/com/droid/mediawidget/widget/MediaControlWidgetProvider.kt`**:
   - Import `androidx.core.os.BundleCompat`.
   - Add a companion helper:
     ```kotlin
     internal fun resolveWidgetDimensionsDp(
         context: Context,
         options: Bundle?
     ): Pair<Int, Int>
     ```
     - Determine `val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE`.
     - If `Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && options != null`, read:
       `val sizes = BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)`
       If `!sizes.isNullOrEmpty()`:
       - Pick `val chosen = if (isLandscape) sizes.maxByOrNull { it.width } else sizes.minByOrNull { it.width }`
       - Return `chosen.width.toInt().coerceAtLeast(1) to chosen.height.toInt().coerceAtLeast(1)`.
     - Fallback when `sizes` is null/empty or API < 31:
       - Read `minWidthDp`, `maxWidthDp`, `minHeightDp`, `maxHeightDp` from `options` (defaulting `<= 0` to `0`).
       - `val widthDp = if (isLandscape) (maxWidthDp.takeIf { it > 0 } ?: minWidthDp.takeIf { it > 0 } ?: 360) else (minWidthDp.takeIf { it > 0 } ?: maxWidthDp.takeIf { it > 0 } ?: 360)`
       - `val heightDp = if (isLandscape) (minHeightDp.takeIf { it > 0 } ?: maxHeightDp.takeIf { it > 0 } ?: 0) else (maxHeightDp.takeIf { it > 0 } ?: minHeightDp.takeIf { it > 0 } ?: 0)`
       - Return `widthDp to heightDp`.
   - Update `estimateContentHeightDp(...)` (preserving backward-compatible default parameters so existing tests compile unchanged):
     ```kotlin
     fun estimateContentHeightDp(
         elementsToRender: List<WidgetElement>,
         settings: WidgetSettings,
         visibleLauncherCount: Int,
         maxVisibleSourceRows: Int,
         verticalPaddingDp: Int = 14
     ): Int
     ```
     - Start with `var heightDp = verticalPaddingDp * 2`.
     - `WidgetElement.TRACK_INFO -> 72` (64dp cover art + 4dp top + 4dp bottom).
     - `WidgetElement.PROGRESS_BAR -> 24` (16dp row + 4dp top + 4dp bottom).
     - `WidgetElement.TRANSPORT_CONTROLS -> 52` (44dp play button + 4dp top + 4dp bottom).
     - `WidgetElement.VOLUME_SLIDER -> if (settings.isVolumeSliderExpanded) 44 else 0`.
     - `WidgetElement.SOURCE_LAUNCHERS`:
       - If `visibleLauncherCount <= 0` → `0`.
       - Else:
         - `val totalRows = (visibleLauncherCount + MAX_SOURCES_PER_ROW - 1) / MAX_SOURCES_PER_ROW`
         - `val shownRows = minOf(totalRows, maxVisibleSourceRows.coerceAtLeast(1))`
         - `val rowsHeight = shownRows * 42 + (shownRows - 1).coerceAtLeast(0) * 6`
         - `val pagerHeight = if (totalRows > maxVisibleSourceRows) 34 else 0`
         - Add `8 + rowsHeight + pagerHeight`.
     - Return `heightDp.coerceIn(100, 560)`.
   - Update `buildRemoteViewsForProfile(...)`:
     - Call `val (effectiveWidthDp, availableHeightDp) = resolveWidgetDimensionsDp(context, options)`.
     - Use `effectiveWidthDp` and `availableHeightDp` for `FormFactorLayoutResolver.resolveSizeTier(effectiveWidthDp, availableHeightDp)` and `var effectiveMaxSourceRows = FormFactorLayoutResolver.maxVisibleSourceRowsForHeight(availableHeightDp)`.
     - Compute `val availableCardHeightDp = if (availableHeightDp > 0) (availableHeightDp - 4).coerceAtLeast(80) else 0` (accounting for `widget_root`'s `2dp` top + `2dp` bottom padding).
     - Implement the **automatic tight-fit overflow guard**:
       - Start with `var verticalPaddingDp = 14`.
       - Compute `var contentHeightDp = estimateContentHeightDp(elementsToRender, settings, visibleLauncherItems.size, effectiveMaxSourceRows, verticalPaddingDp)`.
       - If `availableCardHeightDp > 0 && contentHeightDp > availableCardHeightDp`:
         - Set `verticalPaddingDp = 8` and recompute `contentHeightDp`.
         - If `contentHeightDp > availableCardHeightDp && effectiveMaxSourceRows > 1`:
           - Set `effectiveMaxSourceRows = 1` and recompute `contentHeightDp`.
     - Apply container padding explicitly via `views.setViewPadding(R.id.widget_content_container, horizontalPadPx, verticalPadPx, horizontalPadPx, verticalPadPx)` where `horizontalPadPx = (14 * density).toInt()` and `verticalPadPx = (verticalPaddingDp * density).toInt()`.
     - Use `effectiveMaxSourceRows` when slicing `visibleRows` and computing `maxPage` / pager visibility in the `WidgetElement.SOURCE_LAUNCHERS` branch.
     - Compute backdrop bitmap dimensions from inner card width (`(effectiveWidthDp - 4).coerceAtLeast(200)`) and `contentHeightDp`:
       - `val targetWidthPx = ((effectiveWidthDp - 4).coerceAtLeast(200) * density).toInt().coerceIn(240, 1600)`
       - `val targetHeightPx = (contentHeightDp * density).toInt().coerceIn(140, 1600)`
3. **Update `app/src/main/java/com/droid/mediawidget/widget/WidgetVisualRenderer.kt`**:
   - In `renderWidgetBackdrop(...)` (lines 501–502):
     - Scale `borderStrokeWidth` by display density so top and bottom borders stay clearly visible on high-DPI desktop and mobile screens:
       ```kotlin
       val densityScale = context?.resources?.displayMetrics?.density ?: 2f
       val borderStrokeWidth = if (
           theme == WidgetTheme.LIQUID_GLASS ||
           theme == WidgetTheme.DYNAMIC ||
           theme == WidgetTheme.ALBUM_ART
       ) {
           (1.4f * densityScale).coerceIn(2.5f, 4.5f)
       } else {
           (1.15f * densityScale).coerceIn(2.0f, 3.6f)
       }
       val inset = borderStrokeWidth / 2f + 1f
       ```

### Verification & Exit Gate
- Run `./gradlew compileDebugKotlin compileDebugUnitTestKotlin`.
- **Exit Gate**: Zero compile errors and zero Kotlin compiler warnings in touched files. Automatically proceed to Phase 2 once clean.

---

## Phase 2: Regression Tests, Full Verification & Build Check

### Files to Inspect & Edit
1. `app/src/test/java/com/droid/mediawidget/widget/MediaControlWidgetProviderRobolectricTest.kt`
2. `app/src/test/java/com/droid/mediawidget/widget/WidgetVisualRendererTest.kt`

### Exact Deliverables
1. **Update `app/src/test/java/com/droid/mediawidget/widget/MediaControlWidgetProviderRobolectricTest.kt`**:
   - Update `widgetBackdrop_hasNoHardcodedClipToOutlineAndUsesCenterCrop()` → rename to `widgetBackdrop_hasNoHardcodedClipToOutlineAndUsesFitXY()` and assert `ImageView.ScaleType.FIT_XY` on `R.id.widget_backdrop_image`.
   - Add unit/Robolectric tests:
     - `resolveWidgetDimensionsDp_prefersLandscapeSizeFromOptionAppWidgetSizesAndFallback()`:
       - Verify when `OPTION_APPWIDGET_SIZES` contains portrait (`SizeF(320f, 260f)`) and landscape (`SizeF(520f, 280f)`), landscape configuration selects `(520, 280)` and portrait selects `(320, 260)`.
       - Verify when `OPTION_APPWIDGET_SIZES` is absent, landscape falls back to `OPTION_APPWIDGET_MAX_WIDTH` and portrait falls back to `OPTION_APPWIDGET_MIN_WIDTH`.
     - `estimateContentHeightDp_accountsForExpandedVolumeRowGapsAndPager()`:
       - Verify expanded volume adds `44dp`, 2 source rows add `48dp` (`42dp` row + `6dp` margin) over 1 row, and >2 source rows add `34dp` for the pager bar.
     - `tightFitOverflowGuard_reducesVerticalPaddingAndCapsSourceRowsWhenHeightIsTight()`:
       - Build RemoteViews with expanded volume slider + 8 visible sources inside a tight height (`minHeight = 250`, `maxHeight = 250`) and verify `widget_content_container.paddingTop` tightens to `< 14dp` (specifically `8dp` in px) and `widget_sources_row_2_container` is `View.GONE` when needed to stay inside bounds.
2. **Update `app/src/test/java/com/droid/mediawidget/widget/WidgetVisualRendererTest.kt`**:
   - Add `renderWidgetBackdrop_drawsVisibleBorderOnAllFourEdges()`:
     - Render backdrops at landscape desktop dimensions (`widthPx = 960`, `heightPx = 450`) across `WidgetTheme.SYSTEM_DEFAULT`, `WidgetTheme.LIQUID_GLASS`, and `WidgetTheme.DYNAMIC` at corner radii `0`, `22`, and `32`.
     - Scan a small band (`0..8px`) inward from all 4 midpoints—top `(w/2, y)`, bottom `(w/2, h - 1 - y)`, left `(x, h/2)`, right `(w - 1 - x)`—and assert non-zero alpha border pixels exist on **all 4 sides** (confirming neither top nor bottom border is clipped or transparent).

### Verification & Exit Gate
- Run full test suite and lint/build checks:
  - `./gradlew testDebugUnitTest`
  - `./gradlew assembleDebug`
- **Exit Gate**: Zero compile errors, zero warnings in touched files, **100% of unit and Robolectric tests passing**, and `assembleDebug` succeeds cleanly. Report concise verification results to the user.
