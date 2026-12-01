package com.droid.mediawidget.ui

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w480dp-h1200dp")
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class SettingsScreenUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun settingsScreen_switchesThemesAndTogglesAudioSourcesDynamically() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        val viewModel = SettingsViewModel(settingsRepo, playbackController)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        // Verify initial theme & all 4 audio source buttons in preview
                composeTestRule.onNodeWithTag("preview_source_btn_spotify").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("preview_source_btn_libby").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("preview_source_btn_audible").performScrollTo().assertIsDisplayed()

        // Select Frosted Glass theme
        composeTestRule.onNodeWithTag("theme_option_liquid_glass")
            .performScrollTo()
            .performClick()
        assertEquals(WidgetTheme.LIQUID_GLASS, viewModel.uiState.value.settings.theme)

        // Select Monochrome Greyscale theme
        composeTestRule.onNodeWithTag("theme_option_greyscale")
            .performScrollTo()
            .performClick()
        assertEquals(WidgetTheme.GREYSCALE, viewModel.uiState.value.settings.theme)

        // Switch to Sources tab and toggle off Spotify and Libby in settings
        composeTestRule.onNodeWithTag("settings_tab_sources")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("source_row_spotify")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("source_row_libby")
            .performScrollTo()
            .performClick()

        assertFalse(viewModel.uiState.value.settings.isSourceEnabled(AudioSource.SPOTIFY))
        assertFalse(viewModel.uiState.value.settings.isSourceEnabled(AudioSource.LIBBY))
        assertEquals(
            AudioSource.entries.filter {
                it != AudioSource.OTHER && it != AudioSource.SPOTIFY && it != AudioSource.LIBBY
            },
            viewModel.uiState.value.settings.visibleSourcesOrder
        )
    }

    @Test
    fun settingsScreen_livePreviewTransportAnd30sSeekControlsWork() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val bridge = FakeMediaSystemBridge()
        val playbackController = MediaPlaybackController(bridge, store)
        val viewModel = SettingsViewModel(settingsRepo, playbackController)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        val initialPos = viewModel.uiState.value.mediaState.positionMs

        // Click +30s fast forward on live widget preview
        composeTestRule.onNodeWithTag("preview_btn_fast_forward_30")
            .performScrollTo()
            .performClick()
        assertEquals(initialPos + 30_000L, viewModel.uiState.value.mediaState.positionMs)

        // Click -30s rewind on live widget preview
        composeTestRule.onNodeWithTag("preview_btn_rewind_30")
            .performScrollTo()
            .performClick()
        assertEquals(initialPos, viewModel.uiState.value.mediaState.positionMs)

        // Click Play/Pause
        composeTestRule.onNodeWithTag("preview_btn_play_pause")
            .performScrollTo()
            .performClick()
        assertEquals(1, bridge.playPauseCallCount)

        composeTestRule.onNodeWithTag("preview_btn_volume_slider_toggle")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.onNodeWithTag("preview_volume_bar")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun settingsScreen_volumeButtonsTapAndHoldStep() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        val viewModel = SettingsViewModel(settingsRepo, playbackController)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        val startLevel = viewModel.uiState.value.mediaState.volumeLevel

        // Expand full volume slider via arrow toggle
        composeTestRule.onNodeWithTag("preview_btn_volume_slider_toggle").performScrollTo().performClick()
        assertEquals(true, viewModel.uiState.value.settings.isVolumeSliderExpanded)

        composeTestRule.onNodeWithTag("preview_btn_volume_up").performScrollTo().performClick()
        assertEquals(startLevel + 1, viewModel.uiState.value.mediaState.volumeLevel)

        composeTestRule.onNodeWithTag("preview_btn_volume_down").performScrollTo().performClick()
        assertEquals(startLevel, viewModel.uiState.value.mediaState.volumeLevel)

        // Hold "+" for ~2.1s: +1 step on press, then +1 step at 1s and +1 step at 2s = +3 steps
        composeTestRule.onNodeWithTag("preview_btn_volume_up").performTouchInput { down(center) }
        composeTestRule.mainClock.advanceTimeBy(2_100L)
        composeTestRule.onNodeWithTag("preview_btn_volume_up").performTouchInput { up() }
        assertEquals(startLevel + 3, viewModel.uiState.value.mediaState.volumeLevel)
    }

    @Test
    @Config(sdk = [34], application = Application::class, qualifiers = "w840dp-h900dp")
    fun settingsScreen_wideScreenZFold7AndGooglebookOS_rendersTwoPaneLayout() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        val viewModel = SettingsViewModel(settingsRepo, playbackController)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        composeTestRule.onNodeWithTag("live_widget_preview_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("theme_option_liquid_glass").assertIsDisplayed()
    }

    @Test
    fun settingsScreen_dragAndDropReordersWidgetElementsAndResetRestoresDefault() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        val viewModel = SettingsViewModel(settingsRepo, playbackController)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        // Long-press and drag progress_bar down past transport_controls
        composeTestRule.onNodeWithTag("preview_element_progress_bar")
            .performScrollTo()
            .performTouchInput {
                down(center)
                advanceEventTime(600L)
                moveBy(Offset(0f, 180f))
                up()
            }

        val reordered = viewModel.uiState.value.settings.normalizedElementOrder
        val progressIndex = reordered.indexOf(WidgetElement.PROGRESS_BAR)
        val transportIndex = reordered.indexOf(WidgetElement.TRANSPORT_CONTROLS)
        org.junit.Assert.assertTrue(
            "Expected progress_bar to move below transport_controls, got $reordered",
            progressIndex > transportIndex
        )

        // Reset layout button should now be visible and restore default order
        composeTestRule.onNodeWithTag("preview_reset_element_order")
            .performScrollTo()
            .performClick()
        assertEquals(WidgetElement.DEFAULT_ORDER, viewModel.uiState.value.settings.normalizedElementOrder)
    }

    @Test
    fun settingsScreen_dragAndDropReordersAudioSourcesAndResetRestoresDefault() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        val viewModel = SettingsViewModel(settingsRepo, playbackController)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        // Switch to Sources tab and long-press/drag Spotify down across multiple rows (below Libby and Audible)
        composeTestRule.onNodeWithTag("settings_tab_sources")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("source_row_spotify")
            .performScrollTo()
            .performTouchInput {
                down(center)
                advanceEventTime(600L)
                moveBy(Offset(0f, 380f))
                up()
            }

        val reordered = viewModel.uiState.value.settings.visibleSourcesOrder
        val spotifyIndex = reordered.indexOf(AudioSource.SPOTIFY)
        val libbyIndex = reordered.indexOf(AudioSource.LIBBY)
        org.junit.Assert.assertTrue(
            "Expected Spotify to move multiple rows below Libby, got $reordered",
            spotifyIndex > libbyIndex && spotifyIndex >= 2
        )

        composeTestRule.onNodeWithTag("reset_source_order")
            .performScrollTo()
            .performClick()
        assertEquals(AudioSource.DEFAULT_ORDER, viewModel.uiState.value.settings.visibleSourcesOrder)
    }

    @Test
    fun settingsScreen_selectingCustomColorsThemeRevealsStudioAndUpdatesAccentColor() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        val viewModel = SettingsViewModel(settingsRepo, playbackController)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        composeTestRule.onNodeWithTag("theme_option_custom")
            .performScrollTo()
            .performClick()
        assertEquals(com.droid.mediawidget.model.WidgetTheme.CUSTOM, viewModel.uiState.value.settings.theme)

        composeTestRule.onNodeWithTag("custom_color_studio").assertExists()

        composeTestRule.onNodeWithTag("custom_role_accent")
            .performScrollTo()
            .performClick()
        composeTestRule.onNodeWithTag("custom_color_swatch_accent_6")
            .performScrollTo()
            .performClick()
        assertEquals(0xFF1DB954.toInt(), viewModel.uiState.value.settings.customColors.accentArgb)

        composeTestRule.onNodeWithTag("custom_transparency_slider")
            .performScrollTo()
            .assertExists()
    }

    @Test
    fun settingsScreen_volumeTogglePill_showsPercentAndTogglesSliderWithMute() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        val viewModel = SettingsViewModel(settingsRepo, playbackController)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        // Default: volume toggle pill with percent visible, slider hidden
        composeTestRule.onNodeWithTag("preview_btn_volume_slider_toggle").assertExists()
        composeTestRule.onNodeWithTag("preview_volume_toggle_percent", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("preview_volume_bar").assertDoesNotExist()

        // Tap toggle pill -> shows slider with mute button
        composeTestRule.onNodeWithTag("preview_btn_volume_slider_toggle").performScrollTo().performClick()
        assertEquals(true, viewModel.uiState.value.settings.isVolumeSliderExpanded)
        composeTestRule.onNodeWithTag("preview_volume_bar").assertExists()
        composeTestRule.onNodeWithTag("preview_btn_volume_mute").performScrollTo().performClick()
        assertEquals(true, viewModel.uiState.value.mediaState.isMuted)

        // Tap toggle pill again -> hides slider
        composeTestRule.onNodeWithTag("preview_btn_volume_slider_toggle").performScrollTo().performClick()
        assertEquals(false, viewModel.uiState.value.settings.isVolumeSliderExpanded)
        composeTestRule.onNodeWithTag("preview_volume_bar").assertDoesNotExist()
    }

    @Test
    fun settingsScreen_multipleAppRows_showsOneRowWithUpDownPagerArrows() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        val viewModel = SettingsViewModel(settingsRepo, playbackController)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        // All 12 sources enabled by default -> 3 rows total, 2 rows (rows 0 & 1) visible initially
        composeTestRule.onNodeWithTag("preview_btn_sources_page_up").assertExists()
        composeTestRule.onNodeWithTag("preview_btn_sources_page_down").assertExists()
        composeTestRule.onNodeWithTag("preview_source_btn_spotify").assertExists()
        composeTestRule.onNodeWithTag("preview_source_btn_amazon_music").assertDoesNotExist()

        // Page down once to reveal rows 1 & 2 (page 1)
        composeTestRule.onNodeWithTag("preview_btn_sources_page_down").performScrollTo().performClick()
        assertEquals(1, viewModel.uiState.value.settings.sourceRowPage)
        composeTestRule.onNodeWithTag("preview_source_btn_amazon_music").assertExists()
        composeTestRule.onNodeWithTag("preview_source_btn_spotify").assertDoesNotExist()

        // Page up back to rows 0 & 1 (page 0)
        composeTestRule.onNodeWithTag("preview_btn_sources_page_up").performScrollTo().performClick()
        assertEquals(0, viewModel.uiState.value.settings.sourceRowPage)
    }

    @Test
    fun settingsScreen_newThemeVisualLayoutAndPlaybackControlsUpdateViewModel() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        val viewModel = SettingsViewModel(settingsRepo, playbackController)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        // Select Album Art theme & toggle Blurred Album Art backdrop
        composeTestRule.onNodeWithTag("theme_option_album_art").performScrollTo().performClick()
        assertEquals(WidgetTheme.ALBUM_ART, viewModel.uiState.value.settings.theme)

        composeTestRule.onNodeWithTag("toggle_blurred_artwork_backdrop").performScrollTo().performClick()
        assertEquals(true, viewModel.uiState.value.settings.useBlurredArtworkBackdrop)

        // Select Custom theme, apply Nord preset, then Reset
        composeTestRule.onNodeWithTag("theme_option_custom").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("custom_preset_nord").performScrollTo().performClick()
        assertEquals(
            com.droid.mediawidget.model.CustomThemePreset.NORD.colors,
            viewModel.uiState.value.settings.customColors
        )
        composeTestRule.onNodeWithTag("btn_reset_custom_colors").performScrollTo().performClick()
        assertEquals(
            com.droid.mediawidget.model.CustomThemeColors(),
            viewModel.uiState.value.settings.customColors
        )

        // Switch to Layout tab: Hide Progress Bar section & Settings gear, set 60s skip interval, opt into Shuffle/Like
        composeTestRule.onNodeWithTag("settings_tab_layout").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("toggle_element_progress_bar").performScrollTo().performClick()
        assertFalse(viewModel.uiState.value.settings.isElementVisible(WidgetElement.PROGRESS_BAR))

        composeTestRule.onNodeWithTag("skip_interval_60").performScrollTo().performClick()
        assertEquals(60, viewModel.uiState.value.settings.skipIntervalOverrideSeconds)

        composeTestRule.onNodeWithTag("toggle_enable_shuffle_button").performScrollTo().performClick()
        assertEquals(true, viewModel.uiState.value.settings.enableShuffleButton)

        composeTestRule.onNodeWithTag("toggle_enable_like_button").performScrollTo().performClick()
        assertEquals(true, viewModel.uiState.value.settings.enableLikeButton)

        composeTestRule.onNodeWithTag("toggle_show_settings_button").performScrollTo().performClick()
        assertFalse(viewModel.uiState.value.settings.showSettingsButton)

        // Switch to Sources tab and toggle installed-only source filter
        composeTestRule.onNodeWithTag("settings_tab_sources").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("toggle_installed_sources_only").performScrollTo().performClick()
        assertEquals(true, viewModel.uiState.value.settings.showInstalledSourcesOnly)
    }

    @Test
    fun settingsScreen_diagnosticsTabDisplaysInspectorAndRefreshesSnapshot() {
        val store = InMemoryPreferencesStore()
        val settingsRepo = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(FakeMediaSystemBridge(), store)
        var snapshotToReturn: com.droid.mediawidget.service.SessionDiagnosticSnapshot? = null
        val viewModel = SettingsViewModel(
            settingsRepository = settingsRepo,
            playbackController = playbackController,
            sessionDiagnosticsProvider = { snapshotToReturn }
        )
        viewModel.setNotificationAccessEnabled(true)

        composeTestRule.setContent {
            SettingsScreen(viewModel = viewModel)
        }

        composeTestRule.onNodeWithTag("settings_tab_diagnostics").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("card_session_diagnostics").assertExists()
        composeTestRule.onNodeWithTag("diagnostics_empty_state").assertExists()

        snapshotToReturn = com.droid.mediawidget.service.SessionDiagnosticSnapshot(
            packageName = AudioSource.SPOTIFY.packageName,
            source = AudioSource.SPOTIFY,
            adapterName = "SpotifyAdapter",
            playbackState = android.media.session.PlaybackState.STATE_PLAYING,
            playbackStateLabel = "PLAYING",
            ratingType = android.media.Rating.RATING_HEART,
            compatShuffleMode = android.support.v4.media.session.PlaybackStateCompat.SHUFFLE_MODE_ALL,
            canShuffle = true,
            isShuffled = true,
            canLike = true,
            isLiked = false,
            customActions = listOf("TURN_SHUFFLE_OFF (Turn shuffle off)"),
            notificationActions = listOf("Like")
        )
        composeTestRule.onNodeWithTag("btn_refresh_diagnostics").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("diagnostics_snapshot_details").assertExists()
        composeTestRule.onNodeWithTag("btn_copy_diagnostics").performScrollTo().performClick()
    }
}
