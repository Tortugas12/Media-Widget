package com.droid.mediawidget.service

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.droid.mediawidget.data.SharedPreferencesStore
import com.droid.mediawidget.domain.AndroidMediaSystemBridge
import com.droid.mediawidget.domain.MediaPlaybackController
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.widget.MediaControlWidgetProvider

/**
 * System-bound NotificationListenerService + MediaSessionManager listener + Real-time Volume
 * observer. Ensures that:
 * 1. The widget always displays the exact Title, Artist, Album, Cover Art, and Progress Bar of
 *    whatever is currently playing on the device (Spotify, Libby, Audible, etc.).
 * 2. The widget's Volume Slider always matches the device's real `STREAM_MUSIC` volume even when
 *    changed outside the app via physical volume buttons or the Android System UI.
 */
class MediaSessionListenerService : NotificationListenerService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaSessionManager: MediaSessionManager? = null
    private var observedController: MediaController? = null
    private var lastObservedVolume: Int = -1
    private var lastTickSecond: Long = -1L
    private var screenReceiverRegistered: Boolean = false

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    mainHandler.removeCallbacks(progressTickRunnable)
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    lastTickSecond = -1L
                    observedController?.let { controller ->
                        ActiveMediaSessionRegistry.extractAndPersistControllerState(applicationContext, controller)
                        MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
                        scheduleProgressTickIfNeeded(controller.playbackState)
                    } ?: refreshSessions()
                }
            }
        }
    }

    private fun isDeviceInteractive(): Boolean {
        return try {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isInteractive ?: true
        } catch (_: Exception) {
            true
        }
    }

    private val prefsChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == MediaPlaybackController.KEY_ACTIVE_SOURCE || key == MediaPlaybackController.KEY_CUSTOM_PKG) {
            mainHandler.post {
                mainHandler.removeCallbacks(progressTickRunnable)
                runCatching { observedController?.unregisterCallback(controllerCallback) }
                observedController = null
                refreshSessions()
            }
        }
    }

    private val postCommandSyncRunnable = Runnable {
        runCatching {
            ActiveMediaSessionRegistry.syncFromActiveSessions(applicationContext)
            MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
        }
    }

    private fun scheduleSyncInternal(delayMs: Long) {
        mainHandler.removeCallbacks(postCommandSyncRunnable)
        mainHandler.postDelayed(postCommandSyncRunnable, delayMs)
    }

    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            ActiveMediaSessionRegistry.allControllers = controllers.orEmpty()
            attachToBestController(controllers.orEmpty())
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            observedController?.let {
                ActiveMediaSessionRegistry.extractAndPersistControllerState(applicationContext, it)
                MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
            }
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            observedController?.let {
                ActiveMediaSessionRegistry.extractAndPersistControllerState(applicationContext, it)
                MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
                scheduleProgressTickIfNeeded(state)
            }
        }

        override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) {
            syncVolumeAndRefreshWidget()
        }

        override fun onExtrasChanged(extras: android.os.Bundle?) {
            observedController?.let {
                ActiveMediaSessionRegistry.extractAndPersistControllerState(applicationContext, it)
                MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
            }
        }

        override fun onSessionDestroyed() {
            refreshSessions()
        }
    }

    private val progressTickRunnable = object : Runnable {
        override fun run() {
            if (!isDeviceInteractive()) return
            val controller = observedController
            val state = controller?.playbackState
            if (controller != null && state?.state == PlaybackState.STATE_PLAYING) {
                val duration = controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                val livePosSec = ActiveMediaSessionRegistry.computeLivePositionMs(state, duration) / 1000L
                if (livePosSec != lastTickSecond) {
                    lastTickSecond = livePosSec
                    ActiveMediaSessionRegistry.extractAndPersistControllerState(applicationContext, controller)
                    MediaControlWidgetProvider.requestProgressOnlyUpdate(applicationContext)
                }
                mainHandler.postDelayed(this, 2000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        SystemVolumeObserver.register(applicationContext)
        applicationContext
            .getSharedPreferences(SharedPreferencesStore.PREFS_NAME, Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(prefsChangeListener)
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenStateReceiver, filter)
            }
            screenReceiverRegistered = true
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
        SystemVolumeObserver.register(applicationContext)
        setupMediaSessionListener()
        inspectActiveMediaNotifications()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn != null) {
            if (sbn.notification?.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) {
                ActiveMediaSessionRegistry.updateNotificationActions(sbn.packageName, sbn.notification?.actions)
            }
            extractFromStatusBarNotification(sbn)
        }
        refreshSessions()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn?.notification?.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) {
            ActiveMediaSessionRegistry.updateNotificationActions(sbn.packageName, null)
        }
        refreshSessions()
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        mainHandler.removeCallbacks(progressTickRunnable)
        mainHandler.removeCallbacks(postCommandSyncRunnable)
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenStateReceiver) }
            screenReceiverRegistered = false
        }
        runCatching {
            applicationContext
                .getSharedPreferences(SharedPreferencesStore.PREFS_NAME, Context.MODE_PRIVATE)
                .unregisterOnSharedPreferenceChangeListener(prefsChangeListener)
        }
        try {
            observedController?.unregisterCallback(controllerCallback)
            mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun setupMediaSessionListener() {
        try {
            val mgr = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            mediaSessionManager = mgr
            val component = ComponentName(this, MediaSessionListenerService::class.java)
            mgr.addOnActiveSessionsChangedListener(activeSessionsListener, component, mainHandler)
            val initialControllers = mgr.getActiveSessions(component).orEmpty()
            ActiveMediaSessionRegistry.allControllers = initialControllers
            attachToBestController(initialControllers)
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun refreshSessions() {
        try {
            val component = ComponentName(this, MediaSessionListenerService::class.java)
            val controllers = mediaSessionManager?.getActiveSessions(component).orEmpty()
            ActiveMediaSessionRegistry.allControllers = controllers
            if (controllers.isNotEmpty()) {
                attachToBestController(controllers)
            } else {
                inspectActiveMediaNotifications()
            }
        } catch (_: Exception) {
        }
    }

    private fun attachToBestController(controllers: List<MediaController>) {
        val store = SharedPreferencesStore(applicationContext)
        val preferredSource = AudioSource.fromId(store.getString(MediaPlaybackController.KEY_ACTIVE_SOURCE, AudioSource.SPOTIFY.id))
        val preferredPackage = store.getString(MediaPlaybackController.KEY_CUSTOM_PKG, "")
            .takeIf { it.isNotEmpty() }
        val switchedAwayTime = store.getLong(MediaPlaybackController.KEY_SWITCHED_AWAY_TIME, 0L)
        val inSwitchGracePeriod = (System.currentTimeMillis() - switchedAwayTime) <
            MediaPlaybackController.SOURCE_SWITCH_GRACE_PERIOD_MS
        val best = ActiveMediaSessionRegistry.selectBestController(
            controllers = controllers,
            preferredSource = preferredSource,
            inSwitchGracePeriod = inSwitchGracePeriod,
            preferredPackage = preferredPackage
        )
        if (observedController?.sessionToken != best?.sessionToken) {
            try {
                observedController?.unregisterCallback(controllerCallback)
            } catch (_: Exception) {
            }
            observedController = best
            ActiveMediaSessionRegistry.activeController = best
            best?.registerCallback(controllerCallback, mainHandler)
        }
        if (best != null) {
            ActiveMediaSessionRegistry.extractAndPersistControllerState(applicationContext, best)
            MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
            scheduleProgressTickIfNeeded(best.playbackState)
        }
    }

    private fun inspectActiveMediaNotifications() {
        try {
            val sbns = activeNotifications ?: return
            for (sbn in sbns) {
                if (extractFromStatusBarNotification(sbn)) break
            }
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun extractFromStatusBarNotification(sbn: StatusBarNotification): Boolean {
        val extras = sbn.notification?.extras ?: return false
        val token = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION, MediaSession.Token::class.java)
        } else {
            extras.getParcelable(Notification.EXTRA_MEDIA_SESSION) as? MediaSession.Token
        } ?: return false
        ActiveMediaSessionRegistry.updateNotificationActions(sbn.packageName, sbn.notification?.actions)

        return try {
            val controller = MediaController(applicationContext, token)
            val notifSource = AudioSource.fromPackageName(sbn.packageName)
            val store = SharedPreferencesStore(applicationContext)
            val currentActiveSource = AudioSource.fromId(store.getString(MediaPlaybackController.KEY_ACTIVE_SOURCE, AudioSource.SPOTIFY.id))
            val currentActivePkg = store.getString(MediaPlaybackController.KEY_CUSTOM_PKG, "")
                .takeIf { it.isNotEmpty() }
            val isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING

            val switchedAwayId = store.getString(MediaPlaybackController.KEY_SWITCHED_AWAY_SOURCE, "").takeIf { it.isNotEmpty() }
            val switchedAwaySource = AudioSource.fromIdOrNull(switchedAwayId)
            val switchedAwayPkg = store.getString(MediaPlaybackController.KEY_SWITCHED_AWAY_PKG, "").takeIf { it.isNotEmpty() }
            val switchedAwayTime = store.getLong(MediaPlaybackController.KEY_SWITCHED_AWAY_TIME, 0L)
            val sinceSwitch = System.currentTimeMillis() - switchedAwayTime
            val matchesSwitchedAway = switchedAwaySource != null &&
                notifSource == switchedAwaySource &&
                (switchedAwaySource != AudioSource.OTHER ||
                    switchedAwayPkg == null ||
                    switchedAwayPkg.equals(sbn.packageName, ignoreCase = true))
            if (matchesSwitchedAway && sinceSwitch < MediaPlaybackController.SOURCE_SWITCH_GRACE_PERIOD_MS) {
                return false
            }

            val isPreferredNotif = when {
                notifSource == null -> false
                currentActiveSource == AudioSource.OTHER && !currentActivePkg.isNullOrBlank() ->
                    sbn.packageName.equals(currentActivePkg, ignoreCase = true)
                else -> notifSource == currentActiveSource
            }
            if (notifSource != null && !isPreferredNotif && !isPlaying) {
                return false
            }

            // Do not blindly overwrite activeController when MediaSessionManager already has an
            // actively playing session for the preferred source.
            val existingPreferredPlaying = ActiveMediaSessionRegistry.allControllers.any { ctrl ->
                val state = ctrl.playbackState?.state
                val ctrlPlaying = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
                if (!ctrlPlaying) return@any false
                if (currentActiveSource == AudioSource.OTHER && !currentActivePkg.isNullOrBlank()) {
                    ctrl.packageName.equals(currentActivePkg, ignoreCase = true)
                } else {
                    currentActiveSource.matchesPackage(ctrl.packageName)
                }
            }
            if (existingPreferredPlaying && !isPreferredNotif) {
                return false
            }

            val notifTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            val notifArtist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            val notifAlbum = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            val largeIconBitmap: Bitmap? = sbn.notification.getLargeIcon()?.loadDrawable(applicationContext)
                ?.let { drawable -> (drawable as? BitmapDrawable)?.bitmap }

            if (!existingPreferredPlaying || isPreferredNotif) {
                ActiveMediaSessionRegistry.activeController = controller
            }
            ActiveMediaSessionRegistry.extractAndPersistControllerState(
                context = applicationContext,
                controller = controller,
                fallbackTitle = notifTitle,
                fallbackArtist = notifArtist,
                fallbackAlbum = notifAlbum,
                fallbackArtwork = largeIconBitmap
            )
            MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun scheduleProgressTickIfNeeded(state: PlaybackState?) {
        mainHandler.removeCallbacks(progressTickRunnable)
        if (state?.state == PlaybackState.STATE_PLAYING && isDeviceInteractive()) {
            mainHandler.postDelayed(progressTickRunnable, 2000L)
        }
    }

    private fun syncVolumeAndRefreshWidget() {
        val bridge = AndroidMediaSystemBridge(applicationContext)
        val currentVol = bridge.getCurrentMusicVolume()
        if (currentVol != lastObservedVolume) {
            lastObservedVolume = currentVol
            val store = SharedPreferencesStore(applicationContext)
            val playbackController = MediaPlaybackController(bridge, store)
            playbackController.syncSystemAudioState()
            MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
        }
    }

    companion object {
        @Volatile
        private var activeInstance: MediaSessionListenerService? = null

        /**
         * Coalesces and schedules a post-command session sync onto the system-bound
         * [MediaSessionListenerService]'s handler when running. Returns `true` if scheduled,
         * or `false` if the service is not currently bound.
         */
        fun schedulePostCommandSync(delayMs: Long = 300L): Boolean {
            val instance = activeInstance ?: return false
            instance.scheduleSyncInternal(delayMs)
            return true
        }
    }
}
