package com.droid.mediawidget.widget

import com.droid.mediawidget.model.DeviceFormFactorProfile
import com.droid.mediawidget.model.MediaTrackState
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.WidgetElement
import com.droid.mediawidget.model.WidgetSizeTier
import org.junit.Assert.assertEquals
import org.junit.Test

class FormFactorLayoutResolverTest {

    @Test
    fun resolveFormFactor_resolvesUniversalProfileForAllDimensions() {
        assertEquals(
            DeviceFormFactorProfile.UNIVERSAL,
            FormFactorLayoutResolver.resolveProfile(minWidthDp = 240, minHeightDp = 130)
        )
        assertEquals(
            DeviceFormFactorProfile.UNIVERSAL,
            FormFactorLayoutResolver.resolveProfile(minWidthDp = 340, minHeightDp = 180)
        )
        assertEquals(
            DeviceFormFactorProfile.UNIVERSAL,
            FormFactorLayoutResolver.resolveProfile(minWidthDp = 500, minHeightDp = 220)
        )
        assertEquals(
            DeviceFormFactorProfile.UNIVERSAL,
            FormFactorLayoutResolver.resolveProfile(minWidthDp = 640, minHeightDp = 240)
        )
    }

    @Test
    fun mediaTrackState_formatsDurationAndCalculatesProgressAccurately() {
        val track = MediaTrackState(
            title = "Project Hail Mary",
            artist = "Andy Weir (Narrated by Ray Porter)",
            album = "Audible Studios",
            isPlaying = true,
            positionMs = 95_000L,
            durationMs = 190_000L,
            volumeLevel = 12,
            maxVolumeLevel = 15,
            isMuted = false,
            activeSource = AudioSource.AUDIBLE
        )

        assertEquals(50, track.progressPercent)
        assertEquals(80, track.volumePercent)
        assertEquals("01:35", track.formattedPosition)
        assertEquals("03:10", track.formattedDuration)
    }

    @Test
    fun resolveSizeTier_andFilterElements_adaptsCompactStandardAndExpandedHeights() {
        assertEquals(WidgetSizeTier.COMPACT_BAR, FormFactorLayoutResolver.resolveSizeTier(320, 96))
        assertEquals(WidgetSizeTier.STANDARD, FormFactorLayoutResolver.resolveSizeTier(320, 170))
        assertEquals(WidgetSizeTier.EXPANDED, FormFactorLayoutResolver.resolveSizeTier(360, 240))
        assertEquals(WidgetSizeTier.EXPANDED, FormFactorLayoutResolver.resolveSizeTier(0, 0))

        val compactElements = FormFactorLayoutResolver.filterElementsForTier(
            WidgetElement.DEFAULT_ORDER,
            WidgetSizeTier.COMPACT_BAR
        )
        assertEquals(
            listOf(WidgetElement.TRACK_INFO, WidgetElement.TRANSPORT_CONTROLS),
            compactElements
        )

        assertEquals(1, FormFactorLayoutResolver.maxVisibleSourceRowsForHeight(160))
        assertEquals(2, FormFactorLayoutResolver.maxVisibleSourceRowsForHeight(220))
    }
}
