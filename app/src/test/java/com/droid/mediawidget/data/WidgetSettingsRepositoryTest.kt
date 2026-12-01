package com.droid.mediawidget.data

import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.WidgetElement
import com.droid.mediawidget.model.WidgetTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WidgetSettingsRepositoryTest {

    private lateinit var storage: InMemoryPreferencesStore
    private lateinit var repository: WidgetSettingsRepository

    @Before
    fun setUp() {
        storage = InMemoryPreferencesStore()
        repository = WidgetSettingsRepository(storage)
    }

    @Test
    fun defaultSettings_hasSystemDefaultThemeAndAllSourcesEnabled() {
        val settings = repository.settingsState.value
        assertEquals(WidgetTheme.SYSTEM_DEFAULT, settings.theme)
        assertEquals(
            listOf(
                AudioSource.SPOTIFY,
                AudioSource.LIBBY,
                AudioSource.AUDIBLE,
                AudioSource.TIDAL,
                AudioSource.QOBUZ,
                AudioSource.YOUTUBE,
                AudioSource.YOUTUBE_MUSIC,
                AudioSource.APPLE_MUSIC,
                AudioSource.AMAZON_MUSIC,
                AudioSource.MUSICOLET
            ),
            settings.visibleSourcesOrder
        )
        AudioSource.entries.forEach { source ->
            assertTrue(settings.isSourceEnabled(source))
        }
    }

    @Test
    fun setTheme_updatesStateAndPersistsAcrossInstances() {
        repository.setTheme(WidgetTheme.LIQUID_GLASS)
        assertEquals(WidgetTheme.LIQUID_GLASS, repository.settingsState.value.theme)

        val reloaded = WidgetSettingsRepository(storage)
        assertEquals(WidgetTheme.LIQUID_GLASS, reloaded.settingsState.value.theme)

        reloaded.setTheme(WidgetTheme.GREYSCALE)
        assertEquals(WidgetTheme.GREYSCALE, reloaded.settingsState.value.theme)

        reloaded.setTheme(WidgetTheme.DYNAMIC)
        assertEquals(WidgetTheme.DYNAMIC, reloaded.settingsState.value.theme)
    }

    @Test
    fun setSourceEnabled_removesDisabledSourceAndPreservesEvenOrderOfRemainingSources() {
        val allExceptOther = AudioSource.entries.filter { it != AudioSource.OTHER }
        repository.setSourceEnabled(AudioSource.SPOTIFY, false)
        assertFalse(repository.settingsState.value.isSourceEnabled(AudioSource.SPOTIFY))
        assertEquals(
            allExceptOther.filter { it != AudioSource.SPOTIFY },
            repository.settingsState.value.visibleSourcesOrder
        )

        repository.setSourceEnabled(AudioSource.LIBBY, false)
        assertEquals(
            allExceptOther.filter { it != AudioSource.SPOTIFY && it != AudioSource.LIBBY },
            repository.settingsState.value.visibleSourcesOrder
        )

        // Verify persistence
        val reloaded = WidgetSettingsRepository(storage)
        assertEquals(
            allExceptOther.filter { it != AudioSource.SPOTIFY && it != AudioSource.LIBBY },
            reloaded.settingsState.value.visibleSourcesOrder
        )

        // Re-enable Spotify
        reloaded.setSourceEnabled(AudioSource.SPOTIFY, true)
        assertEquals(
            allExceptOther.filter { it != AudioSource.LIBBY },
            reloaded.settingsState.value.visibleSourcesOrder
        )
    }

    @Test
    fun moveElement_updatesOrderPersistsAndResets() {
        assertEquals(WidgetElement.DEFAULT_ORDER, repository.settingsState.value.normalizedElementOrder)

        repository.moveElement(0, 2)
        val expectedOrder = listOf(
            WidgetElement.PROGRESS_BAR,
            WidgetElement.TRANSPORT_CONTROLS,
            WidgetElement.TRACK_INFO,
            WidgetElement.VOLUME_SLIDER,
            WidgetElement.SOURCE_LAUNCHERS
        )
        assertEquals(expectedOrder, repository.settingsState.value.normalizedElementOrder)

        val reloaded = WidgetSettingsRepository(storage)
        assertEquals(expectedOrder, reloaded.settingsState.value.normalizedElementOrder)

        reloaded.resetElementOrder()
        assertEquals(WidgetElement.DEFAULT_ORDER, reloaded.settingsState.value.normalizedElementOrder)
    }

    @Test
    fun moveSource_updatesVisibleSourcesOrderPersistsAndResets() {
        assertEquals(AudioSource.DEFAULT_ORDER, repository.settingsState.value.normalizedSourceOrder)

        repository.moveSource(0, 2) // Move Spotify to index 2 (after Libby, Audible)
        val expected = listOf(
            AudioSource.LIBBY,
            AudioSource.AUDIBLE,
            AudioSource.SPOTIFY,
            AudioSource.TIDAL,
            AudioSource.QOBUZ,
            AudioSource.YOUTUBE,
            AudioSource.YOUTUBE_MUSIC,
            AudioSource.APPLE_MUSIC,
            AudioSource.AMAZON_MUSIC,
            AudioSource.MUSICOLET
        )
        assertEquals(expected, repository.settingsState.value.visibleSourcesOrder)

        val reloaded = WidgetSettingsRepository(storage)
        assertEquals(expected, reloaded.settingsState.value.visibleSourcesOrder)

        reloaded.resetSourceOrder()
        assertEquals(AudioSource.DEFAULT_ORDER, reloaded.settingsState.value.visibleSourcesOrder)
    }

    @Test
    fun setCustomColors_persistsBackgroundAccentButtonAndTextColors() {
        val custom = com.droid.mediawidget.model.CustomThemeColors(
            backgroundArgb = 0xFF112233.toInt(),
            accentArgb = 0xFF445566.toInt(),
            buttonArgb = 0xFF778899.toInt(),
            textArgb = 0xFFAABBCC.toInt()
        )
        repository.setTheme(com.droid.mediawidget.model.WidgetTheme.CUSTOM)
        repository.setCustomColors(custom)

        val reloaded = WidgetSettingsRepository(storage)
        assertEquals(com.droid.mediawidget.model.WidgetTheme.CUSTOM, reloaded.settingsState.value.theme)
        assertEquals(custom, reloaded.settingsState.value.customColors)

        reloaded.resetCustomColors()
        assertEquals(com.droid.mediawidget.model.CustomThemeColors(), reloaded.settingsState.value.customColors)
    }

    @Test
    fun layoutThemeSourcesAndControlsPreferences_persistAccurately() {
        repository.setTheme(WidgetTheme.ALBUM_ART)
        repository.setElementVisible(WidgetElement.PROGRESS_BAR, false)
        repository.setElementVisible(WidgetElement.SOURCE_LAUNCHERS, false)
        repository.setShowSettingsButton(false)
        repository.setCornerRadiusDp(12)
        repository.setBackdropOpacityPercent(65)
        repository.setUseBlurredArtworkBackdrop(true)
        repository.setShowInstalledSourcesOnly(true)
        repository.setCustomAppEnabled("au.com.shiftyjelly.pocketcasts", true)
        repository.setEnableShuffleButton(true)
        repository.setEnableLikeButton(true)
        repository.setSkipIntervalOverrideSeconds(60)

        val reloaded = WidgetSettingsRepository(storage).settingsState.value
        assertEquals(WidgetTheme.ALBUM_ART, reloaded.theme)
        assertFalse(reloaded.isElementVisible(WidgetElement.PROGRESS_BAR))
        assertFalse(reloaded.isElementVisible(WidgetElement.SOURCE_LAUNCHERS))
        assertTrue(reloaded.isElementVisible(WidgetElement.TRACK_INFO))
        assertFalse(reloaded.showSettingsButton)
        assertEquals(12, reloaded.cornerRadiusDp)
        assertEquals(65, reloaded.backdropOpacityPercent)
        assertTrue(reloaded.useBlurredArtworkBackdrop)
        assertTrue(reloaded.showInstalledSourcesOnly)
        assertTrue(reloaded.isCustomAppEnabled("au.com.shiftyjelly.pocketcasts"))
        assertTrue(reloaded.enableShuffleButton)
        assertTrue(reloaded.enableLikeButton)
        assertEquals(60, reloaded.skipIntervalOverrideSeconds)
        assertEquals(60, reloaded.effectiveSkipSeconds(AudioSource.YOUTUBE))

        // Guard: cannot hide the final remaining non-volume section
        repository.setElementVisible(WidgetElement.TRACK_INFO, false)
        repository.setElementVisible(WidgetElement.TRANSPORT_CONTROLS, false)
        assertTrue(
            "At least one section must stay visible",
            repository.settingsState.value.visibleElementOrder.any { it != WidgetElement.VOLUME_SLIDER }
        )
    }
}
