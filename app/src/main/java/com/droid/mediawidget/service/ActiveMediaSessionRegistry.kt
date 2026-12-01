package com.droid.mediawidget.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import com.droid.mediawidget.data.LiveMediaArtworkCache
import com.droid.mediawidget.data.SharedPreferencesStore
import com.droid.mediawidget.domain.AndroidMediaSystemBridge
import com.droid.mediawidget.domain.MediaPlaybackController
import com.droid.mediawidget.domain.adapters.MediaSourceAdapterRegistry
import com.droid.mediawidget.model.AudioSource
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Read-only snapshot of the currently active MediaSession for the Diagnostics Inspector.
 */
data class SessionDiagnosticSnapshot(
    val packageName: String,
    val source: AudioSource,
    val adapterName: String,
    val playbackState: Int,
    val playbackStateLabel: String,
    val ratingType: Int,
    val compatShuffleMode: Int,
    val canShuffle: Boolean,
    val isShuffled: Boolean?,
    val canLike: Boolean,
    val isLiked: Boolean?,
    val customActions: List<String>,
    val notificationActions: List<String>
)

/**
 * Holds active system [MediaController]s discovered via [MediaSessionManager] or
 * media-style notifications, providing read-only inspection of metadata and targeted
 * media command dispatching directly to the selected audio source's session.
 */
object ActiveMediaSessionRegistry {

    @Volatile
    var activeController: MediaController? = null

    @Volatile
    var allControllers: List<MediaController> = emptyList()

    private val notificationActionsByPkg = ConcurrentHashMap<String, List<Notification.Action>>()
    private val compatControllersByToken = ConcurrentHashMap<MediaSession.Token, MediaControllerCompat>()

    fun getOrCreateCompatController(
        context: Context,
        controller: MediaController
    ): MediaControllerCompat {
        val token = controller.sessionToken
        compatControllersByToken[token]?.let { return it }
        val appCtx = context.applicationContext
        val compatToken = MediaSessionCompat.Token.fromToken(token)
        val compat = MediaControllerCompat(appCtx, compatToken)
        val refreshAction = {
            runCatching {
                extractAndPersistControllerState(appCtx, controller)
                com.droid.mediawidget.widget.MediaControlWidgetProvider.requestWidgetUpdate(appCtx)
            }
        }
        compat.registerCallback(
            object : MediaControllerCompat.Callback() {
                override fun onSessionReady() {
                    refreshAction()
                }

                override fun onShuffleModeChanged(shuffleMode: Int) {
                    refreshAction()
                }

                override fun onMetadataChanged(metadata: MediaMetadataCompat?) {
                    refreshAction()
                }

                override fun onPlaybackStateChanged(state: PlaybackStateCompat?) {
                    refreshAction()
                }

                override fun onExtrasChanged(extras: Bundle?) {
                    refreshAction()
                }

                override fun onSessionDestroyed() {
                    compatControllersByToken.remove(token)
                    runCatching { compat.unregisterCallback(this) }
                }
            },
            Handler(Looper.getMainLooper())
        )
        compatControllersByToken[token] = compat
        return compat
    }

    fun updateNotificationActions(packageName: String?, actions: Array<Notification.Action>?) {
        if (packageName.isNullOrBlank()) return
        val key = packageName.lowercase(Locale.ROOT)
        if (actions == null || actions.isEmpty()) {
            notificationActionsByPkg.remove(key)
        } else {
            notificationActionsByPkg[key] = actions.toList()
        }
    }

    private fun notificationActionsFor(packageName: String?): List<Notification.Action> {
        if (packageName.isNullOrBlank()) return emptyList()
        return notificationActionsByPkg[packageName.lowercase(Locale.ROOT)].orEmpty()
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        return try {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val myComponent = ComponentName(context, MediaSessionListenerService::class.java)
            flat.split(":").any {
                ComponentName.unflattenFromString(it) == myComponent
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Returns a map of lowercase package name -> `isPlaying` for all currently registered
     * active [MediaController]s so source buttons can render live playing / running badges.
     */
    fun getActiveSessionStates(): Map<String, Boolean> {
        val result = LinkedHashMap<String, Boolean>()
        allControllers.forEach { ctrl ->
            val pkg = ctrl.packageName?.lowercase(Locale.ROOT) ?: return@forEach
            val state = ctrl.playbackState?.state
            if (state == PlaybackState.STATE_STOPPED || state == PlaybackState.STATE_NONE) return@forEach
            val isPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
            result[pkg] = (result[pkg] == true) || isPlaying
        }
        return result
    }

    /**
     * Returns `true` if [source]/[customPackage] has an actively playing session,
     * `false` if it has a paused/running session, or `null` if no active session exists.
     */
    fun getSessionStateForSource(source: AudioSource, customPackage: String? = null): Boolean? {
        val ctrl = getControllerForSource(source, customPackage) ?: return null
        val state = ctrl.playbackState?.state
        if (state == PlaybackState.STATE_STOPPED || state == PlaybackState.STATE_NONE) return null
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    fun getControllerForSource(source: AudioSource, targetPackage: String? = null): MediaController? {
        val controllers = allControllers
        if (!targetPackage.isNullOrBlank()) {
            val matchingPkg = controllers.firstOrNull {
                it.packageName.equals(targetPackage, ignoreCase = true)
            }
            if (matchingPkg != null) return matchingPkg
        }
        if (source != AudioSource.OTHER) {
            val matches = controllers.filter { source.matchesPackage(it.packageName) }
            if (matches.isNotEmpty()) {
                return matches.firstOrNull {
                    val s = it.playbackState?.state
                    s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
                } ?: matches.firstOrNull {
                    val s = it.playbackState?.state
                    s != null && s != PlaybackState.STATE_NONE && s != PlaybackState.STATE_STOPPED
                } ?: matches.first()
            }
        }
        if (source == AudioSource.OTHER) {
            return controllers.firstOrNull {
                AudioSource.fromPackageName(it.packageName) == AudioSource.OTHER
            }
        }
        return null
    }

    fun computeLivePositionMs(playbackState: PlaybackState?, durationMs: Long): Long {
        if (playbackState == null) return 0L
        val basePos = playbackState.position.coerceAtLeast(0L)
        val isPlaying = playbackState.state == PlaybackState.STATE_PLAYING
        val computed = if (isPlaying && playbackState.lastPositionUpdateTime > 0L) {
            val elapsed = (SystemClock.elapsedRealtime() - playbackState.lastPositionUpdateTime).coerceAtLeast(0L)
            val speed = if (playbackState.playbackSpeed > 0f) playbackState.playbackSpeed else 1f
            basePos + (elapsed * speed).toLong()
        } else {
            basePos
        }
        return if (durationMs > 0L) computed.coerceIn(0L, durationMs) else computed.coerceAtLeast(0L)
    }

    fun selectBestController(
        controllers: List<MediaController>,
        preferredSource: AudioSource? = null,
        inSwitchGracePeriod: Boolean = false,
        preferredPackage: String? = null
    ): MediaController? {
        if (controllers.isEmpty()) return null
        if (preferredSource != null) {
            val matches = controllers.filter { ctrl ->
                if (preferredSource == AudioSource.OTHER) {
                    if (!preferredPackage.isNullOrBlank()) {
                        ctrl.packageName.equals(preferredPackage, ignoreCase = true)
                    } else {
                        AudioSource.fromPackageName(ctrl.packageName) == AudioSource.OTHER
                    }
                } else {
                    preferredSource.matchesPackage(ctrl.packageName)
                }
            }
            val playingMatch = matches.firstOrNull {
                val state = it.playbackState?.state
                state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
            }
            if (playingMatch != null) return playingMatch

            if (!inSwitchGracePeriod) {
                val playingOther = controllers.firstOrNull {
                    it.playbackState?.state == PlaybackState.STATE_PLAYING
                }
                if (playingOther != null) return playingOther
            }

            return matches.firstOrNull {
                val state = it.playbackState?.state
                state != null && state != PlaybackState.STATE_NONE && state != PlaybackState.STATE_STOPPED
            } ?: matches.firstOrNull()
        }
        // Only switch away to a different controller if it is actively playing or buffering
        return controllers.firstOrNull {
            val state = it.playbackState?.state
            state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
        } ?: controllers.firstOrNull()
    }

    fun refreshControllers(context: Context): List<MediaController> {
        if (!isNotificationListenerEnabled(context)) return allControllers
        return try {
            val sessionManager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return allControllers
            val component = ComponentName(context, MediaSessionListenerService::class.java)
            val controllers = sessionManager.getActiveSessions(component)
            allControllers = controllers
            pruneStaleCompatControllers(controllers)
            controllers
        } catch (_: SecurityException) {
            allControllers
        } catch (_: Exception) {
            allControllers
        }
    }

    internal fun pruneStaleCompatControllers(activeControllers: List<MediaController>) {
        val activeTokens = activeControllers.mapTo(HashSet()) { it.sessionToken }
        val iterator = compatControllersByToken.keys.iterator()
        while (iterator.hasNext()) {
            if (iterator.next() !in activeTokens) {
                iterator.remove()
            }
        }
    }

    fun syncFromActiveSessions(context: Context): Boolean {
        if (!isNotificationListenerEnabled(context)) return false
        return try {
            val controllers = refreshControllers(context)

            val store = SharedPreferencesStore(context)
            val savedSourceId = store.getString(MediaPlaybackController.KEY_ACTIVE_SOURCE, AudioSource.SPOTIFY.id)
            val preferredSource = AudioSource.fromId(savedSourceId)
            val preferredPackage = store.getString(MediaPlaybackController.KEY_CUSTOM_PKG, "")
                .takeIf { it.isNotEmpty() }
            val switchedAwayTime = store.getLong(MediaPlaybackController.KEY_SWITCHED_AWAY_TIME, 0L)
            val inSwitchGracePeriod = (System.currentTimeMillis() - switchedAwayTime) <
                MediaPlaybackController.SOURCE_SWITCH_GRACE_PERIOD_MS

            val chosen = selectBestController(
                controllers = controllers,
                preferredSource = preferredSource,
                inSwitchGracePeriod = inSwitchGracePeriod,
                preferredPackage = preferredPackage
            )
            activeController = chosen
            if (chosen != null) {
                extractAndPersistControllerState(context, chosen)
                true
            } else {
                false
            }
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun extractAndPersistControllerState(
        context: Context,
        controller: MediaController,
        fallbackTitle: String? = null,
        fallbackArtist: String? = null,
        fallbackAlbum: String? = null,
        fallbackArtwork: Bitmap? = null
    ) {
        val pkg = controller.packageName
        val detectedSource = AudioSource.fromPackageName(pkg)

        val store = SharedPreferencesStore(context)
        val savedSourceId = store.getString(MediaPlaybackController.KEY_ACTIVE_SOURCE, AudioSource.SPOTIFY.id)
        val preferredSource = AudioSource.fromId(savedSourceId)
        val preferredPackage = store.getString(MediaPlaybackController.KEY_CUSTOM_PKG, "")
            .takeIf { it.isNotEmpty() }
        val playbackState = controller.playbackState
        val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING ||
            playbackState?.state == PlaybackState.STATE_BUFFERING
        val isActivelyPlaying = playbackState?.state == PlaybackState.STATE_PLAYING

        val switchedAwayId = store.getString(MediaPlaybackController.KEY_SWITCHED_AWAY_SOURCE, "")
            .takeIf { it.isNotEmpty() }
        val switchedAwaySource = AudioSource.fromIdOrNull(switchedAwayId)
        val switchedAwayPkg = store.getString(MediaPlaybackController.KEY_SWITCHED_AWAY_PKG, "")
            .takeIf { it.isNotEmpty() }
        val switchedAwayTime = store.getLong(MediaPlaybackController.KEY_SWITCHED_AWAY_TIME, 0L)
        val sinceSwitch = System.currentTimeMillis() - switchedAwayTime

        val isPreferredController = when {
            detectedSource == null -> true
            preferredSource == AudioSource.OTHER && !preferredPackage.isNullOrBlank() ->
                pkg.equals(preferredPackage, ignoreCase = true)
            else -> detectedSource == preferredSource
        }
        val matchesSwitchedAway = switchedAwaySource != null &&
            detectedSource == switchedAwaySource &&
            (switchedAwaySource != AudioSource.OTHER ||
                switchedAwayPkg == null ||
                switchedAwayPkg.equals(pkg, ignoreCase = true))

        if (sinceSwitch < MediaPlaybackController.SOURCE_SWITCH_GRACE_PERIOD_MS &&
            detectedSource != null &&
            (matchesSwitchedAway || !isPreferredController)
        ) {
            return
        }

        if (detectedSource != null && !isPreferredController && !isActivelyPlaying) {
            return
        }

        val metadata = controller.metadata

        val rawTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: fallbackTitle
        val rawArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_AUTHOR)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_WRITER)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: fallbackArtist
        val rawAlbum = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_COMPILATION)
            ?: fallbackAlbum

        val durationMs = (metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: -1L)
            .takeIf { it > 0L } ?: 0L
        val positionMs = computeLivePositionMs(playbackState, durationMs)

        val artworkBitmap = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: fallbackArtwork

        val sourceForArtwork = detectedSource ?: AudioSource.OTHER
        if (artworkBitmap != null) {
            val sig = "${pkg}_${rawTitle}_${rawArtist}"
            LiveMediaArtworkCache.updateArtwork(context, sourceForArtwork, sig, artworkBitmap)
        } else if (!rawTitle.isNullOrBlank()) {
            LiveMediaArtworkCache.clear(context, sourceForArtwork)
        }

        val appName = try {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            null
        }

        val detectedShuffled = detectShuffleState(controller, context)
        val detectedLiked = detectLikeState(controller, context)
        val canShuffle = detectCanShuffle(controller, context, detectedShuffled)
        val canLike = detectCanLike(controller, context, detectedLiked)

        val playbackController = MediaPlaybackController(AndroidMediaSystemBridge(context), store)
        playbackController.onExternalMediaBroadcast(
            title = rawTitle,
            artist = rawArtist ?: appName ?: AudioSource.fromPackageName(pkg)?.displayName ?: "Active Media Player",
            album = rawAlbum ?: (appName ?: pkg),
            durationMs = if (durationMs > 0L) durationMs else null,
            positionMs = positionMs,
            isPlaying = isPlaying,
            source = detectedSource,
            sourcePackageName = pkg,
            customDisplayName = appName,
            isShuffled = detectedShuffled,
            isLiked = detectedLiked,
            canShuffle = canShuffle,
            canLike = canLike
        )
    }

    fun findShuffleCustomAction(
        state: PlaybackState?,
        source: AudioSource? = null,
        packageName: String? = null
    ): PlaybackState.CustomAction? {
        val adapter = MediaSourceAdapterRegistry.resolve(source, packageName)
        return adapter.findShuffleCustomAction(state)
    }

    fun findShuffleNotificationAction(packageName: String?): Notification.Action? {
        if (packageName.isNullOrBlank()) return null
        val adapter = MediaSourceAdapterRegistry.resolve(packageName = packageName)
        return adapter.findShuffleNotificationAction(notificationActionsFor(packageName))
    }

    fun findLikeCustomAction(
        state: PlaybackState?,
        source: AudioSource? = null,
        packageName: String? = null
    ): PlaybackState.CustomAction? {
        val adapter = MediaSourceAdapterRegistry.resolve(source, packageName)
        return adapter.findLikeCustomAction(state)
    }

    fun findLikeNotificationAction(packageName: String?): Notification.Action? {
        if (packageName.isNullOrBlank()) return null
        val adapter = MediaSourceAdapterRegistry.resolve(packageName = packageName)
        return adapter.findLikeNotificationAction(notificationActionsFor(packageName))
    }

    fun detectShuffleState(controller: MediaController, context: Context? = null): Boolean? {
        val adapter = MediaSourceAdapterRegistry.resolve(packageName = controller.packageName)
        val compat = context?.let { runCatching { getOrCreateCompatController(it, controller) }.getOrNull() }
        return adapter.detectShuffleState(
            controller = controller,
            compat = compat,
            notifActions = notificationActionsFor(controller.packageName),
            context = context
        )
    }

    fun detectLikeState(controller: MediaController, context: Context? = null): Boolean? {
        val adapter = MediaSourceAdapterRegistry.resolve(packageName = controller.packageName)
        return adapter.detectLikeState(
            controller = controller,
            notifActions = notificationActionsFor(controller.packageName),
            context = context
        )
    }

    /**
     * Returns true when [controller] actually exposes a shuffle action, shuffle state, or
     * MediaSessionCompat shuffle mode so opt-in shuffle controls never render as dead buttons.
     */
    fun detectCanShuffle(
        controller: MediaController,
        context: Context? = null,
        precomputedShuffleState: Boolean? = null
    ): Boolean {
        val adapter = MediaSourceAdapterRegistry.resolve(packageName = controller.packageName)
        val compat = context?.let { runCatching { getOrCreateCompatController(it, controller) }.getOrNull() }
        val notifActions = notificationActionsFor(controller.packageName)
        val detected = precomputedShuffleState
            ?: adapter.detectShuffleState(controller, compat, notifActions, context)
        return adapter.detectCanShuffle(
            controller = controller,
            compat = compat,
            notifActions = notifActions,
            detectedState = detected
        )
    }

    /**
     * Returns true when [controller] exposes a like/favorite custom action, notification action,
     * or non-NONE rating type.
     */
    fun detectCanLike(
        controller: MediaController,
        context: Context? = null,
        precomputedLikeState: Boolean? = null
    ): Boolean {
        val adapter = MediaSourceAdapterRegistry.resolve(packageName = controller.packageName)
        val notifActions = notificationActionsFor(controller.packageName)
        val detected = precomputedLikeState
            ?: adapter.detectLikeState(controller, notifActions, context)
        return adapter.detectCanLike(
            controller = controller,
            notifActions = notifActions,
            detectedState = detected
        )
    }

    /**
     * Read-only diagnostic snapshot of the active [MediaController] for the Settings Inspector.
     */
    fun inspectActiveSession(context: Context): SessionDiagnosticSnapshot? {
        if (allControllers.isEmpty()) {
            refreshControllers(context)
        }
        val controller = activeController ?: allControllers.firstOrNull() ?: return null
        val pkg = controller.packageName.orEmpty()
        val source = AudioSource.fromPackageName(pkg) ?: AudioSource.OTHER
        val adapter = MediaSourceAdapterRegistry.resolve(source, pkg)
        val compat = runCatching { getOrCreateCompatController(context, controller) }.getOrNull()
        val notifActions = notificationActionsFor(pkg)
        val playbackState = controller.playbackState
        val stateCode = playbackState?.state ?: PlaybackState.STATE_NONE
        val isShuffled = adapter.detectShuffleState(controller, compat, notifActions, context)
        val canShuffle = adapter.detectCanShuffle(controller, compat, notifActions, isShuffled)
        val isLiked = adapter.detectLikeState(controller, notifActions, context)
        val canLike = adapter.detectCanLike(controller, notifActions, isLiked)
        val compatShuffleMode = runCatching { compat?.shuffleMode ?: PlaybackStateCompat.SHUFFLE_MODE_INVALID }
            .getOrDefault(PlaybackStateCompat.SHUFFLE_MODE_INVALID)

        val customActions = playbackState?.customActions.orEmpty().map { action ->
            val name = action.name?.toString().orEmpty()
            if (name.isNotBlank()) "${action.action} ($name)" else action.action
        }
        val notificationActionTitles = notifActions.mapNotNull { it.title?.toString()?.takeIf { t -> t.isNotBlank() } }

        return SessionDiagnosticSnapshot(
            packageName = pkg,
            source = source,
            adapterName = adapter.adapterName,
            playbackState = stateCode,
            playbackStateLabel = playbackStateLabel(stateCode),
            ratingType = controller.ratingType,
            compatShuffleMode = compatShuffleMode,
            canShuffle = canShuffle,
            isShuffled = isShuffled,
            canLike = canLike,
            isLiked = isLiked,
            customActions = customActions,
            notificationActions = notificationActionTitles
        )
    }

    private fun playbackStateLabel(state: Int): String = when (state) {
        PlaybackState.STATE_PLAYING -> "PLAYING"
        PlaybackState.STATE_PAUSED -> "PAUSED"
        PlaybackState.STATE_BUFFERING -> "BUFFERING"
        PlaybackState.STATE_STOPPED -> "STOPPED"
        PlaybackState.STATE_FAST_FORWARDING -> "FAST_FORWARDING"
        PlaybackState.STATE_REWINDING -> "REWINDING"
        PlaybackState.STATE_SKIPPING_TO_NEXT -> "SKIPPING_TO_NEXT"
        PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> "SKIPPING_TO_PREVIOUS"
        PlaybackState.STATE_CONNECTING -> "CONNECTING"
        PlaybackState.STATE_ERROR -> "ERROR"
        else -> "NONE"
    }
}
