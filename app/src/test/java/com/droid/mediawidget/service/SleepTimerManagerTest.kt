package com.droid.mediawidget.service

import com.droid.mediawidget.data.InMemoryPreferencesStore
import com.droid.mediawidget.domain.FakeMediaSystemBridge
import com.droid.mediawidget.domain.MediaPlaybackController
import com.droid.mediawidget.model.AudioSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerManagerTest {

    @Test
    fun cyclePreset_cycles15_30_45_60_thenOff() {
        val store = InMemoryPreferencesStore()
        val now = 1_000_000L

        assertEquals(0L, SleepTimerManager.getRemainingMs(store, now))
        assertNull(SleepTimerManager.formatRemainingLabel(0L))

        assertEquals(15, SleepTimerManager.cyclePreset(null, store, now))
        assertEquals(15 * 60_000L, SleepTimerManager.getRemainingMs(store, now))
        assertEquals("15m", SleepTimerManager.formatRemainingLabel(SleepTimerManager.getRemainingMs(store, now)))

        assertEquals(30, SleepTimerManager.cyclePreset(null, store, now))
        assertEquals("30m", SleepTimerManager.formatRemainingLabel(SleepTimerManager.getRemainingMs(store, now)))

        assertEquals(45, SleepTimerManager.cyclePreset(null, store, now))
        assertEquals("45m", SleepTimerManager.formatRemainingLabel(SleepTimerManager.getRemainingMs(store, now)))

        assertEquals(60, SleepTimerManager.cyclePreset(null, store, now))
        assertEquals("60m", SleepTimerManager.formatRemainingLabel(SleepTimerManager.getRemainingMs(store, now)))

        // Next tap turns timer off
        assertEquals(0, SleepTimerManager.cyclePreset(null, store, now))
        assertEquals(0L, SleepTimerManager.getRemainingMs(store, now))
        assertNull(SleepTimerManager.formatRemainingLabel(SleepTimerManager.getRemainingMs(store, now)))
    }

    @Test
    fun handleExpired_cancelsTimerAndPausesActivePlayback() {
        val store = InMemoryPreferencesStore()
        val bridge = FakeMediaSystemBridge()
        val controller = MediaPlaybackController(bridge, store)
        controller.onExternalMediaBroadcast(
            title = "Chapter 12",
            artist = "Author",
            album = "Audiobook",
            durationMs = 600_000L,
            positionMs = 120_000L,
            isPlaying = true,
            source = AudioSource.AUDIBLE
        )
        bridge.musicActive = true

        val now = 2_000_000L
        SleepTimerManager.cyclePreset(null, store, now)
        assertTrue(SleepTimerManager.getRemainingMs(store, now) > 0L)

        SleepTimerManager.handleExpired(null, store, controller)

        assertEquals(0L, SleepTimerManager.getRemainingMs(store, now))
        assertEquals(1, bridge.pauseCallCount)
        assertEquals(AudioSource.AUDIBLE, bridge.lastPausedSource)
        assertFalse(controller.mediaState.value.isPlaying)
    }
}
