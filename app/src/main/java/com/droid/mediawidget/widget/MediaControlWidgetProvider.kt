package com.droid.mediawidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.net.toUri
import androidx.core.os.BundleCompat
import com.droid.mediawidget.MainActivity
import com.droid.mediawidget.R
import com.droid.mediawidget.data.SharedPreferencesStore
import com.droid.mediawidget.data.WidgetSettingsRepository
import com.droid.mediawidget.domain.AndroidMediaSystemBridge
import com.droid.mediawidget.domain.MediaPlaybackController
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.DeviceFormFactorProfile
import com.droid.mediawidget.model.MediaTrackState
import com.droid.mediawidget.model.WidgetElement
import com.droid.mediawidget.model.WidgetSettings
import com.droid.mediawidget.service.SystemVolumeObserver

class MediaControlWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        SystemVolumeObserver.register(context)
        com.droid.mediawidget.service.ActiveMediaSessionRegistry.syncFromActiveSessions(context)
        updateAllWidgets(context, appWidgetManager, appWidgetIds)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        SystemVolumeObserver.register(context)
        com.droid.mediawidget.service.ActiveMediaSessionRegistry.syncFromActiveSessions(context)
        val store = SharedPreferencesStore(context)
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(AndroidMediaSystemBridge(context), store)
        val remoteViews = buildResponsiveRemoteViews(
            context = context,
            options = newOptions,
            settings = settingsRepo.settingsState.value,
            mediaState = playbackController.mediaState.value
        )
        appWidgetManager.updateAppWidget(appWidgetId, remoteViews)
        hasCompletedFullUpdate = true
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        runCatching { SystemVolumeObserver.register(context) }
        val action = intent.action ?: return
        val store = SharedPreferencesStore(context)
        val playbackController = MediaPlaybackController(AndroidMediaSystemBridge(context), store)

        // Process source selection immediately, populate live session data, and refresh widget
        if (action == ACTION_SET_ACTIVE_SOURCE) {
            val sourceId = intent.getStringExtra(EXTRA_SOURCE_ID)
            val customPkg = intent.getStringExtra(EXTRA_CUSTOM_PACKAGE)?.takeIf { it.isNotBlank() }
            val customName = intent.getStringExtra(EXTRA_CUSTOM_NAME)?.takeIf { it.isNotBlank() }
            val source = AudioSource.fromId(sourceId)
            runCatching {
                com.droid.mediawidget.service.ActiveMediaSessionRegistry.refreshControllers(context)
            }
            if (source == AudioSource.OTHER && customPkg != null) {
                val resolvedName = customName
                    ?: com.droid.mediawidget.domain.InstalledMediaAppScanner.resolveAppLabel(context, customPkg)
                playbackController.setActiveCustomApp(customPkg, resolvedName)
                runCatching {
                    val controller = com.droid.mediawidget.service.ActiveMediaSessionRegistry.getControllerForSource(
                        AudioSource.OTHER,
                        customPkg
                    )
                    if (controller != null) {
                        com.droid.mediawidget.service.ActiveMediaSessionRegistry.activeController = controller
                        com.droid.mediawidget.service.ActiveMediaSessionRegistry.extractAndPersistControllerState(context, controller)
                    } else {
                        com.droid.mediawidget.service.ActiveMediaSessionRegistry.activeController = null
                        scheduleSessionSync(context)
                    }
                }
            } else {
                playbackController.setActiveSource(source)
                runCatching {
                    val controller = com.droid.mediawidget.service.ActiveMediaSessionRegistry.getControllerForSource(source)
                    if (controller != null) {
                        com.droid.mediawidget.service.ActiveMediaSessionRegistry.activeController = controller
                        com.droid.mediawidget.service.ActiveMediaSessionRegistry.extractAndPersistControllerState(context, controller)
                    } else {
                        com.droid.mediawidget.service.ActiveMediaSessionRegistry.activeController = null
                        scheduleSessionSync(context)
                    }
                }
            }
            requestWidgetUpdate(context)
            return
        }

        if (action == ACTION_VOLUME_UP || action == ACTION_VOLUME_DOWN ||
            action == ACTION_TOGGLE_MUTE || action == ACTION_VOLUME_CHANGED
        ) {
            when (action) {
                ACTION_VOLUME_UP -> playbackController.adjustVolume(1)
                ACTION_VOLUME_DOWN -> playbackController.adjustVolume(-1)
                ACTION_TOGGLE_MUTE -> playbackController.toggleMute()
                ACTION_VOLUME_CHANGED -> playbackController.syncSystemAudioState()
            }
            requestWidgetUpdate(context)
            return
        }

        runCatching { com.droid.mediawidget.service.ActiveMediaSessionRegistry.refreshControllers(context) }

        var shouldUpdateWidgets = true
        when (action) {
            ACTION_NO_OP -> shouldUpdateWidgets = false
            ACTION_PLAY_PAUSE -> {
                playbackController.togglePlayPause()
                scheduleSessionSync(context)
            }
            ACTION_NEXT -> {
                playbackController.skipNext()
                scheduleSessionSync(context)
            }
            ACTION_PREVIOUS -> {
                playbackController.skipPrevious()
                scheduleSessionSync(context)
            }
            ACTION_REWIND_30 -> {
                playbackController.rewind30Seconds()
                scheduleSessionSync(context)
            }
            ACTION_FAST_FORWARD_30 -> {
                playbackController.fastForward30Seconds()
                scheduleSessionSync(context)
            }
            ACTION_SHUFFLE -> {
                playbackController.toggleShuffle()
                scheduleSessionSync(context)
            }
            ACTION_LIKE -> {
                playbackController.toggleLike()
                scheduleSessionSync(context)
            }
            ACTION_TOGGLE_VOLUME_SLIDER -> {
                val repo = WidgetSettingsRepository(SharedPreferencesStore(context))
                repo.toggleVolumeSliderExpanded()
            }
            ACTION_SOURCE_PAGE_UP,
            ACTION_SOURCE_PAGE_DOWN -> {
                val repo = WidgetSettingsRepository(SharedPreferencesStore(context))
                val visibleCount = resolveVisibleLauncherItems(context, repo.settingsState.value).size
                val totalRows = (visibleCount + MAX_SOURCES_PER_ROW - 1) / MAX_SOURCES_PER_ROW
                val delta = if (action == ACTION_SOURCE_PAGE_UP) -1 else 1
                repo.stepSourceRowPage(delta, totalRows, MAX_VISIBLE_SOURCE_ROWS)
            }
            ACTION_CYCLE_SLEEP_TIMER -> {
                com.droid.mediawidget.service.SleepTimerManager.cyclePreset(context, store)
            }
            ACTION_SLEEP_TIMER_EXPIRED -> {
                com.droid.mediawidget.service.SleepTimerManager.handleExpired(context, store, playbackController)
            }
            ACTION_OPEN_AUDIO_OUTPUT -> {
                AndroidMediaSystemBridge.openAudioOutputSwitcher(context)
                shouldUpdateWidgets = false
            }
            ACTION_REFRESH_WIDGET,
            Intent.ACTION_CONFIGURATION_CHANGED -> {
                com.droid.mediawidget.service.ActiveMediaSessionRegistry.syncFromActiveSessions(context)
                playbackController.syncSystemAudioState()
            }
            ACTION_ANDROID_META_CHANGED,
            ACTION_ANDROID_PLAYSTATE_CHANGED,
            ACTION_SPOTIFY_META_CHANGED,
            ACTION_SPOTIFY_PLAYSTATE_CHANGED -> applyExternalMediaBroadcast(context, intent)
            else -> shouldUpdateWidgets = false
        }

        if (shouldUpdateWidgets) {
            requestWidgetUpdate(context)
        }
    }

    private fun scheduleSessionSync(context: Context) {
        if (com.droid.mediawidget.service.MediaSessionListenerService.schedulePostCommandSync(300L)) {
            return
        }
        val appCtx = context.applicationContext
        val pendingResult = runCatching { goAsync() }.getOrNull()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            try {
                runCatching {
                    com.droid.mediawidget.service.ActiveMediaSessionRegistry.syncFromActiveSessions(appCtx)
                    requestWidgetUpdate(appCtx)
                }
            } finally {
                runCatching { pendingResult?.finish() }
            }
        }, 300L)
    }

    companion object {
        const val ACTION_NO_OP = "com.droid.mediawidget.action.NO_OP"
        const val ACTION_PLAY_PAUSE = "com.droid.mediawidget.action.PLAY_PAUSE"
        const val ACTION_NEXT = "com.droid.mediawidget.action.NEXT"
        const val ACTION_PREVIOUS = "com.droid.mediawidget.action.PREVIOUS"
        const val ACTION_REWIND_30 = "com.droid.mediawidget.action.REWIND_30"
        const val ACTION_FAST_FORWARD_30 = "com.droid.mediawidget.action.FAST_FORWARD_30"
        const val ACTION_SHUFFLE = "com.droid.mediawidget.action.SHUFFLE"
        const val ACTION_LIKE = "com.droid.mediawidget.action.LIKE"
        const val ACTION_VOLUME_UP = "com.droid.mediawidget.action.VOLUME_UP"
        const val ACTION_VOLUME_DOWN = "com.droid.mediawidget.action.VOLUME_DOWN"
        const val ACTION_TOGGLE_MUTE = "com.droid.mediawidget.action.TOGGLE_MUTE"
        const val ACTION_TOGGLE_VOLUME_SLIDER = "com.droid.mediawidget.action.TOGGLE_VOLUME_SLIDER"
        const val ACTION_SOURCE_PAGE_UP = "com.droid.mediawidget.action.SOURCE_PAGE_UP"
        const val ACTION_SOURCE_PAGE_DOWN = "com.droid.mediawidget.action.SOURCE_PAGE_DOWN"
        const val ACTION_CYCLE_SLEEP_TIMER = "com.droid.mediawidget.action.CYCLE_SLEEP_TIMER"
        const val ACTION_SLEEP_TIMER_EXPIRED = "com.droid.mediawidget.action.SLEEP_TIMER_EXPIRED"
        const val ACTION_OPEN_AUDIO_OUTPUT = "com.droid.mediawidget.action.OPEN_AUDIO_OUTPUT"
        const val ACTION_SET_ACTIVE_SOURCE = "com.droid.mediawidget.action.SET_ACTIVE_SOURCE"
        const val ACTION_REFRESH_WIDGET = "com.droid.mediawidget.action.REFRESH_WIDGET"
        const val EXTRA_SOURCE_ID = "extra_source_id"
        const val EXTRA_CUSTOM_PACKAGE = "extra_custom_package"
        const val EXTRA_CUSTOM_NAME = "extra_custom_name"
        const val MAX_SOURCES_PER_ROW = 4
        const val MAX_VISIBLE_SOURCE_ROWS = 2

        fun resolveVisibleLauncherItems(
            context: Context,
            settings: WidgetSettings
        ): List<com.droid.mediawidget.model.SourceLauncherItem> {
            val builtIns = settings.visibleSourcesOrder
                .filter { source ->
                    !settings.showInstalledSourcesOnly || AndroidMediaSystemBridge.isSourceInstalled(context, source)
                }
                .map { com.droid.mediawidget.model.SourceLauncherItem.fromBuiltIn(it) }
            val customItems = settings.customAppPackages
                .filter { pkg ->
                    !settings.showInstalledSourcesOnly ||
                        AndroidMediaSystemBridge.isSourceInstalled(context, AudioSource.OTHER, pkg)
                }
                .map { pkg ->
                    com.droid.mediawidget.model.SourceLauncherItem.fromCustomApp(
                        packageName = pkg,
                        displayName = com.droid.mediawidget.domain.InstalledMediaAppScanner.resolveAppLabel(context, pkg)
                    )
                }
            return builtIns + customItems
        }

        const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        const val ACTION_ANDROID_META_CHANGED = "com.android.music.metachanged"
        const val ACTION_ANDROID_PLAYSTATE_CHANGED = "com.android.music.playstatechanged"
        const val ACTION_SPOTIFY_META_CHANGED = "com.spotify.music.metadatachanged"
        const val ACTION_SPOTIFY_PLAYSTATE_CHANGED = "com.spotify.music.playbackstatechanged"


        fun currentSystemVolume(context: Context): Int =
            AndroidMediaSystemBridge(context).getCurrentMusicVolume()

        private fun Intent.numberExtra(vararg keys: String): Long? {
            val bundle = extras ?: return null
            for (key in keys) {
                if (bundle.containsKey(key)) {
                    @Suppress("DEPRECATION")
                    val value = bundle.get(key)
                    if (value is Number) return value.toLong()
                }
            }
            return null
        }

        /**
         * Applies track info broadcast by a player (Spotify "Device Broadcast Status", legacy
         * `com.android.music.*`). Numeric extras arrive as Int or Long depending on the app.
         */
        fun applyExternalMediaBroadcast(context: Context, intent: Intent) {
            val action = intent.action ?: return
            val playing = listOf("playing", "playstate")
                .firstOrNull { intent.hasExtra(it) }
                ?.let { intent.getBooleanExtra(it, false) }
            val pkg = intent.`package`
            val appName = if (!pkg.isNullOrBlank()) {
                try {
                    val pm = context.packageManager
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    pm.getApplicationLabel(appInfo).toString()
                } catch (_: Exception) {
                    null
                }
            } else null
            MediaPlaybackController(AndroidMediaSystemBridge(context), SharedPreferencesStore(context))
                .onExternalMediaBroadcast(
                    title = intent.getStringExtra("track") ?: intent.getStringExtra("title"),
                    artist = intent.getStringExtra("artist") ?: intent.getStringExtra("author"),
                    album = intent.getStringExtra("album"),
                    durationMs = intent.numberExtra("length", "duration")?.takeIf { it > 0L },
                    positionMs = intent.numberExtra("playbackPosition", "position")?.takeIf { it >= 0L },
                    isPlaying = playing,
                    source = AudioSource.fromPackageName(pkg ?: action),
                    sourcePackageName = pkg,
                    customDisplayName = appName
                )
        }

        @Volatile
        internal var hasCompletedFullUpdate: Boolean = false

        fun requestWidgetUpdate(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, MediaControlWidgetProvider::class.java)
            val ids = appWidgetManager.getAppWidgetIds(componentName)
            if (ids.isNotEmpty()) {
                runCatching { updateAllWidgets(context, appWidgetManager, ids) }
            }
        }

        /**
         * Lightweight progress-tick update using [AppWidgetManager.partiallyUpdateAppWidget].
         * Updates ONLY elapsed/total timestamps and the progress bar (zero bitmaps, zero view tree
         * replacements) so 2-second playback ticks never drop launcher taps or retain extra bitmaps
         * in `system_server`. Falls back to a full update if no full update has completed yet.
         */
        fun requestProgressOnlyUpdate(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, MediaControlWidgetProvider::class.java)
            val ids = appWidgetManager.getAppWidgetIds(componentName)
            if (ids.isEmpty()) return
            if (!hasCompletedFullUpdate) {
                requestWidgetUpdate(context)
                return
            }
            runCatching {
                val store = SharedPreferencesStore(context)
                val mediaState = MediaPlaybackController(AndroidMediaSystemBridge(context), store).mediaState.value
                val partialViews = buildProgressOnlyRemoteViews(context, mediaState)
                for (appWidgetId in ids) {
                    appWidgetManager.partiallyUpdateAppWidget(appWidgetId, partialViews)
                }
            }
        }

        internal fun buildProgressOnlyRemoteViews(
            context: Context,
            mediaState: MediaTrackState
        ): RemoteViews {
            val partialViews = RemoteViews(context.packageName, R.layout.widget_media_standard)
            partialViews.setTextViewText(R.id.widget_time_elapsed, mediaState.formattedPosition)
            partialViews.setTextViewText(R.id.widget_time_total, mediaState.formattedDuration)
            partialViews.setProgressBar(R.id.widget_progress_bar, 100, mediaState.progressPercent, false)
            return partialViews
        }

        internal fun resolveWidgetDimensionsDp(
            context: Context,
            options: Bundle?
        ): Pair<Int, Int> {
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && options != null) {
                val sizes = BundleCompat.getParcelableArrayList(
                    options,
                    AppWidgetManager.OPTION_APPWIDGET_SIZES,
                    SizeF::class.java
                )
                if (!sizes.isNullOrEmpty()) {
                    val chosen = if (isLandscape) {
                        sizes.maxByOrNull { it.width }
                    } else {
                        sizes.minByOrNull { it.width }
                    }
                    if (chosen != null) {
                        return chosen.width.toInt().coerceAtLeast(1) to chosen.height.toInt().coerceAtLeast(1)
                    }
                }
            }
            val minWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)?.takeIf { it > 0 } ?: 0
            val maxWidthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)?.takeIf { it > 0 } ?: 0
            val minHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)?.takeIf { it > 0 } ?: 0
            val maxHeightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)?.takeIf { it > 0 } ?: 0

            val widthDp = if (isLandscape) {
                maxWidthDp.takeIf { it > 0 } ?: minWidthDp.takeIf { it > 0 } ?: 360
            } else {
                minWidthDp.takeIf { it > 0 } ?: maxWidthDp.takeIf { it > 0 } ?: 360
            }
            val heightDp = if (isLandscape) {
                minHeightDp.takeIf { it > 0 } ?: maxHeightDp.takeIf { it > 0 } ?: 0
            } else {
                maxHeightDp.takeIf { it > 0 } ?: minHeightDp.takeIf { it > 0 } ?: 0
            }
            return widthDp to heightDp
        }

        fun estimateContentHeightDp(
            elementsToRender: List<WidgetElement>,
            settings: WidgetSettings,
            visibleLauncherCount: Int,
            maxVisibleSourceRows: Int,
            verticalPaddingDp: Int = 14
        ): Int {
            var heightDp = verticalPaddingDp * 2
            for (element in elementsToRender) {
                heightDp += when (element) {
                    WidgetElement.TRACK_INFO -> 72
                    WidgetElement.PROGRESS_BAR -> 24
                    WidgetElement.TRANSPORT_CONTROLS -> 52
                    WidgetElement.VOLUME_SLIDER -> if (settings.isVolumeSliderExpanded) 44 else 0
                    WidgetElement.SOURCE_LAUNCHERS -> {
                        if (visibleLauncherCount <= 0) {
                            0
                        } else {
                            val totalRows = (visibleLauncherCount + MAX_SOURCES_PER_ROW - 1) / MAX_SOURCES_PER_ROW
                            val shownRows = minOf(totalRows, maxVisibleSourceRows.coerceAtLeast(1))
                            val rowsHeight = shownRows * 42 + (shownRows - 1).coerceAtLeast(0) * 6
                            val pagerHeight = if (totalRows > maxVisibleSourceRows) 34 else 0
                            8 + rowsHeight + pagerHeight
                        }
                    }
                }
            }
            return heightDp.coerceIn(100, 560)
        }

        fun updateAllWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val store = SharedPreferencesStore(context)
            val settingsRepo = WidgetSettingsRepository(store)
            val bridge = AndroidMediaSystemBridge(context)
            val playbackController = MediaPlaybackController(bridge, store)
            playbackController.syncSystemAudioState()
            val settings = settingsRepo.settingsState.value
            val mediaState = playbackController.mediaState.value

            for (appWidgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
                val views = buildResponsiveRemoteViews(
                    context = context,
                    options = options,
                    settings = settings,
                    mediaState = mediaState
                )
                appWidgetManager.updateAppWidget(appWidgetId, views)
            }
            if (appWidgetIds.isNotEmpty()) {
                hasCompletedFullUpdate = true
            }
        }

        fun buildResponsiveRemoteViews(
            context: Context,
            options: Bundle?,
            settings: WidgetSettings,
            mediaState: MediaTrackState
        ): RemoteViews {
            return buildRemoteViewsForProfile(
                context = context,
                profile = DeviceFormFactorProfile.UNIVERSAL,
                settings = settings,
                mediaState = mediaState,
                options = options
            )
        }

        fun buildRemoteViewsForProfile(
            context: Context,
            profile: DeviceFormFactorProfile = DeviceFormFactorProfile.UNIVERSAL,
            settings: WidgetSettings,
            mediaState: MediaTrackState,
            options: Bundle? = null
        ): RemoteViews {
            val layoutId = R.layout.widget_media_standard
            val views = RemoteViews(context.packageName, layoutId)
            val isSystemDark = (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

            // 0. Consume taps on widget root/backdrop to prevent launcher from opening settings or reconfigure
            val noOpPendingIntent = buildBroadcastPendingIntent(context, ACTION_NO_OP, 999)
            views.setOnClickPendingIntent(R.id.widget_root, noOpPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_backdrop_image, noOpPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_content_container, noOpPendingIntent)

            // Scalable dimensions & adaptive size tier
            val density = context.resources.displayMetrics.density
            val (effectiveWidthDp, availableHeightDp) = resolveWidgetDimensionsDp(context, options)
            val sizeTier = FormFactorLayoutResolver.resolveSizeTier(effectiveWidthDp, availableHeightDp)
            var effectiveMaxSourceRows = FormFactorLayoutResolver.maxVisibleSourceRowsForHeight(availableHeightDp)
            val elementsToRender = FormFactorLayoutResolver.filterElementsForTier(
                elements = settings.visibleElementOrder,
                tier = sizeTier
            )
            val visibleLauncherItems = resolveVisibleLauncherItems(context, settings)
            val availableCardHeightDp = if (availableHeightDp > 0) (availableHeightDp - 4).coerceAtLeast(80) else 0

            // Automatic tight-fit overflow guard
            var verticalPaddingDp = 14
            var contentHeightDp = estimateContentHeightDp(
                elementsToRender = elementsToRender,
                settings = settings,
                visibleLauncherCount = visibleLauncherItems.size,
                maxVisibleSourceRows = effectiveMaxSourceRows,
                verticalPaddingDp = verticalPaddingDp
            )
            if (availableCardHeightDp > 0 && contentHeightDp > availableCardHeightDp) {
                verticalPaddingDp = 8
                contentHeightDp = estimateContentHeightDp(
                    elementsToRender = elementsToRender,
                    settings = settings,
                    visibleLauncherCount = visibleLauncherItems.size,
                    maxVisibleSourceRows = effectiveMaxSourceRows,
                    verticalPaddingDp = verticalPaddingDp
                )
                if (contentHeightDp > availableCardHeightDp && effectiveMaxSourceRows > 1) {
                    effectiveMaxSourceRows = 1
                    contentHeightDp = estimateContentHeightDp(
                        elementsToRender = elementsToRender,
                        settings = settings,
                        visibleLauncherCount = visibleLauncherItems.size,
                        maxVisibleSourceRows = effectiveMaxSourceRows,
                        verticalPaddingDp = verticalPaddingDp
                    )
                }
            }

            val horizontalPadPx = (14 * density).toInt()
            val verticalPadPx = (verticalPaddingDp * density).toInt()
            views.setViewPadding(
                R.id.widget_content_container,
                horizontalPadPx,
                verticalPadPx,
                horizontalPadPx,
                verticalPadPx
            )

            val targetWidthPx = ((effectiveWidthDp - 4).coerceAtLeast(200) * density).toInt().coerceIn(240, 1600)
            val targetHeightPx = (contentHeightDp * density).toInt().coerceIn(140, 1600)

            val liveArtwork = com.droid.mediawidget.data.LiveMediaArtworkCache.getArtwork(context, mediaState.activeSource)

            // 1. Render bespoke theme backdrop bitmap
            val backdropBitmap = WidgetVisualRenderer.renderWidgetBackdrop(
                widthPx = targetWidthPx,
                heightPx = targetHeightPx,
                theme = settings.theme,
                activeSource = mediaState.activeSource,
                isSystemDark = isSystemDark,
                context = context,
                customColors = settings.customColors,
                liveArtwork = liveArtwork,
                cornerRadiusDp = settings.cornerRadiusDp,
                backdropOpacityPercent = settings.backdropOpacityPercent,
                useBlurredArtworkBackdrop = settings.useBlurredArtworkBackdrop
            )
            views.setImageViewBitmap(R.id.widget_backdrop_image, backdropBitmap)

            // 2. Build and add widget sections in the user's configured order
            views.removeAllViews(R.id.widget_content_container)

            val textColors = WidgetVisualRenderer.resolveTextColors(
                theme = settings.theme,
                activeSource = mediaState.activeSource,
                isSystemDark = isSystemDark,
                context = context,
                customColors = settings.customColors,
                liveArtwork = liveArtwork,
                useBlurredArtworkBackdrop = settings.useBlurredArtworkBackdrop
            )
            val useLightPills = !isSystemDark &&
                !(settings.useBlurredArtworkBackdrop && liveArtwork != null) && (
                settings.theme == com.droid.mediawidget.model.WidgetTheme.SYSTEM_DEFAULT ||
                    settings.theme == com.droid.mediawidget.model.WidgetTheme.DYNAMIC
                )
            val pillBgRes = if (useLightPills) R.drawable.bg_pill_glass_light else R.drawable.bg_pill_glass
            val pillSelectedBgRes = if (useLightPills) R.drawable.bg_pill_glass_selected_light else R.drawable.bg_pill_glass_selected
            val playBgRes = if (useLightPills) R.drawable.bg_play_button_accent_light else R.drawable.bg_play_button_accent
            val coverArtBitmap = WidgetVisualRenderer.renderCoverArt(
                sizePx = 212,
                trackState = mediaState,
                theme = settings.theme,
                liveArtwork = liveArtwork,
                context = context
            )
            val volumeBarBitmap = WidgetVisualRenderer.renderVolumeSlider(
                widthPx = 480,
                heightPx = 53,
                volumePercent = mediaState.volumePercent,
                theme = settings.theme,
                activeSource = mediaState.activeSource,
                isSystemDark = isSystemDark,
                context = context,
                showThumb = false,
                customColors = settings.customColors,
                liveArtwork = liveArtwork
            )

            val sleepTimerLabel = com.droid.mediawidget.service.SleepTimerManager.formatRemainingLabel(
                com.droid.mediawidget.service.SleepTimerManager.getRemainingMs(SharedPreferencesStore(context))
            )

            elementsToRender.forEach { element ->
                val sectionViews = when (element) {
                    WidgetElement.TRACK_INFO -> {
                        val sec = RemoteViews(context.packageName, R.layout.widget_section_track_info)
                        sec.setImageViewBitmap(R.id.widget_cover_art, coverArtBitmap)
                        sec.setOnClickPendingIntent(
                            R.id.widget_cover_art,
                            buildLaunchSourcePendingIntent(context, mediaState.activeSource, mediaState.customPackageName, 250)
                        )
                        val statusLabel = if (mediaState.isPlaying) "NOW PLAYING" else "PAUSED"
                        val badgeSourceTitle = (mediaState.customDisplayName ?: mediaState.activeSource.displayName).uppercase()
                        sec.setTextViewText(R.id.widget_active_source_badge, "$badgeSourceTitle • $statusLabel")
                        sec.setTextColor(R.id.widget_active_source_badge, textColors.badgeColor)
                        if (sleepTimerLabel != null) {
                            sec.setViewVisibility(R.id.widget_sleep_timer_badge, View.VISIBLE)
                            sec.setTextViewText(R.id.widget_sleep_timer_badge, "⏱ $sleepTimerLabel")
                            sec.setTextColor(R.id.widget_sleep_timer_badge, textColors.accentColor)
                            sec.setInt(R.id.widget_sleep_timer_badge, "setBackgroundResource", pillBgRes)
                            sec.setOnClickPendingIntent(
                                R.id.widget_sleep_timer_badge,
                                buildBroadcastPendingIntent(context, ACTION_CYCLE_SLEEP_TIMER, 112)
                            )
                        } else {
                            sec.setViewVisibility(R.id.widget_sleep_timer_badge, View.GONE)
                        }
                        val isSourceInstalled = AndroidMediaSystemBridge.isSourceInstalled(
                            context,
                            mediaState.activeSource,
                            mediaState.customPackageName
                        )
                        sec.setTextViewText(R.id.widget_track_title, mediaState.displayTitle(isSourceInstalled))
                        sec.setTextColor(R.id.widget_track_title, textColors.primaryTextColor)
                        sec.setTextViewText(R.id.widget_track_artist, mediaState.artist)
                        sec.setTextColor(R.id.widget_track_artist, textColors.secondaryTextColor)
                        if (mediaState.activeSource == AudioSource.YOUTUBE || mediaState.activeSource == AudioSource.OTHER) {
                            sec.setViewVisibility(R.id.widget_track_album, View.GONE)
                        } else {
                            sec.setViewVisibility(R.id.widget_track_album, View.VISIBLE)
                            sec.setTextViewText(R.id.widget_track_album, mediaState.album)
                            sec.setTextColor(R.id.widget_track_album, textColors.tertiaryTextColor)
                        }
                        sec.setViewVisibility(
                            R.id.widget_settings_spacer,
                            if (settings.showSettingsButton) View.VISIBLE else View.GONE
                        )
                        sec
                    }
                    WidgetElement.PROGRESS_BAR -> {
                        val sec = RemoteViews(context.packageName, R.layout.widget_section_progress_bar)
                        sec.setTextViewText(R.id.widget_time_elapsed, mediaState.formattedPosition)
                        sec.setTextColor(R.id.widget_time_elapsed, textColors.secondaryTextColor)
                        sec.setTextViewText(R.id.widget_time_total, mediaState.formattedDuration)
                        sec.setTextColor(R.id.widget_time_total, textColors.secondaryTextColor)
                        sec.setProgressBar(R.id.widget_progress_bar, 100, mediaState.progressPercent, false)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            sec.setColorStateList(
                                R.id.widget_progress_bar,
                                "setProgressTintList",
                                android.content.res.ColorStateList.valueOf(textColors.accentColor)
                            )
                        }
                        sec
                    }
                    WidgetElement.TRANSPORT_CONTROLS -> {
                        val sec = RemoteViews(context.packageName, R.layout.widget_section_transport_controls)
                        sec.setImageViewResource(
                            R.id.btn_play_pause,
                            if (mediaState.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
                        )
                        val skipSeconds = settings.effectiveSkipSeconds(mediaState.activeSource)
                        val (rewindIconRes, forwardIconRes) = when (skipSeconds) {
                            10 -> R.drawable.ic_replay_10 to R.drawable.ic_forward_10
                            15 -> R.drawable.ic_replay_15 to R.drawable.ic_forward_15
                            60 -> R.drawable.ic_replay_60 to R.drawable.ic_forward_60
                            else -> R.drawable.ic_replay_30 to R.drawable.ic_forward_30
                        }
                        sec.setImageViewResource(R.id.btn_rewind_30, rewindIconRes)
                        sec.setImageViewResource(R.id.btn_fast_forward_30, forwardIconRes)
                        sec.setContentDescription(R.id.btn_rewind_30, "Rewind $skipSeconds seconds")
                        sec.setContentDescription(R.id.btn_fast_forward_30, "Fast forward $skipSeconds seconds")
                        sec.setOnClickPendingIntent(R.id.btn_play_pause, buildBroadcastPendingIntent(context, ACTION_PLAY_PAUSE, 101))
                        sec.setOnClickPendingIntent(R.id.btn_previous, buildBroadcastPendingIntent(context, ACTION_PREVIOUS, 102))
                        sec.setOnClickPendingIntent(R.id.btn_next, buildBroadcastPendingIntent(context, ACTION_NEXT, 103))
                        sec.setOnClickPendingIntent(R.id.btn_rewind_30, buildBroadcastPendingIntent(context, ACTION_REWIND_30, 104))
                        sec.setOnClickPendingIntent(R.id.btn_fast_forward_30, buildBroadcastPendingIntent(context, ACTION_FAST_FORWARD_30, 105))

                        // Shuffle button: opt-in in Settings AND supported by the active MediaSession
                        val showShuffle = (settings.enableShuffleButton && mediaState.canShuffle) ||
                            mediaState.activeSource.supportsShuffle
                        sec.setViewVisibility(
                            R.id.btn_shuffle,
                            if (showShuffle) android.view.View.VISIBLE else android.view.View.GONE
                        )
                        if (showShuffle) {
                            sec.setInt(
                                R.id.btn_shuffle,
                                "setColorFilter",
                                if (mediaState.isShuffled) textColors.accentColor else textColors.primaryTextColor
                            )
                            sec.setOnClickPendingIntent(R.id.btn_shuffle, buildBroadcastPendingIntent(context, ACTION_SHUFFLE, 110))
                        }

                        // Like button: opt-in in Settings AND supported by the active MediaSession
                        val showLike = (settings.enableLikeButton && mediaState.canLike) ||
                            mediaState.activeSource.supportsLike
                        sec.setViewVisibility(
                            R.id.btn_like,
                            if (showLike) android.view.View.VISIBLE else android.view.View.GONE
                        )
                        if (showLike) {
                            sec.setImageViewResource(
                                R.id.btn_like,
                                if (mediaState.isLiked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline
                            )
                            sec.setInt(
                                R.id.btn_like,
                                "setColorFilter",
                                if (mediaState.isLiked) textColors.accentColor else textColors.primaryTextColor
                            )
                            sec.setOnClickPendingIntent(R.id.btn_like, buildBroadcastPendingIntent(context, ACTION_LIKE, 111))
                        }

                        // Volume Slider Toggle Pill (Volume Icon + Percent + Arrow)
                        sec.setImageViewResource(
                            R.id.img_volume_toggle_icon,
                            if (mediaState.isMuted || mediaState.volumePercent == 0) {
                                R.drawable.ic_volume_mute
                            } else {
                                R.drawable.ic_volume_up
                            }
                        )
                        sec.setTextViewText(R.id.txt_volume_toggle_percent, "${mediaState.volumePercent}%")
                        sec.setTextColor(R.id.txt_volume_toggle_percent, textColors.primaryTextColor)
                        sec.setImageViewResource(
                            R.id.img_volume_toggle_arrow,
                            if (settings.isVolumeSliderExpanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
                        )
                        sec.setOnClickPendingIntent(
                            R.id.btn_volume_slider_toggle,
                            buildBroadcastPendingIntent(context, ACTION_TOGGLE_VOLUME_SLIDER, 109)
                        )

                        // Apply adaptive glass pill backgrounds & icon contrast across all themes (fixes light-mode visibility)
                        listOf(
                            R.id.btn_shuffle,
                            R.id.btn_previous,
                            R.id.btn_next,
                            R.id.btn_rewind_30,
                            R.id.btn_fast_forward_30,
                            R.id.btn_like,
                            R.id.btn_volume_slider_toggle
                        ).forEach { containerId ->
                            sec.setInt(containerId, "setBackgroundResource", pillBgRes)
                        }
                        sec.setInt(R.id.btn_play_pause, "setBackgroundResource", playBgRes)

                        listOf(
                            R.id.btn_play_pause,
                            R.id.btn_previous,
                            R.id.btn_next,
                            R.id.btn_rewind_30,
                            R.id.btn_fast_forward_30,
                            R.id.img_volume_toggle_icon,
                            R.id.img_volume_toggle_arrow
                        ).forEach { btnId ->
                            sec.setInt(btnId, "setColorFilter", textColors.primaryTextColor)
                        }

                        if (settings.theme == com.droid.mediawidget.model.WidgetTheme.CUSTOM &&
                            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                        ) {
                            val btnBgTint = android.content.res.ColorStateList.valueOf(settings.customColors.buttonArgb)
                            listOf(
                                R.id.btn_shuffle,
                                R.id.btn_play_pause,
                                R.id.btn_previous,
                                R.id.btn_next,
                                R.id.btn_rewind_30,
                                R.id.btn_fast_forward_30,
                                R.id.btn_like,
                                R.id.btn_volume_slider_toggle
                            ).forEach { containerId ->
                                sec.setColorStateList(containerId, "setBackgroundTintList", btnBgTint)
                            }
                        }
                        sec
                    }
                    WidgetElement.VOLUME_SLIDER -> {
                        if (!settings.isVolumeSliderExpanded) {
                            null
                        } else {
                            val sec = RemoteViews(context.packageName, R.layout.widget_section_volume_slider)
                            sec.setProgressBar(R.id.widget_volume_bar, 100, mediaState.volumePercent, false)
                            sec.setTextViewText(R.id.widget_volume_text, "${mediaState.volumePercent}%")
                            sec.setTextColor(R.id.widget_volume_text, textColors.secondaryTextColor)
                            sec.setImageViewBitmap(R.id.widget_volume_slider_image, volumeBarBitmap)
                            sec.setOnClickPendingIntent(R.id.btn_volume_up, buildBroadcastPendingIntent(context, ACTION_VOLUME_UP, 106))
                            sec.setOnClickPendingIntent(R.id.btn_volume_down, buildBroadcastPendingIntent(context, ACTION_VOLUME_DOWN, 107))
                            sec.setOnClickPendingIntent(R.id.btn_volume_mute, buildBroadcastPendingIntent(context, ACTION_TOGGLE_MUTE, 108))
                            sec.setOnClickPendingIntent(R.id.btn_sleep_timer, buildBroadcastPendingIntent(context, ACTION_CYCLE_SLEEP_TIMER, 113))
                            sec.setOnClickPendingIntent(
                                R.id.btn_audio_output,
                                PendingIntent.getActivity(
                                    context,
                                    114,
                                    AndroidMediaSystemBridge.buildAudioOutputIntent(context),
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                            sec.setFloat(
                                R.id.btn_volume_mute,
                                "setAlpha",
                                if (mediaState.isMuted || mediaState.volumePercent == 0) 1.0f else 0.72f
                            )
                            sec.setInt(R.id.widget_volume_slider_container, "setBackgroundResource", pillBgRes)
                            sec.setInt(R.id.btn_volume_up, "setColorFilter", textColors.primaryTextColor)
                            sec.setInt(R.id.btn_volume_down, "setColorFilter", textColors.primaryTextColor)
                            sec.setInt(R.id.btn_volume_mute, "setColorFilter", textColors.primaryTextColor)
                            sec.setInt(
                                R.id.btn_sleep_timer,
                                "setColorFilter",
                                if (sleepTimerLabel != null) textColors.accentColor else textColors.primaryTextColor
                            )
                            sec.setInt(R.id.btn_audio_output, "setColorFilter", textColors.primaryTextColor)
                            if (settings.theme == com.droid.mediawidget.model.WidgetTheme.CUSTOM &&
                                android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                            ) {
                                sec.setColorStateList(
                                    R.id.widget_volume_slider_container,
                                    "setBackgroundTintList",
                                    android.content.res.ColorStateList.valueOf(settings.customColors.buttonArgb)
                                )
                            }
                            sec
                        }
                    }
                    WidgetElement.SOURCE_LAUNCHERS -> {
                        val sec = RemoteViews(context.packageName, R.layout.widget_section_source_launchers)
                        val rowContainerIds = listOf(
                            R.id.widget_sources_row_container,
                            R.id.widget_sources_row_2_container
                        )
                        rowContainerIds.forEach { sec.removeAllViews(it) }
                        val visibleItems = visibleLauncherItems
                        if (visibleItems.isEmpty()) {
                            sec.setViewVisibility(R.id.widget_sources_container, View.GONE)
                        } else {
                            sec.setViewVisibility(R.id.widget_sources_container, View.VISIBLE)
                            val rows = visibleItems.chunked(MAX_SOURCES_PER_ROW)
                            val maxPage = (rows.size - effectiveMaxSourceRows).coerceAtLeast(0)
                            val safePage = settings.sourceRowPage.coerceIn(0, maxPage)
                            val visibleRows = rows.drop(safePage).take(effectiveMaxSourceRows)

                            rowContainerIds.forEachIndexed { rowIdx, containerId ->
                                val rowItems = visibleRows.getOrNull(rowIdx)
                                if (rowItems.isNullOrEmpty()) {
                                    sec.setViewVisibility(containerId, View.GONE)
                                } else {
                                    sec.setViewVisibility(containerId, View.VISIBLE)
                                    rowItems.forEachIndexed { itemIdx, item ->
                                        val isCurrent = if (item.builtIn != null) {
                                            mediaState.activeSource == item.builtIn
                                        } else {
                                            mediaState.activeSource == AudioSource.OTHER &&
                                                mediaState.customPackageName.equals(item.customPackageName, ignoreCase = true)
                                        }
                                        val sessionPlaying = com.droid.mediawidget.service.ActiveMediaSessionRegistry
                                            .getSessionStateForSource(item.builtIn ?: AudioSource.OTHER, item.customPackageName)
                                        val btnViews = RemoteViews(context.packageName, R.layout.widget_source_button)
                                        btnViews.setInt(
                                            R.id.btn_source_item,
                                            "setBackgroundResource",
                                            if (isCurrent) pillSelectedBgRes else pillBgRes
                                        )
                                        btnViews.setFloat(
                                            R.id.btn_source_item,
                                            "setAlpha",
                                            if (isCurrent) 1.0f else 0.72f
                                        )
                                        if (settings.theme == com.droid.mediawidget.model.WidgetTheme.CUSTOM &&
                                            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                                        ) {
                                            val rawBtn = settings.customColors.buttonArgb
                                            val tintColor = if (isCurrent) {
                                                rawBtn
                                            } else {
                                                val alpha = (android.graphics.Color.alpha(rawBtn) * 0.65f).toInt().coerceIn(0, 255)
                                                (rawBtn and 0x00FFFFFF) or (alpha shl 24)
                                            }
                                            btnViews.setColorStateList(
                                                R.id.btn_source_item,
                                                "setBackgroundTintList",
                                                android.content.res.ColorStateList.valueOf(tintColor)
                                            )
                                        }
                                        if (sessionPlaying != null) {
                                            btnViews.setViewVisibility(R.id.img_source_live_dot, View.VISIBLE)
                                            btnViews.setImageViewResource(
                                                R.id.img_source_live_dot,
                                                if (sessionPlaying) R.drawable.ic_live_dot_playing else R.drawable.ic_live_dot_paused
                                            )
                                        } else {
                                            btnViews.setViewVisibility(R.id.img_source_live_dot, View.GONE)
                                        }
                                        if (item.builtIn != null) {
                                            WidgetVisualRenderer.iconResForSource(item.builtIn)?.let { iconRes ->
                                                btnViews.setImageViewResource(R.id.img_source_item, iconRes)
                                            }
                                        } else if (!item.customPackageName.isNullOrBlank()) {
                                            val appBitmap = com.droid.mediawidget.domain.InstalledMediaAppScanner
                                                .loadAppIconBitmap(context, item.customPackageName, 48)
                                            if (appBitmap != null) {
                                                btnViews.setImageViewBitmap(R.id.img_source_item, appBitmap)
                                            } else {
                                                btnViews.setImageViewResource(R.id.img_source_item, R.drawable.ic_play)
                                            }
                                        }
                                        btnViews.setContentDescription(R.id.img_source_item, item.displayName)
                                        btnViews.setTextViewText(R.id.txt_source_item, item.shortLabel)
                                        btnViews.setTextColor(R.id.txt_source_item, textColors.primaryTextColor)

                                        val selectSourceIntent = Intent(context, MediaControlWidgetProvider::class.java).apply {
                                            action = ACTION_SET_ACTIVE_SOURCE
                                            data = "mediawidget://source/${item.id}".toUri()
                                            putExtra(EXTRA_SOURCE_ID, (item.builtIn ?: AudioSource.OTHER).id)
                                            if (item.customPackageName != null) {
                                                putExtra(EXTRA_CUSTOM_PACKAGE, item.customPackageName)
                                                putExtra(EXTRA_CUSTOM_NAME, item.displayName)
                                            }
                                        }
                                        val requestCode = if (item.builtIn != null) {
                                            300 + item.builtIn.ordinal
                                        } else {
                                            500 + (item.customPackageName.hashCode() and 0x7FFF) + itemIdx
                                        }
                                        val selectPendingIntent = PendingIntent.getBroadcast(
                                            context,
                                            requestCode,
                                            selectSourceIntent,
                                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                        )
                                        btnViews.setOnClickPendingIntent(R.id.btn_source_item, selectPendingIntent)
                                        sec.addView(containerId, btnViews)
                                    }
                                }
                            }

                            if (rows.size > effectiveMaxSourceRows) {
                                sec.setViewVisibility(R.id.widget_sources_pager_container, View.VISIBLE)
                                val canPageUp = safePage > 0
                                val canPageDown = safePage < maxPage
                                sec.setFloat(R.id.btn_sources_page_up, "setAlpha", if (canPageUp) 1.0f else 0.35f)
                                sec.setFloat(R.id.btn_sources_page_down, "setAlpha", if (canPageDown) 1.0f else 0.35f)
                                sec.setInt(R.id.btn_sources_page_up, "setBackgroundResource", pillBgRes)
                                sec.setInt(R.id.btn_sources_page_down, "setBackgroundResource", pillBgRes)
                                sec.setInt(R.id.btn_sources_page_up, "setColorFilter", textColors.primaryTextColor)
                                sec.setInt(R.id.btn_sources_page_down, "setColorFilter", textColors.primaryTextColor)
                                if (settings.theme == com.droid.mediawidget.model.WidgetTheme.CUSTOM &&
                                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                                ) {
                                    val btnTint = android.content.res.ColorStateList.valueOf(settings.customColors.buttonArgb)
                                    sec.setColorStateList(R.id.btn_sources_page_up, "setBackgroundTintList", btnTint)
                                    sec.setColorStateList(R.id.btn_sources_page_down, "setBackgroundTintList", btnTint)
                                }
                                sec.setOnClickPendingIntent(
                                    R.id.btn_sources_page_up,
                                    PendingIntent.getBroadcast(
                                        context,
                                        410,
                                        Intent(context, MediaControlWidgetProvider::class.java).apply { action = ACTION_SOURCE_PAGE_UP },
                                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                    )
                                )
                                sec.setOnClickPendingIntent(
                                    R.id.btn_sources_page_down,
                                    PendingIntent.getBroadcast(
                                        context,
                                        411,
                                        Intent(context, MediaControlWidgetProvider::class.java).apply { action = ACTION_SOURCE_PAGE_DOWN },
                                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                    )
                                )
                            } else {
                                sec.setViewVisibility(R.id.widget_sources_pager_container, View.GONE)
                            }
                        }
                        sec
                    }
                }
                sectionViews?.let { views.addView(R.id.widget_content_container, it) }
            }

            // 3. Wire Settings Button (pinned to top-right corner of the widget)
            views.setViewVisibility(
                R.id.btn_widget_settings,
                if (settings.showSettingsButton) View.VISIBLE else View.GONE
            )
            views.setInt(R.id.btn_widget_settings, "setBackgroundResource", pillBgRes)
            views.setInt(R.id.btn_widget_settings, "setColorFilter", textColors.primaryTextColor)
            val settingsIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            views.setOnClickPendingIntent(
                R.id.btn_widget_settings,
                PendingIntent.getActivity(
                    context,
                    200,
                    settingsIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            return views
        }

        private fun buildLaunchSourcePendingIntent(
            context: Context,
            source: AudioSource,
            targetPackage: String?,
            requestCode: Int
        ): PendingIntent = PendingIntent.getActivity(
            context,
            requestCode,
            AndroidMediaSystemBridge.buildLaunchIntent(context, source, targetPackage),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        private fun buildBroadcastPendingIntent(
            context: Context,
            action: String,
            requestCode: Int
        ): PendingIntent {
            val intent = Intent(context, MediaControlWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
