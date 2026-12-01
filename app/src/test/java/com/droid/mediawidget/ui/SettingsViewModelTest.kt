package com.droid.mediawidget.ui

import com.droid.mediawidget.data.InMemoryPreferencesStore
import com.droid.mediawidget.data.WidgetSettingsRepository
import com.droid.mediawidget.domain.FakeMediaSystemBridge
import com.droid.mediawidget.domain.MediaPlaybackController
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.DeviceFormFactorProfile
import com.droid.mediawidget.model.WidgetElement
import com.droid.mediawidget.model.WidgetTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SettingsViewModelTest {

    private lateinit var settingsRepository: WidgetSettingsRepository
    private lateinit var playbackController: MediaPlaybackController
    private lateinit var viewModel: SettingsViewModel
    private var widgetSyncCount = 0

    @Before
    fun setUp() {
        val store = InMemoryPreferencesStore()
        settingsRepository = WidgetSettingsRepository(store)
        playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        widgetSyncCount = 0
        viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            playbackController = playbackController,
            onWidgetRefreshRequested = { widgetSyncCount++ }
        )
    }

    @Test
    fun selectTheme_updatesUiStateAndNotifiesWidget() {
        viewModel.selectTheme(WidgetTheme.LIQUID_GLASS)
        assertEquals(WidgetTheme.LIQUID_GLASS, viewModel.uiState.value.settings.theme)
        assertEquals(1, widgetSyncCount)

        viewModel.selectTheme(WidgetTheme.GREYSCALE)
        assertEquals(WidgetTheme.GREYSCALE, viewModel.uiState.value.settings.theme)
        assertEquals(2, widgetSyncCount)
    }

    @Test
    fun toggleAudioSource_updatesVisibleSourcesAndNotifiesWidget() {
        viewModel.setSourceEnabled(AudioSource.LIBBY, false)
        assertFalse(viewModel.uiState.value.settings.isSourceEnabled(AudioSource.LIBBY))
        assertEquals(
            AudioSource.entries.filter { it != AudioSource.OTHER && it != AudioSource.LIBBY },
            viewModel.uiState.value.settings.visibleSourcesOrder
        )
        assertEquals(1, widgetSyncCount)

        viewModel.setSourceEnabled(AudioSource.LIBBY, true)
        assertTrue(viewModel.uiState.value.settings.isSourceEnabled(AudioSource.LIBBY))
        assertEquals(2, widgetSyncCount)
    }

    @Test
    fun selectPreviewFormFactor_switchesBetweenPhoneZFold7AndGooglebookOS() {
        viewModel.selectPreviewFormFactor(DeviceFormFactorProfile.FOLDABLE_UNFOLDED)
        assertEquals(
            DeviceFormFactorProfile.FOLDABLE_UNFOLDED,
            viewModel.uiState.value.selectedPreviewProfile
        )

        viewModel.selectPreviewFormFactor(DeviceFormFactorProfile.GOOGLEBOOK_DESKTOP)
        assertEquals(
            DeviceFormFactorProfile.GOOGLEBOOK_DESKTOP,
            viewModel.uiState.value.selectedPreviewProfile
        )
    }

    @Test
    fun moveAndResetWidgetElement_updatesStateAndNotifiesWidget() {
        viewModel.moveWidgetElement(1, 3)
        assertEquals(
            listOf(
                WidgetElement.TRACK_INFO,
                WidgetElement.TRANSPORT_CONTROLS,
                WidgetElement.VOLUME_SLIDER,
                WidgetElement.PROGRESS_BAR,
                WidgetElement.SOURCE_LAUNCHERS
            ),
            viewModel.uiState.value.settings.normalizedElementOrder
        )
        assertEquals(1, widgetSyncCount)

        viewModel.resetWidgetElementOrder()
        assertEquals(WidgetElement.DEFAULT_ORDER, viewModel.uiState.value.settings.normalizedElementOrder)
        assertEquals(2, widgetSyncCount)
    }

    @Test
    fun moveAndResetAudioSource_updatesVisibleSourcesOrderAndNotifiesWidget() {
        viewModel.moveAudioSource(0, 2)
        assertEquals(AudioSource.LIBBY, viewModel.uiState.value.settings.visibleSourcesOrder[0])
        assertEquals(AudioSource.AUDIBLE, viewModel.uiState.value.settings.visibleSourcesOrder[1])
        assertEquals(AudioSource.SPOTIFY, viewModel.uiState.value.settings.visibleSourcesOrder[2])
        assertEquals(1, widgetSyncCount)

        viewModel.resetAudioSourceOrder()
        assertEquals(AudioSource.DEFAULT_ORDER, viewModel.uiState.value.settings.visibleSourcesOrder)
        assertEquals(2, widgetSyncCount)
    }

    @Test
    fun updateCustomColors_updatesStateAndTriggersWidgetSync() {
        val custom = com.droid.mediawidget.model.CustomThemeColors(
            backgroundArgb = 0xFF0A0B0C.toInt(),
            accentArgb = 0xFF1A2B3C.toInt(),
            buttonArgb = 0xFF2A3B4C.toInt(),
            textArgb = 0xFFF0F1F2.toInt()
        )
        viewModel.selectTheme(com.droid.mediawidget.model.WidgetTheme.CUSTOM)
        viewModel.updateCustomColors(custom)

        assertEquals(com.droid.mediawidget.model.WidgetTheme.CUSTOM, viewModel.uiState.value.settings.theme)
        assertEquals(custom, viewModel.uiState.value.settings.customColors)
        assertEquals(2, widgetSyncCount)
    }

    @Test
    fun refreshSessionDiagnostics_updatesSnapshotInUiState() {
        val sampleSnapshot = com.droid.mediawidget.service.SessionDiagnosticSnapshot(
            packageName = AudioSource.SPOTIFY.packageName,
            source = AudioSource.SPOTIFY,
            adapterName = "SpotifyAdapter",
            playbackState = 3,
            playbackStateLabel = "PLAYING",
            ratingType = 1,
            compatShuffleMode = 1,
            canShuffle = true,
            isShuffled = true,
            canLike = true,
            isLiked = true,
            customActions = listOf("TURN_SHUFFLE_OFF"),
            notificationActions = emptyList()
        )
        val diagVm = SettingsViewModel(
            settingsRepository = settingsRepository,
            playbackController = playbackController,
            sessionDiagnosticsProvider = { sampleSnapshot }
        )
        assertEquals(null, diagVm.uiState.value.sessionDiagnostics)
        diagVm.refreshSessionDiagnostics()
        assertEquals(sampleSnapshot, diagVm.uiState.value.sessionDiagnostics)
    }
}
