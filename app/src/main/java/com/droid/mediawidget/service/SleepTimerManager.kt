package com.droid.mediawidget.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.droid.mediawidget.data.PreferencesStore
import com.droid.mediawidget.domain.MediaPlaybackController
import com.droid.mediawidget.widget.MediaControlWidgetProvider
import kotlin.math.ceil

/**
 * Lightweight, wake-lock-free Sleep Timer backed by [PreferencesStore] and [AlarmManager].
 * Cycles through `Off -> 15m -> 30m -> 45m -> 60m -> Off` and pauses the active media source
 * when the countdown expires.
 */
object SleepTimerManager {

    val PRESETS_MINUTES: List<Int> = listOf(15, 30, 45, 60)

    const val KEY_SLEEP_TIMER_END_MS = "sleep_timer_end_epoch_ms"
    const val KEY_SLEEP_TIMER_PRESET_MINUTES = "sleep_timer_preset_minutes"
    private const val ALARM_REQUEST_CODE = 610

    fun getEndEpochMs(store: PreferencesStore): Long =
        store.getLong(KEY_SLEEP_TIMER_END_MS, 0L)

    fun getActivePresetMinutes(store: PreferencesStore, nowMs: Long = System.currentTimeMillis()): Int {
        if (getRemainingMs(store, nowMs) <= 0L) return 0
        return store.getInt(KEY_SLEEP_TIMER_PRESET_MINUTES, 0)
    }

    fun getRemainingMs(store: PreferencesStore, nowMs: Long = System.currentTimeMillis()): Long {
        val endMs = getEndEpochMs(store)
        if (endMs <= 0L) return 0L
        return (endMs - nowMs).coerceAtLeast(0L)
    }

    fun formatRemainingLabel(remainingMs: Long): String? {
        if (remainingMs <= 0L) return null
        val minutes = ceil(remainingMs / 60_000.0).toInt().coerceAtLeast(1)
        return "${minutes}m"
    }

    fun nextPresetMinutes(currentPreset: Int): Int {
        if (currentPreset <= 0) return PRESETS_MINUTES.first()
        val idx = PRESETS_MINUTES.indexOf(currentPreset)
        return if (idx < 0 || idx >= PRESETS_MINUTES.lastIndex) {
            0
        } else {
            PRESETS_MINUTES[idx + 1]
        }
    }

    fun cyclePreset(
        context: Context?,
        store: PreferencesStore,
        nowMs: Long = System.currentTimeMillis()
    ): Int {
        val currentPreset = getActivePresetMinutes(store, nowMs)
        val nextPreset = nextPresetMinutes(currentPreset)
        if (nextPreset <= 0) {
            cancel(context, store)
            return 0
        }
        val endMs = nowMs + nextPreset * 60_000L
        store.putLong(KEY_SLEEP_TIMER_END_MS, endMs)
        store.putInt(KEY_SLEEP_TIMER_PRESET_MINUTES, nextPreset)
        if (context != null) {
            scheduleAlarm(context, endMs)
        }
        return nextPreset
    }

    fun cancel(context: Context?, store: PreferencesStore) {
        store.putLong(KEY_SLEEP_TIMER_END_MS, 0L)
        store.putInt(KEY_SLEEP_TIMER_PRESET_MINUTES, 0)
        if (context != null) {
            cancelAlarm(context)
        }
    }

    fun handleExpired(
        context: Context?,
        store: PreferencesStore,
        playbackController: MediaPlaybackController
    ) {
        cancel(context, store)
        playbackController.pauseForSleepTimer()
    }

    private fun scheduleAlarm(context: Context, triggerAtMs: Long) {
        runCatching {
            val am = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = buildExpiredPendingIntent(context)
            am.cancel(pi)
            am.set(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        }
    }

    private fun cancelAlarm(context: Context) {
        runCatching {
            val am = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            am.cancel(buildExpiredPendingIntent(context))
        }
    }

    private fun buildExpiredPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context.applicationContext, MediaControlWidgetProvider::class.java).apply {
            action = MediaControlWidgetProvider.ACTION_SLEEP_TIMER_EXPIRED
        }
        return PendingIntent.getBroadcast(
            context.applicationContext,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
