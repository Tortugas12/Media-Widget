package com.droid.mediawidget.domain

import android.app.ForegroundServiceStartNotAllowedException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.support.v4.media.RatingCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.droid.mediawidget.domain.adapters.MediaSourceAdapterRegistry
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.service.ActiveMediaSessionRegistry
import com.droid.mediawidget.service.MediaSessionListenerService

/**
 * Bridge to the system for media control, volume, and background wakeups.
 * Supports targeting playback commands directly to the selected [AudioSource] through
 * its active MediaSession (if available) or via package-targeted media buttons and MediaSessionService intents.
 */
class AndroidMediaSystemBridge(
    private val context: Context
) : MediaSystemBridge {

    private val audioManager: AudioManager? =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    override fun isSourceRunning(source: AudioSource, targetPackage: String?): Boolean {
        return ActiveMediaSessionRegistry.getControllerForSource(source, targetPackage) != null
    }

    override fun isSourcePlaying(source: AudioSource, targetPackage: String?): Boolean {
        val state = ActiveMediaSessionRegistry.getControllerForSource(source, targetPackage)
            ?.playbackState?.state
        return state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
    }

    private sealed class WakeCommand {
        data object Play : WakeCommand()
        data object Next : WakeCommand()
        data object Previous : WakeCommand()
        data class Skip(val stepMs: Long, val forward: Boolean) : WakeCommand()
    }

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun startSourceInBackground(source: AudioSource, targetPackage: String?): Boolean {
        val targetPkg = resolveTargetPackage(source, targetPackage) ?: return false
        val timeoutMs = MediaSourceAdapterRegistry.resolve(source, targetPkg).wakeTimeoutMs

        // 1. Bind via MediaBrowser (uses bindService, allowed in background on Android 8-16 without foreground UI)
        if (connectMediaBrowser(
                pkg = targetPkg,
                timeoutMs = timeoutMs,
                onConnectedAction = {
                    ActiveMediaSessionRegistry.refreshControllers(context.applicationContext)
                }
            )
        ) {
            return true
        }

        // 2. Try binding MediaSessionService in background (2500ms window, no UI launch)
        val sessionIntent = Intent("androidx.media3.session.MediaSessionService").setPackage(targetPkg)
        try {
            val resolve = context.packageManager.queryIntentServices(sessionIntent, 0)
            if (resolve.isNotEmpty()) {
                sessionIntent.component = ComponentName(
                    resolve[0].serviceInfo.packageName,
                    resolve[0].serviceInfo.name
                )
                val appCtx = context.applicationContext
                val conn = object : android.content.ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: android.os.IBinder?) {
                        ActiveMediaSessionRegistry.refreshControllers(appCtx)
                    }
                    override fun onServiceDisconnected(name: ComponentName?) {}
                }
                if (appCtx.bindService(sessionIntent, conn, Context.BIND_AUTO_CREATE)) {
                    mainHandler.postDelayed({
                        runCatching { appCtx.unbindService(conn) }
                    }, timeoutMs)
                    return true
                }
            }
        } catch (_: Exception) {
        }

        return false
    }

    private fun findController(targetSource: AudioSource?, targetPackage: String?): android.media.session.MediaController? {
        val effectivePkg = if (targetSource == null || targetSource == AudioSource.OTHER) targetPackage else null
        val initialControllers = ActiveMediaSessionRegistry.allControllers
        if (initialControllers.isEmpty()) {
            ActiveMediaSessionRegistry.refreshControllers(context)
        }
        val controllers = ActiveMediaSessionRegistry.allControllers
        if (!effectivePkg.isNullOrBlank()) {
            val match = controllers.firstOrNull { it.packageName.equals(effectivePkg, ignoreCase = true) }
            if (match != null) return match
            ActiveMediaSessionRegistry.refreshControllers(context)
            return ActiveMediaSessionRegistry.allControllers.firstOrNull {
                it.packageName.equals(effectivePkg, ignoreCase = true)
            }
        }
        if (targetSource != null) {
            val existing = ActiveMediaSessionRegistry.getControllerForSource(targetSource, effectivePkg)
            val existingState = existing?.playbackState?.state
            if (existing != null &&
                existingState != null &&
                existingState != PlaybackState.STATE_NONE &&
                existingState != PlaybackState.STATE_STOPPED
            ) {
                return existing
            }
            ActiveMediaSessionRegistry.refreshControllers(context)
            return ActiveMediaSessionRegistry.getControllerForSource(targetSource, effectivePkg)
        }
        return ActiveMediaSessionRegistry.activeController
    }

    override fun dispatchPlayPause(targetSource: AudioSource?, targetPackage: String?) {
        val controller = findController(targetSource, targetPackage)

        if (controller != null) {
            try {
                val playbackState = controller.playbackState
                val state = playbackState?.state
                val actions = playbackState?.actions ?: 0L
                if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
                    controller.transportControls.pause()
                    if (actions != 0L && (actions and (PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)) == 0L) {
                        dispatchControllerMediaKey(controller, KeyEvent.KEYCODE_MEDIA_PAUSE)
                    }
                } else {
                    controller.transportControls.play()
                    val needsMediaKey = actions != 0L &&
                        (actions and (PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PLAY_PAUSE)) == 0L
                    if (needsMediaKey) {
                        dispatchControllerMediaKey(controller, KeyEvent.KEYCODE_MEDIA_PLAY)
                    }
                }
                return
            } catch (_: Exception) {
            }
        }

        wakeAndDispatch(targetSource, targetPackage, WakeCommand.Play)
    }

    /**
     * Single serialized background wake pipeline for inactive sources:
     * Step A: MediaBrowser connect (2500ms) -> MediaController command
     * Step B: MediaSessionService bind (2500ms) -> refreshControllers -> MediaController command
     * Step C: Explicit package-targeted ACTION_MEDIA_BUTTON broadcast
     * Fallback: launchSourceApp() ONLY if Steps A, B, and C all fail.
     * Never fires a global AudioManager media key when a specific source/package is targeted.
     */
    private fun wakeAndDispatch(
        targetSource: AudioSource?,
        targetPackage: String?,
        command: WakeCommand
    ) {
        val pkg = resolveTargetPackage(targetSource, targetPackage)
        if (pkg.isNullOrBlank()) {
            dispatchGlobalMediaKey(keyCodeForCommand(command, preferNativeSkip = false))
            return
        }
        val adapter = MediaSourceAdapterRegistry.resolve(targetSource, pkg)
        val timeoutMs = adapter.wakeTimeoutMs
        val appCtx = context.applicationContext

        // Step A: MediaBrowser connect
        val startedBrowser = connectMediaBrowser(
            pkg = pkg,
            timeoutMs = timeoutMs,
            onConnectedAction = { browser ->
                val ctrl = android.media.session.MediaController(appCtx, browser.sessionToken)
                dispatchCommandToController(ctrl, targetSource, pkg, command)
                MediaSessionListenerService.schedulePostCommandSync(300L)
            },
            onFailed = {
                tryMediaSessionServiceWake(targetSource, pkg, command, timeoutMs, adapter.preferNativeSkipAction)
            }
        )
        if (startedBrowser) return

        // Step B -> Step C -> Launch Fallback
        tryMediaSessionServiceWake(targetSource, pkg, command, timeoutMs, adapter.preferNativeSkipAction)
    }

    private fun tryMediaSessionServiceWake(
        targetSource: AudioSource?,
        pkg: String,
        command: WakeCommand,
        timeoutMs: Long,
        preferNativeSkip: Boolean
    ) {
        val appCtx = context.applicationContext
        val sessionIntent = Intent("androidx.media3.session.MediaSessionService").setPackage(pkg)
        try {
            val resolve = context.packageManager.queryIntentServices(sessionIntent, 0)
            if (resolve.isNotEmpty()) {
                sessionIntent.component = ComponentName(
                    resolve[0].serviceInfo.packageName,
                    resolve[0].serviceInfo.name
                )
                var completed = false
                var connRef: android.content.ServiceConnection? = null
                val timeoutRunnable = Runnable {
                    if (!completed) {
                        completed = true
                        connRef?.let { runCatching { appCtx.unbindService(it) } }
                        tryTargetedMediaButtonOrLaunch(targetSource, pkg, command, preferNativeSkip)
                    }
                }
                val conn = object : android.content.ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: android.os.IBinder?) {
                        if (completed) return
                        ActiveMediaSessionRegistry.refreshControllers(appCtx)
                        val ctrl = ActiveMediaSessionRegistry.getControllerForSource(
                            targetSource ?: AudioSource.OTHER,
                            pkg
                        )
                        if (ctrl != null) {
                            completed = true
                            mainHandler.removeCallbacks(timeoutRunnable)
                            dispatchCommandToController(ctrl, targetSource, pkg, command)
                            MediaSessionListenerService.schedulePostCommandSync(300L)
                            mainHandler.postDelayed({
                                runCatching { appCtx.unbindService(this) }
                            }, timeoutMs)
                        } else {
                            mainHandler.postDelayed({
                                if (completed) return@postDelayed
                                ActiveMediaSessionRegistry.refreshControllers(appCtx)
                                val delayedCtrl = ActiveMediaSessionRegistry.getControllerForSource(
                                    targetSource ?: AudioSource.OTHER,
                                    pkg
                                )
                                completed = true
                                mainHandler.removeCallbacks(timeoutRunnable)
                                if (delayedCtrl != null) {
                                    dispatchCommandToController(delayedCtrl, targetSource, pkg, command)
                                    MediaSessionListenerService.schedulePostCommandSync(300L)
                                    mainHandler.postDelayed({
                                        runCatching { appCtx.unbindService(this) }
                                    }, timeoutMs)
                                } else {
                                    runCatching { appCtx.unbindService(this) }
                                    tryTargetedMediaButtonOrLaunch(targetSource, pkg, command, preferNativeSkip)
                                }
                            }, 300L)
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {}
                }
                connRef = conn
                if (appCtx.bindService(sessionIntent, conn, Context.BIND_AUTO_CREATE)) {
                    mainHandler.postDelayed(timeoutRunnable, timeoutMs)
                    return
                }
            }
        } catch (_: Exception) {
        }

        tryTargetedMediaButtonOrLaunch(targetSource, pkg, command, preferNativeSkip)
    }

    private fun tryTargetedMediaButtonOrLaunch(
        targetSource: AudioSource?,
        pkg: String,
        command: WakeCommand,
        preferNativeSkip: Boolean
    ) {
        val keyCode = keyCodeForCommand(command, preferNativeSkip)
        if (sendTargetedMediaButtonBroadcast(pkg, keyCode)) {
            MediaSessionListenerService.schedulePostCommandSync(400L)
            return
        }
        // Only fall back to foreground launch if ALL background wake paths failed
        launchSourceApp(targetSource ?: AudioSource.OTHER, pkg)
    }

    private fun keyCodeForCommand(command: WakeCommand, preferNativeSkip: Boolean): Int = when (command) {
        WakeCommand.Play -> KeyEvent.KEYCODE_MEDIA_PLAY
        WakeCommand.Next -> KeyEvent.KEYCODE_MEDIA_NEXT
        WakeCommand.Previous -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        is WakeCommand.Skip -> if (command.forward) {
            if (preferNativeSkip || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            } else {
                KEYCODE_MEDIA_SKIP_FORWARD
            }
        } else {
            if (preferNativeSkip || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                KeyEvent.KEYCODE_MEDIA_REWIND
            } else {
                KEYCODE_MEDIA_SKIP_BACKWARD
            }
        }
    }

    private fun dispatchCommandToController(
        controller: android.media.session.MediaController,
        targetSource: AudioSource?,
        targetPackage: String?,
        command: WakeCommand
    ) {
        try {
            when (command) {
                WakeCommand.Play -> controller.transportControls.play()
                WakeCommand.Next -> controller.transportControls.skipToNext()
                WakeCommand.Previous -> controller.transportControls.skipToPrevious()
                is WakeCommand.Skip -> dispatchSkipToController(
                    controller = controller,
                    targetSource = targetSource,
                    targetPackage = targetPackage,
                    stepMs = command.stepMs,
                    forward = command.forward
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun connectMediaBrowser(
        pkg: String,
        timeoutMs: Long,
        onConnectedAction: (android.media.browse.MediaBrowser) -> Unit,
        onFailed: (() -> Unit)? = null
    ): Boolean {
        return try {
            val browseIntent = Intent("android.media.browse.MediaBrowserService").setPackage(pkg)
            val services = context.packageManager.queryIntentServices(browseIntent, 0)
            if (services.isEmpty()) return false
            val serviceInfo = services.first().serviceInfo
            val comp = ComponentName(serviceInfo.packageName, serviceInfo.name)
            val appCtx = context.applicationContext
            var browser: android.media.browse.MediaBrowser? = null
            var settled = false
            val timeoutRunnable = Runnable {
                if (!settled) {
                    settled = true
                    runCatching { browser?.disconnect() }
                    onFailed?.invoke()
                }
            }
            val callback = object : android.media.browse.MediaBrowser.ConnectionCallback() {
                override fun onConnected() {
                    if (settled) return
                    settled = true
                    mainHandler.removeCallbacks(timeoutRunnable)
                    try {
                        browser?.let(onConnectedAction)
                    } catch (_: Exception) {
                    } finally {
                        mainHandler.postDelayed({
                            runCatching { browser?.disconnect() }
                        }, timeoutMs)
                    }
                }

                override fun onConnectionFailed() {
                    if (settled) return
                    settled = true
                    mainHandler.removeCallbacks(timeoutRunnable)
                    runCatching { browser?.disconnect() }
                    onFailed?.invoke()
                }
            }
            browser = android.media.browse.MediaBrowser(appCtx, comp, callback, null)
            mainHandler.postDelayed(timeoutRunnable, timeoutMs)
            browser.connect()
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun dispatchPause(targetSource: AudioSource?, targetPackage: String?) {
        val controller = findController(targetSource, targetPackage)

        if (controller != null) {
            try {
                val actions = controller.playbackState?.actions ?: 0L
                controller.transportControls.pause()
                if (actions != 0L && (actions and (PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)) == 0L) {
                    dispatchControllerMediaKey(controller, KeyEvent.KEYCODE_MEDIA_PAUSE)
                }
                return
            } catch (_: Exception) {
            }
        }
        if (targetSource == null || isSourceRunning(targetSource, targetPackage)) {
            sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PAUSE, targetSource, targetPackage)
        }
    }

    override fun pauseAllOtherPlayingSources(exceptSource: AudioSource, exceptPackage: String?) {
        val controllers = ActiveMediaSessionRegistry.allControllers
        for (ctrl in controllers) {
            val state = ctrl.playbackState?.state
            if (state != PlaybackState.STATE_PLAYING && state != PlaybackState.STATE_BUFFERING) {
                continue
            }
            val matchesExcept = when {
                exceptSource == AudioSource.OTHER && !exceptPackage.isNullOrBlank() ->
                    ctrl.packageName.equals(exceptPackage, ignoreCase = true)
                exceptSource != AudioSource.OTHER ->
                    exceptSource.matchesPackage(ctrl.packageName)
                else -> false
            }
            if (matchesExcept) continue
            try {
                val actions = ctrl.playbackState?.actions ?: 0L
                ctrl.transportControls.pause()
                if (actions != 0L && (actions and (PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)) == 0L) {
                    dispatchControllerMediaKey(ctrl, KeyEvent.KEYCODE_MEDIA_PAUSE)
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun dispatchNext(targetSource: AudioSource?, targetPackage: String?) {
        val controller = findController(targetSource, targetPackage)

        if (controller != null) {
            try {
                val playbackState = controller.playbackState
                val actions = playbackState?.actions ?: 0L
                if (playbackState == null || (actions != 0L && (actions and PlaybackState.ACTION_SKIP_TO_NEXT) == 0L)) {
                    if (dispatchControllerMediaKey(controller, KeyEvent.KEYCODE_MEDIA_NEXT)) {
                        return
                    }
                }
                controller.transportControls.skipToNext()
                return
            } catch (_: Exception) {
            }
        }
        wakeAndDispatch(targetSource, targetPackage, WakeCommand.Next)
    }

    override fun dispatchPrevious(targetSource: AudioSource?, targetPackage: String?) {
        val controller = findController(targetSource, targetPackage)

        if (controller != null) {
            try {
                val playbackState = controller.playbackState
                val actions = playbackState?.actions ?: 0L
                if (playbackState == null || (actions != 0L && (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) == 0L)) {
                    if (dispatchControllerMediaKey(controller, KeyEvent.KEYCODE_MEDIA_PREVIOUS)) {
                        return
                    }
                }
                controller.transportControls.skipToPrevious()
                return
            } catch (_: Exception) {
            }
        }
        wakeAndDispatch(targetSource, targetPackage, WakeCommand.Previous)
    }

    private fun dispatchControllerMediaKey(
        controller: android.media.session.MediaController,
        keyCode: Int
    ): Boolean {
        return try {
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
            val up = KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0)
            controller.dispatchMediaButtonEvent(down) && controller.dispatchMediaButtonEvent(up)
        } catch (_: Exception) {
            false
        }
    }

    override fun dispatchRewind30s(targetSource: AudioSource?, targetPackage: String?, stepMs: Long) {
        dispatchSkip(
            targetSource = targetSource,
            targetPackage = targetPackage,
            stepMs = stepMs,
            forward = false
        )
    }

    override fun dispatchFastForward30s(targetSource: AudioSource?, targetPackage: String?, stepMs: Long) {
        dispatchSkip(
            targetSource = targetSource,
            targetPackage = targetPackage,
            stepMs = stepMs,
            forward = true
        )
    }

    private fun dispatchSkip(
        targetSource: AudioSource?,
        targetPackage: String?,
        stepMs: Long,
        forward: Boolean
    ) {
        val controller = findController(targetSource, targetPackage)
        if (controller != null) {
            if (dispatchSkipToController(controller, targetSource, targetPackage, stepMs, forward)) {
                return
            }
        }
        wakeAndDispatch(targetSource, targetPackage, WakeCommand.Skip(stepMs, forward))
    }

    private fun dispatchSkipToController(
        controller: android.media.session.MediaController,
        targetSource: AudioSource?,
        targetPackage: String?,
        stepMs: Long,
        forward: Boolean
    ): Boolean {
        val adapter = MediaSourceAdapterRegistry.resolve(targetSource, controller.packageName ?: targetPackage)
        val state = controller.playbackState
        val actions = state?.actions ?: 0L
        val transport = controller.transportControls
        val customAction = findSkipCustomAction(state, forward)
        val actionFlag = if (forward) PlaybackState.ACTION_FAST_FORWARD else PlaybackState.ACTION_REWIND
        val supportsSeekTo = (actions and PlaybackState.ACTION_SEEK_TO) != 0L
        val supportsTransportSkip = (actions and actionFlag) != 0L
        val preferNativeSkip = adapter.preferNativeSkipAction || !supportsSeekTo

        if (preferNativeSkip) {
            if (customAction != null) {
                try {
                    transport.sendCustomAction(customAction, customAction.extras)
                    return true
                } catch (_: Exception) {}
            }
            if (supportsTransportSkip) {
                try {
                    if (forward) transport.fastForward() else transport.rewind()
                    return true
                } catch (_: Exception) {}
            }
        }

        if (supportsSeekTo) {
            try {
                val duration = controller.metadata?.getLong(android.media.MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                val currentPos = ActiveMediaSessionRegistry.computeLivePositionMs(state, duration)
                val targetPos = if (forward) {
                    if (duration > 0L) (currentPos + stepMs).coerceAtMost(duration) else currentPos + stepMs
                } else {
                    (currentPos - stepMs).coerceAtLeast(0L)
                }
                transport.seekTo(targetPos)
                return true
            } catch (_: Exception) {}
        }

        if (!preferNativeSkip) {
            if (customAction != null) {
                try {
                    transport.sendCustomAction(customAction, customAction.extras)
                    return true
                } catch (_: Exception) {}
            }
            if (supportsTransportSkip) {
                try {
                    if (forward) transport.fastForward() else transport.rewind()
                    return true
                } catch (_: Exception) {}
            }
        }

        val mediaKeyCode = if (forward) KeyEvent.KEYCODE_MEDIA_FAST_FORWARD else KeyEvent.KEYCODE_MEDIA_REWIND
        return dispatchControllerMediaKey(controller, mediaKeyCode)
    }

    override fun dispatchShuffle(
        targetSource: AudioSource?,
        targetPackage: String?,
        currentlyShuffled: Boolean
    ) {
        val controller = findController(targetSource, targetPackage)
        val pkg = controller?.packageName ?: resolveTargetPackage(targetSource, targetPackage)
        val adapter = MediaSourceAdapterRegistry.resolve(targetSource, pkg)
        if (!adapter.supportsShuffleCapability) return

        if (controller != null) {
            val customAction = adapter.findShuffleCustomAction(controller.playbackState)
            if (customAction != null) {
                try {
                    controller.transportControls.sendCustomAction(customAction, customAction.extras)
                    return
                } catch (_: Exception) {
                }
            }
        }
        val notifIntent = ActiveMediaSessionRegistry.findShuffleNotificationAction(pkg)?.actionIntent
        if (notifIntent != null) {
            try {
                notifIntent.send()
                return
            } catch (_: Exception) {
            }
        }
        if (controller == null) return
        // Fallback for MediaSessionCompat / Media3 sessions (e.g. Apple Music, Qobuz) via MediaControllerCompat
        try {
            val compatController = ActiveMediaSessionRegistry.getOrCreateCompatController(context, controller)
            val nextMode = if (currentlyShuffled) {
                PlaybackStateCompat.SHUFFLE_MODE_NONE
            } else {
                PlaybackStateCompat.SHUFFLE_MODE_ALL
            }
            withCompatReady(compatController) {
                compatController.transportControls.setShuffleMode(nextMode)
            }
        } catch (_: Exception) {
        }
    }

    private fun withCompatReady(
        compatController: MediaControllerCompat,
        action: () -> Unit
    ) {
        if (compatController.isSessionReady) {
            action()
            return
        }
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        var executed = false
        val callback = object : MediaControllerCompat.Callback() {
            override fun onSessionReady() {
                if (!executed) {
                    executed = true
                    try {
                        action()
                    } catch (_: Exception) {
                    }
                }
                compatController.unregisterCallback(this)
            }
        }
        compatController.registerCallback(callback, mainHandler)
        mainHandler.postDelayed({
            if (!executed) {
                executed = true
                try {
                    action()
                } catch (_: Exception) {
                }
            }
            try {
                compatController.unregisterCallback(callback)
            } catch (_: Exception) {
            }
        }, 150L)
    }

    override fun dispatchLike(targetSource: AudioSource?, targetPackage: String?, currentlyLiked: Boolean) {
        val controller = findController(targetSource, targetPackage)
        val pkg = controller?.packageName ?: resolveTargetPackage(targetSource, targetPackage)
        val adapter = MediaSourceAdapterRegistry.resolve(targetSource, pkg)
        if (!adapter.supportsLikeCapability) return

        if (controller != null) {
            val customAction = adapter.findLikeCustomAction(controller.playbackState)
            if (customAction != null) {
                try {
                    controller.transportControls.sendCustomAction(customAction, customAction.extras)
                    return
                } catch (_: Exception) {
                }
            }
        }
        val notifIntent = ActiveMediaSessionRegistry.findLikeNotificationAction(pkg)?.actionIntent
        if (notifIntent != null) {
            try {
                notifIntent.send()
                return
            } catch (_: Exception) {
            }
        }
        if (controller == null) return
        try {
            val ratingType = adapter.preferredRatingType(controller)
            val compatController = ActiveMediaSessionRegistry.getOrCreateCompatController(context, controller)
            if (compatController.isSessionReady) {
                val compatRating = when (ratingType) {
                    android.media.Rating.RATING_THUMB_UP_DOWN -> RatingCompat.newThumbRating(!currentlyLiked)
                    android.media.Rating.RATING_5_STARS -> RatingCompat.newStarRating(
                        RatingCompat.RATING_5_STARS,
                        if (currentlyLiked) 0f else 5f
                    )
                    else -> RatingCompat.newHeartRating(!currentlyLiked)
                }
                compatController.transportControls.setRating(compatRating)
            } else {
                val rating = when (ratingType) {
                    android.media.Rating.RATING_THUMB_UP_DOWN -> android.media.Rating.newThumbRating(!currentlyLiked)
                    android.media.Rating.RATING_5_STARS -> android.media.Rating.newStarRating(
                        android.media.Rating.RATING_5_STARS,
                        if (currentlyLiked) 0f else 5f
                    )
                    else -> android.media.Rating.newHeartRating(!currentlyLiked)
                }
                controller.transportControls.setRating(rating)
            }
        } catch (_: Exception) {
        }
    }

    private fun findSkipCustomAction(
        state: PlaybackState?,
        forward: Boolean
    ): PlaybackState.CustomAction? {
        val actions = state?.customActions ?: return null
        val keywords = if (forward) {
            listOf("forward", "ahead", "skip_forward", "jump_forward", "seek_forward", "fast_forward", "ff")
        } else {
            listOf("rewind", "replay", "backward", "back", "skip_back", "jump_back", "seek_back", "rw")
        }
        return actions.firstOrNull { custom ->
            val combined = "${custom.action} ${custom.name}".lowercase()
            !combined.contains("chapter") && keywords.any { combined.contains(it) }
        }
    }

    private inline fun dispatchToSession(
        source: AudioSource,
        action: (android.media.session.MediaController.TransportControls) -> Unit
    ): Boolean {
        return try {
            val controller = ActiveMediaSessionRegistry.getControllerForSource(source)
            if (controller != null) {
                action(controller.transportControls)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun getCurrentMusicVolume(): Int = try {
        audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 10
    } catch (_: Exception) {
        10
    }

    override fun getMaxMusicVolume(): Int = try {
        (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    } catch (_: Exception) {
        15
    }

    override fun setMusicVolume(level: Int, showSystemUi: Boolean) {
        try {
            val clamped = level.coerceIn(0, getMaxMusicVolume())
            val flags = if (showSystemUi) AudioManager.FLAG_SHOW_UI else 0
            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, flags)
        } catch (_: Exception) {
        }
    }

    override fun adjustMusicVolume(direction: Int, showSystemUi: Boolean): Int {
        try {
            val adj = when {
                direction > 0 -> AudioManager.ADJUST_RAISE
                direction < 0 -> AudioManager.ADJUST_LOWER
                else -> AudioManager.ADJUST_SAME
            }
            val flags = if (showSystemUi) AudioManager.FLAG_SHOW_UI else 0
            audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, adj, flags)
        } catch (_: Exception) {
        }
        return getCurrentMusicVolume()
    }

    override fun isSystemMusicActive(): Boolean = try {
        audioManager?.isMusicActive == true
    } catch (_: Exception) {
        false
    }

    override fun launchSourceApp(source: AudioSource, targetPackage: String?): Boolean {
        val intent = buildLaunchIntent(context, source, targetPackage)
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveTargetPackage(targetSource: AudioSource?, targetPackage: String?): String? {
        return resolveInstalledPackage(context, targetSource, targetPackage)
    }

    private fun sendTargetedMediaButtonBroadcast(pkg: String, keyCode: Int): Boolean {
        return try {
            val queryIntent = Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pkg)
            val receivers = context.packageManager.queryBroadcastReceivers(queryIntent, 0)
            if (receivers.isEmpty()) return false
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
            val up = KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0)
            for (receiver in receivers) {
                val comp = ComponentName(receiver.activityInfo.packageName, receiver.activityInfo.name)
                context.sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                    component = comp
                    putExtra(Intent.EXTRA_KEY_EVENT, down)
                })
                context.sendBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON).apply {
                    component = comp
                    putExtra(Intent.EXTRA_KEY_EVENT, up)
                })
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun dispatchGlobalMediaKey(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
        val up = KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0)
        try {
            audioManager?.dispatchMediaKeyEvent(down)
            audioManager?.dispatchMediaKeyEvent(up)
        } catch (_: Exception) {
        }
    }

    private fun sendMediaKeyEvent(keyCode: Int, targetSource: AudioSource?, targetPackage: String? = null) {
        val pkg = resolveTargetPackage(targetSource, targetPackage)
        if (!pkg.isNullOrBlank()) {
            sendTargetedMediaButtonBroadcast(pkg, keyCode)
            return
        }
        dispatchGlobalMediaKey(keyCode)
    }

    companion object {
        private const val KEYCODE_MEDIA_SKIP_BACKWARD = 273
        private const val KEYCODE_MEDIA_SKIP_FORWARD = 272

        fun resolveInstalledPackage(
            context: Context,
            source: AudioSource?,
            targetPackage: String? = null
        ): String? {
            if (source == null || source == AudioSource.OTHER) {
                return targetPackage?.takeIf { it.isNotBlank() }
            }
            if (!targetPackage.isNullOrBlank()) {
                return targetPackage
            }
            val pm = context.packageManager
            val aliases = source.packageAliases
            val installed = aliases.firstOrNull { alias ->
                try {
                    pm.getLaunchIntentForPackage(alias) != null
                } catch (_: Exception) {
                    false
                }
            }
            return installed ?: source.packageName.takeIf { it.isNotBlank() }
        }

        fun isSourceInstalled(context: Context, source: AudioSource, targetPackage: String? = null): Boolean {
            val candidates = if (source == AudioSource.OTHER) {
                listOfNotNull(targetPackage?.takeIf { it.isNotBlank() })
            } else if (!targetPackage.isNullOrBlank()) {
                listOf(targetPackage)
            } else {
                source.packageAliases
            }
            if (candidates.isEmpty()) return false
            return candidates.any { pkg ->
                try {
                    context.packageManager.getLaunchIntentForPackage(pkg) != null
                } catch (_: Exception) {
                    false
                }
            }
        }

        fun buildAudioOutputIntent(context: Context): Intent {
            val pm = context.packageManager
            val candidates = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(Intent(android.provider.Settings.Panel.ACTION_VOLUME))
                }
                add(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS))
                add(Intent(android.provider.Settings.ACTION_SOUND_SETTINGS))
            }
            for (intent in candidates) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val resolvable = try {
                    pm.resolveActivity(intent, 0) != null
                } catch (_: Exception) {
                    false
                }
                if (resolvable) return intent
            }
            return Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        fun openAudioOutputSwitcher(context: Context): Boolean {
            return try {
                context.startActivity(buildAudioOutputIntent(context))
                true
            } catch (_: Exception) {
                false
            }
        }

        fun buildLaunchIntent(context: Context, source: AudioSource, targetPackage: String? = null): Intent {
            val pm = context.packageManager
            val pkg = resolveInstalledPackage(context, source, targetPackage)
            val launch = if (!pkg.isNullOrBlank()) {
                try {
                    pm.getLaunchIntentForPackage(pkg)
                } catch (_: Exception) {
                    null
                }
            } else null
            if (launch != null) {
                return launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            if (!pkg.isNullOrBlank()) {
                val marketIntent = Intent(Intent.ACTION_VIEW, "market://details?id=$pkg".toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val canOpenMarket = try {
                    pm.resolveActivity(marketIntent, 0) != null
                } catch (_: Exception) {
                    false
                }
                if (canOpenMarket) {
                    return marketIntent
                }
                return Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$pkg".toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val fallbackUrl = if (source.webFallbackUrl.isNotBlank()) source.webFallbackUrl else "https://google.com"
            return Intent(Intent.ACTION_VIEW, fallbackUrl.toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
