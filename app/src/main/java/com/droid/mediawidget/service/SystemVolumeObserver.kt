package com.droid.mediawidget.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.droid.mediawidget.widget.MediaControlWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Observes changes made outside the app while its process is alive: media volume (hardware
 * buttons, System UI), track broadcasts from players that publish them (e.g. Spotify), and
 * system theme changes. Every step is guarded so a failure here can never crash the app.
 */
object SystemVolumeObserver {

    @Volatile
    private var isRegistered = false

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _liveVolumeState = MutableStateFlow(-1)
    val liveVolumeState: StateFlow<Int> = _liveVolumeState.asStateFlow()

    private val broadcastActions = listOf(
        MediaControlWidgetProvider.ACTION_ANDROID_META_CHANGED,
        MediaControlWidgetProvider.ACTION_ANDROID_PLAYSTATE_CHANGED,
        MediaControlWidgetProvider.ACTION_SPOTIFY_META_CHANGED,
        MediaControlWidgetProvider.ACTION_SPOTIFY_PLAYSTATE_CHANGED
    )

    fun register(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            _liveVolumeState.value = MediaControlWidgetProvider.currentSystemVolume(appContext)
        }
        if (isRegistered) return
        synchronized(this) {
            if (isRegistered) return
            isRegistered = true
        }

        runCatching {
            val filter = IntentFilter().apply {
                addAction("android.media.VOLUME_CHANGED_ACTION")
                addAction("android.media.STREAM_MUTE_CHANGED_ACTION")
                addAction(Intent.ACTION_CONFIGURATION_CHANGED)
                broadcastActions.forEach { addAction(it) }
            }
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    runCatching {
                        if (intent?.action in broadcastActions) {
                            MediaControlWidgetProvider.applyExternalMediaBroadcast(appContext, intent!!)
                        }
                        onSystemChanged(appContext)
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                appContext.registerReceiver(receiver, filter)
            }
        }

        runCatching {
            appContext.contentResolver.registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                object : ContentObserver(mainHandler) {
                    override fun onChange(selfChange: Boolean) {
                        runCatching { onSettingsDbChanged(appContext) }
                    }
                }
            )
        }
    }

    /**
     * Triggered by [Settings.System] changes (brightness, timeout, volume, etc.).
     * Only requests a widget redraw when the media volume actually changed.
     */
    fun onSettingsDbChanged(context: Context) {
        val appContext = context.applicationContext
        val vol = MediaControlWidgetProvider.currentSystemVolume(appContext)
        if (vol != _liveVolumeState.value) {
            _liveVolumeState.value = vol
            MediaControlWidgetProvider.requestWidgetUpdate(appContext)
        }
    }

    fun onSystemChanged(context: Context) {
        val appContext = context.applicationContext
        val vol = MediaControlWidgetProvider.currentSystemVolume(appContext)
        if (vol != _liveVolumeState.value) {
            _liveVolumeState.value = vol
        }
        MediaControlWidgetProvider.requestWidgetUpdate(appContext)
    }
}
