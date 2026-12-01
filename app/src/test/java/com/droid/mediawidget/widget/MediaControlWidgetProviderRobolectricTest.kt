package com.droid.mediawidget.widget

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droid.mediawidget.R
import com.droid.mediawidget.data.SharedPreferencesStore
import com.droid.mediawidget.data.WidgetSettingsRepository
import com.droid.mediawidget.domain.AndroidMediaSystemBridge
import com.droid.mediawidget.domain.MediaPlaybackController
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.DeviceFormFactorProfile
import com.droid.mediawidget.model.MediaTrackState
import com.droid.mediawidget.model.WidgetElement
import com.droid.mediawidget.model.WidgetSettings
import com.droid.mediawidget.model.WidgetTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class MediaControlWidgetProviderRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun buildRemoteViews_allFormFactors_displaysMetadataProgressAndControls() {
        val settings = WidgetSettings(theme = WidgetTheme.LIQUID_GLASS)
        val track = MediaTrackState(
            title = "Synthwave Dreams",
            artist = "The Midnight",
            album = "Nocturnal",
            isPlaying = true,
            positionMs = 60_000L,
            durationMs = 200_000L,
            volumeLevel = 12,
            maxVolumeLevel = 15,
            isMuted = false,
            activeSource = AudioSource.SPOTIFY
        )

        DeviceFormFactorProfile.entries.forEach { profile ->
            val remoteViews = MediaControlWidgetProvider.buildRemoteViewsForProfile(
                context = context,
                profile = profile,
                settings = settings,
                mediaState = track
            )
            val parent = FrameLayout(context)
            val inflated = remoteViews.apply(context, parent)

            val titleView = inflated.findViewById<TextView>(R.id.widget_track_title)
            val artistView = inflated.findViewById<TextView>(R.id.widget_track_artist)
            val albumView = inflated.findViewById<TextView>(R.id.widget_track_album)
            val progressBar = inflated.findViewById<ProgressBar>(R.id.widget_progress_bar)
            val elapsedView = inflated.findViewById<TextView>(R.id.widget_time_elapsed)
            val totalView = inflated.findViewById<TextView>(R.id.widget_time_total)

            assertEquals("Synthwave Dreams", titleView.text.toString())
            assertEquals("The Midnight", artistView.text.toString())
            assertEquals("Nocturnal", albumView.text.toString())
            assertEquals(30, progressBar.progress)
            assertEquals("01:00", elapsedView.text.toString())
            assertEquals("03:20", totalView.text.toString())

            assertNotNull(inflated.findViewById<View>(R.id.btn_play_pause))
            assertNotNull(inflated.findViewById<View>(R.id.btn_previous))
            assertNotNull(inflated.findViewById<View>(R.id.btn_next))
            assertNotNull(inflated.findViewById<View>(R.id.btn_rewind_30))
            assertNotNull(inflated.findViewById<View>(R.id.btn_fast_forward_30))
            assertNotNull(inflated.findViewById<View>(R.id.btn_volume_slider_toggle))
            assertNotNull(inflated.findViewById<View>(R.id.img_volume_toggle_icon))
            assertNotNull(inflated.findViewById<View>(R.id.txt_volume_toggle_percent))
            assertNotNull(inflated.findViewById<View>(R.id.img_volume_toggle_arrow))
            assertNotNull(inflated.findViewById<View>(R.id.widget_cover_art))
            assertNotNull(inflated.findViewById<View>(R.id.btn_widget_settings))
        }
    }

    @Test
    fun sourceToggledOff_hidesDisabledSourceButtonAndEvenlySpacesRemainingButtons() {
        val settings = WidgetSettings(
            theme = WidgetTheme.SYSTEM_DEFAULT,
            enabledSources = AudioSource.entries.associateWith { it == AudioSource.AUDIBLE }
        )
        val remoteViews = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            profile = DeviceFormFactorProfile.PHONE_STANDARD,
            settings = settings,
            mediaState = MediaTrackState()
        )

        val parent = FrameLayout(context)
        val inflated = remoteViews.apply(context, parent)

        val container = inflated.findViewById<LinearLayout>(R.id.widget_sources_container)
        assertEquals(View.VISIBLE, container.visibility)
        assertEquals(View.GONE, inflated.findViewById<View>(R.id.widget_sources_pager_container).visibility)
        val row = inflated.findViewById<LinearLayout>(R.id.widget_sources_row_container)
        assertEquals(1, row.childCount)

        val audibleBtn = row.getChildAt(0)
        val audibleTxt = audibleBtn.findViewById<TextView>(R.id.txt_source_item)
        assertEquals("Audible", audibleTxt.text.toString())
        assertEquals(View.VISIBLE, audibleBtn.visibility)

        // Verify equal layout_weight=1f on visible buttons so LinearLayout distributes them evenly
        val audParams = audibleBtn.layoutParams as LinearLayout.LayoutParams
        assertEquals(1.0f, audParams.weight, 0.01f)
        assertEquals(0, audParams.width)
    }

    @Test
    fun widgetBroadcastActions_controlPlaybackSeek30sAndExternalMetadata() {
        val provider = MediaControlWidgetProvider()
        val store = SharedPreferencesStore(context)
        val controller = MediaPlaybackController(AndroidMediaSystemBridge(context), store)

        // Send external broadcast metadata
        val metaIntent = Intent(context, MediaControlWidgetProvider::class.java).apply {
            action = MediaControlWidgetProvider.ACTION_SPOTIFY_META_CHANGED
            putExtra("track", "Digital Love")
            putExtra("artist", "Daft Punk")
            putExtra("album", "Discovery")
            putExtra("length", 300_000L)
            putExtra("playbackPosition", 100_000L)
            putExtra("playing", true)
        }
        provider.onReceive(context, metaIntent)

        val afterMeta = controller.reloadFromStorage()
        assertEquals("Digital Love", afterMeta.title)
        assertEquals("Daft Punk", afterMeta.artist)
        assertEquals("Discovery", afterMeta.album)
        assertEquals(100_000L, afterMeta.positionMs)
        assertTrue(afterMeta.isPlaying)

        // Fast forward 30 seconds via widget broadcast
        provider.onReceive(
            context,
            Intent(context, MediaControlWidgetProvider::class.java).apply {
                action = MediaControlWidgetProvider.ACTION_FAST_FORWARD_30
            }
        )
        assertEquals(130_000L, controller.reloadFromStorage().positionMs)

        // Rewind 30 seconds via widget broadcast
        provider.onReceive(
            context,
            Intent(context, MediaControlWidgetProvider::class.java).apply {
                action = MediaControlWidgetProvider.ACTION_REWIND_30
            }
        )
        assertEquals(100_000L, controller.reloadFromStorage().positionMs)
    }

    @Test
    fun greyscaleTheme_desaturatesCoverArtToMonochrome() {
        val track = MediaTrackState(activeSource = AudioSource.SPOTIFY)
        val greyCover = WidgetVisualRenderer.renderCoverArt(
            sizePx = 120,
            trackState = track,
            theme = WidgetTheme.GREYSCALE
        )
        val centerPixel = greyCover.getPixel(60, 60)
        val r = Color.red(centerPixel)
        val g = Color.green(centerPixel)
        val b = Color.blue(centerPixel)
        assertTrue("Expected greyscale pixel R==G==B, got ($r,$g,$b)", kotlin.math.abs(r - g) <= 2 && kotlin.math.abs(g - b) <= 2)
    }

    @Test
    fun noMetadataArtwork_rendersSelectedAppIcon() {
        val track = MediaTrackState(activeSource = AudioSource.SPOTIFY)
        val coverWithIcon = WidgetVisualRenderer.renderCoverArt(
            sizePx = 120,
            trackState = track,
            theme = WidgetTheme.SYSTEM_DEFAULT,
            liveArtwork = null,
            context = context
        )
        assertNotNull(coverWithIcon)
        assertEquals(120, coverWithIcon.width)
        assertEquals(120, coverWithIcon.height)
    }

    @Test
    fun volumeButtons_changeVolumeByStep() {
        val provider = MediaControlWidgetProvider()
        val store = SharedPreferencesStore(context)
        val bridge = AndroidMediaSystemBridge(context)
        val controller = MediaPlaybackController(bridge, store)
        val initialLevel = bridge.getCurrentMusicVolume()

        provider.onReceive(
            context,
            Intent(context, MediaControlWidgetProvider::class.java).apply {
                action = MediaControlWidgetProvider.ACTION_VOLUME_UP
            }
        )
        val maxVol = bridge.getMaxMusicVolume()
        assertEquals(minOf(maxVol, initialLevel + 1), controller.reloadFromStorage().volumeLevel)

        provider.onReceive(
            context,
            Intent(context, MediaControlWidgetProvider::class.java).apply {
                action = MediaControlWidgetProvider.ACTION_VOLUME_DOWN
            }
        )
        assertEquals(initialLevel, controller.reloadFromStorage().volumeLevel)
    }

    @Test
    fun volumeLevelBar_rendersWithoutThumbAtRequestedSize() {
        val bar = WidgetVisualRenderer.renderVolumeSlider(
            widthPx = 360,
            heightPx = 44,
            volumePercent = 80,
            theme = WidgetTheme.SYSTEM_DEFAULT,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = true,
            context = context,
            showThumb = false
        )
        assertEquals(360, bar.width)
        assertEquals(44, bar.height)
    }

    @Test
    fun sourceButtonBroadcast_switchesSourceInBackground() {
        val provider = MediaControlWidgetProvider()
        val store = SharedPreferencesStore(context)
        val controller = MediaPlaybackController(AndroidMediaSystemBridge(context), store)

        provider.onReceive(
            context,
            Intent(context, MediaControlWidgetProvider::class.java).apply {
                action = MediaControlWidgetProvider.ACTION_SET_ACTIVE_SOURCE
                putExtra(MediaControlWidgetProvider.EXTRA_SOURCE_ID, AudioSource.AUDIBLE.id)
            }
        )
        assertEquals(AudioSource.AUDIBLE, controller.reloadFromStorage().activeSource)
    }

    @Test
    fun playerBroadcastWithIntExtras_updatesMetadata() {
        val provider = MediaControlWidgetProvider()
        provider.onReceive(
            context,
            Intent(context, MediaControlWidgetProvider::class.java).apply {
                action = MediaControlWidgetProvider.ACTION_SPOTIFY_META_CHANGED
                putExtra("track", "Int Song")
                putExtra("artist", "Int Artist")
                putExtra("length", 200_000) // Spotify sends Int extras
            }
        )
        val state = MediaPlaybackController(
            AndroidMediaSystemBridge(context),
            SharedPreferencesStore(context)
        ).reloadFromStorage()
        assertEquals("Int Song", state.title)
        assertEquals(200_000L, state.durationMs)
    }

    @Test
    fun noOpBroadcast_handledSafelyWithoutStateMutation() {
        val provider = MediaControlWidgetProvider()
        val store = SharedPreferencesStore(context)
        val initialSource = MediaPlaybackController(AndroidMediaSystemBridge(context), store).mediaState.value.activeSource
        provider.onReceive(
            context,
            Intent(context, MediaControlWidgetProvider::class.java).apply {
                action = MediaControlWidgetProvider.ACTION_NO_OP
            }
        )
        val afterSource = MediaPlaybackController(AndroidMediaSystemBridge(context), store).reloadFromStorage().activeSource
        assertEquals(initialSource, afterSource)
    }

    @Test
    fun playPauseBroadcast_togglesPlaybackState() {
        val provider = MediaControlWidgetProvider()
        val store = SharedPreferencesStore(context)
        val controller = MediaPlaybackController(AndroidMediaSystemBridge(context), store)
        val initialPlaying = controller.mediaState.value.isPlaying

        provider.onReceive(
            context,
            Intent(context, MediaControlWidgetProvider::class.java).apply {
                action = MediaControlWidgetProvider.ACTION_PLAY_PAUSE
            }
        )
        assertEquals(!initialPlaying, controller.reloadFromStorage().isPlaying)
    }

    @Test
    fun buildRemoteViews_withOtherAudioSource_rendersSuccessfully() {
        val settings = WidgetSettings(theme = WidgetTheme.SYSTEM_DEFAULT)
        val track = MediaTrackState(
            title = "Starboy",
            artist = "The Weeknd",
            album = "Starboy",
            isPlaying = true,
            activeSource = AudioSource.OTHER,
            customPackageName = "com.google.android.apps.youtube.music",
            customDisplayName = "YouTube Music"
        )

        val views = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            profile = DeviceFormFactorProfile.PHONE_STANDARD,
            settings = settings,
            mediaState = track
        )
        val parent = FrameLayout(context)
        val inflated = views.apply(context, parent)
        val badge = inflated.findViewById<TextView>(R.id.widget_active_source_badge)
        assertEquals("YOUTUBE MUSIC • NOW PLAYING", badge.text.toString())
    }

    @Test
    fun switchingSources_updatesArtworkCachePerSource() {
        val dummyBitmap = android.graphics.Bitmap.createBitmap(10, 10, android.graphics.Bitmap.Config.ARGB_8888)
        com.droid.mediawidget.data.LiveMediaArtworkCache.updateArtwork(
            context,
            AudioSource.SPOTIFY,
            "spotify_sig",
            dummyBitmap
        )

        // Spotify has artwork
        assertNotNull(com.droid.mediawidget.data.LiveMediaArtworkCache.getArtwork(context, AudioSource.SPOTIFY))
        // Libby has NO artwork yet (so it falls back to Libby's app icon!)
        org.junit.Assert.assertNull(com.droid.mediawidget.data.LiveMediaArtworkCache.getArtwork(context, AudioSource.LIBBY))

        // When widget is rendered for Libby, it does not leak Spotify's artwork
        val libbyTrack = MediaTrackState(activeSource = AudioSource.LIBBY)
        val libbyArtwork = com.droid.mediawidget.data.LiveMediaArtworkCache.getArtwork(context, libbyTrack.activeSource)
        org.junit.Assert.assertNull(libbyArtwork)
    }

    @Test
    fun dynamicTheme_usesActiveAudioSourceColors() {
        val textColorsSpotify = WidgetVisualRenderer.resolveTextColors(
            theme = WidgetTheme.DYNAMIC,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = true
        )
        assertEquals(AudioSource.SPOTIFY.accentColorArgb, textColorsSpotify.accentColor)
        assertEquals(AudioSource.SPOTIFY.secondaryColorArgb, textColorsSpotify.badgeColor)

        val textColorsLibby = WidgetVisualRenderer.resolveTextColors(
            theme = WidgetTheme.DYNAMIC,
            activeSource = AudioSource.LIBBY,
            isSystemDark = true
        )
        assertEquals(AudioSource.LIBBY.accentColorArgb, textColorsLibby.accentColor)
        assertEquals(AudioSource.LIBBY.secondaryColorArgb, textColorsLibby.badgeColor)

        val backdrop = WidgetVisualRenderer.renderWidgetBackdrop(
            widthPx = 300,
            heightPx = 180,
            theme = WidgetTheme.DYNAMIC,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = true
        )
        assertNotNull(backdrop)
        assertEquals(300, backdrop.width)
        assertEquals(180, backdrop.height)
    }

    @Test
    fun smoothCornerRectPath_generatesSmoothContinuousBounds() {
        val rect = android.graphics.RectF(0f, 0f, 400f, 200f)
        val path = WidgetVisualRenderer.buildSmoothCornerRectPath(rect, 40f)
        assertNotNull(path)
        val bounds = android.graphics.RectF()
        path.computeBounds(bounds, true)
        assertTrue(bounds.width() > 0)
        assertTrue(bounds.height() > 0)
        assertTrue(bounds.right <= 400f)
        assertTrue(bounds.bottom <= 200f)
    }

    @Test
    fun widgetLayout_scalableWhenResizedTaller_centersContentAndPinsSettingsButton() {
        val remoteViews = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            profile = DeviceFormFactorProfile.UNIVERSAL,
            settings = WidgetSettings(theme = WidgetTheme.DYNAMIC),
            mediaState = MediaTrackState()
        )
        val parent = FrameLayout(context)
        val inflated = remoteViews.apply(context, parent)

        val cardContainer = inflated.findViewById<View>(R.id.widget_card_container)
        assertNotNull(cardContainer)
        assertTrue("Card container should be direct child of root FrameLayout", cardContainer.parent === inflated)
        val cardParams = cardContainer.layoutParams as FrameLayout.LayoutParams
        assertEquals(android.view.Gravity.TOP, cardParams.gravity)
        assertEquals(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, cardParams.height)

        val settingsBtn = inflated.findViewById<View>(R.id.btn_widget_settings)
        assertNotNull(settingsBtn)
        assertTrue("Settings button should be child of card RelativeLayout", settingsBtn.parent === cardContainer)

        val settingsParams = settingsBtn.layoutParams as android.widget.RelativeLayout.LayoutParams
        assertEquals(R.id.widget_content_container, settingsParams.getRule(android.widget.RelativeLayout.ALIGN_TOP))
        assertTrue(
            settingsParams.getRule(android.widget.RelativeLayout.ALIGN_END) == R.id.widget_content_container ||
                settingsParams.getRule(android.widget.RelativeLayout.ALIGN_RIGHT) == R.id.widget_content_container
        )
        val density = context.resources.displayMetrics.density
        val expectedTopMarginPx = (14 * density).toInt()
        assertEquals(expectedTopMarginPx, settingsParams.topMargin)

        val contentContainer = inflated.findViewById<View>(R.id.widget_content_container)
        assertNotNull(contentContainer)
        assertEquals(android.view.ViewGroup.LayoutParams.WRAP_CONTENT, contentContainer.layoutParams.height)
    }

    @Test
    fun visualRenderer_memoizationCachesBackdropAndVolumeSliderBitmaps() {
        val b1 = WidgetVisualRenderer.renderWidgetBackdrop(
            widthPx = 400,
            heightPx = 250,
            theme = WidgetTheme.SYSTEM_DEFAULT,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = true,
            context = context
        )
        val b2 = WidgetVisualRenderer.renderWidgetBackdrop(
            widthPx = 400,
            heightPx = 250,
            theme = WidgetTheme.SYSTEM_DEFAULT,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = true,
            context = context
        )
        assertTrue("Subsequent call with identical parameters must return cached bitmap", b1 === b2)

        val v1 = WidgetVisualRenderer.renderVolumeSlider(
            widthPx = 300,
            heightPx = 40,
            volumePercent = 60,
            theme = WidgetTheme.DYNAMIC,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = true,
            context = context,
            showThumb = false
        )
        val v2 = WidgetVisualRenderer.renderVolumeSlider(
            widthPx = 300,
            heightPx = 40,
            volumePercent = 60,
            theme = WidgetTheme.DYNAMIC,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = true,
            context = context,
            showThumb = false
        )
        assertTrue("Subsequent call with identical volume level must return cached bitmap", v1 === v2)
    }

    @Test
    fun moreThanFourSourcesEnabled_startsNewRowOnWidget() {
        // 4 sources enabled -> 1 row of 4
        val fourEnabled = setOf(
            AudioSource.SPOTIFY,
            AudioSource.AUDIBLE,
            AudioSource.TIDAL,
            AudioSource.QOBUZ
        )
        val fourViews = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(enabledSources = AudioSource.entries.associateWith { it in fourEnabled }),
            mediaState = MediaTrackState()
        ).apply(context, FrameLayout(context))
        val fourRow = fourViews.findViewById<LinearLayout>(R.id.widget_sources_row_container)
        assertEquals(4, fourRow.childCount)
        assertEquals(View.GONE, fourViews.findViewById<View>(R.id.widget_sources_row_2_container).visibility)
        assertEquals(View.GONE, fourViews.findViewById<View>(R.id.widget_sources_pager_container).visibility)

        // 5 sources enabled -> 2 visible rows (4 + 1), pager arrows still hidden
        val fiveEnabled = fourEnabled + AudioSource.APPLE_MUSIC
        val fiveViews = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(enabledSources = AudioSource.entries.associateWith { it in fiveEnabled }),
            mediaState = MediaTrackState()
        ).apply(context, FrameLayout(context))
        assertEquals(View.GONE, fiveViews.findViewById<View>(R.id.widget_sources_pager_container).visibility)
        assertEquals(4, fiveViews.findViewById<LinearLayout>(R.id.widget_sources_row_container).childCount)
        assertEquals(View.VISIBLE, fiveViews.findViewById<View>(R.id.widget_sources_row_2_container).visibility)
        assertEquals(1, fiveViews.findViewById<LinearLayout>(R.id.widget_sources_row_2_container).childCount)

        // All 12 sources enabled -> 3 rows total, 2 rows shown at a time with pager arrows visible
        val allPage0Views = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(sourceRowPage = 0),
            mediaState = MediaTrackState()
        ).apply(context, FrameLayout(context))
        assertEquals(View.VISIBLE, allPage0Views.findViewById<View>(R.id.widget_sources_pager_container).visibility)
        assertEquals(4, allPage0Views.findViewById<LinearLayout>(R.id.widget_sources_row_container).childCount)
        assertEquals(View.VISIBLE, allPage0Views.findViewById<View>(R.id.widget_sources_row_2_container).visibility)
        assertEquals(4, allPage0Views.findViewById<LinearLayout>(R.id.widget_sources_row_2_container).childCount)
    }

    @Test
    fun uninstalledSelectedApp_tappingArtworkOpensPlayStore() {
        val sourcesToCheck = listOf(
            AudioSource.AUDIBLE,
            AudioSource.TIDAL,
            AudioSource.QOBUZ,
            AudioSource.YOUTUBE,
            AudioSource.YOUTUBE_MUSIC,
            AudioSource.APPLE_MUSIC
        )
        for (source in sourcesToCheck) {
            val launchIntent = AndroidMediaSystemBridge.buildLaunchIntent(context, source)
            assertEquals(Intent.ACTION_VIEW, launchIntent.action)
            val uriStr = launchIntent.dataString ?: ""
            assertTrue(
                "Expected Play Store URL for ${source.packageName}, got $uriStr",
                uriStr == "market://details?id=${source.packageName}" ||
                    uriStr == "https://play.google.com/store/apps/details?id=${source.packageName}"
            )
        }
    }

    @Test
    fun audioSourceFromPackageName_recognizesAllNewServices() {
        assertEquals(AudioSource.TIDAL, AudioSource.fromPackageName("com.aspiro.tidal"))
        assertEquals(AudioSource.QOBUZ, AudioSource.fromPackageName("com.qobuz.music"))
        assertEquals(AudioSource.YOUTUBE, AudioSource.fromPackageName("com.google.android.youtube"))
        assertEquals(AudioSource.YOUTUBE_MUSIC, AudioSource.fromPackageName("com.google.android.apps.youtube.music"))
        assertEquals(AudioSource.APPLE_MUSIC, AudioSource.fromPackageName("com.apple.android.music"))
    }

    @Test
    fun widgetSkipButtons_useSourceSpecificIntervalsAndContentDescriptions() {
        val libbyViews = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(),
            mediaState = MediaTrackState(activeSource = AudioSource.LIBBY)
        ).apply(context, FrameLayout(context))
        assertEquals(
            "Rewind 15 seconds",
            libbyViews.findViewById<View>(R.id.btn_rewind_30).contentDescription.toString()
        )
        assertEquals(
            "Fast forward 15 seconds",
            libbyViews.findViewById<View>(R.id.btn_fast_forward_30).contentDescription.toString()
        )

        val youtubeViews = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(),
            mediaState = MediaTrackState(activeSource = AudioSource.YOUTUBE)
        ).apply(context, FrameLayout(context))
        assertEquals(
            "Rewind 10 seconds",
            youtubeViews.findViewById<View>(R.id.btn_rewind_30).contentDescription.toString()
        )
        assertEquals(
            "Fast forward 10 seconds",
            youtubeViews.findViewById<View>(R.id.btn_fast_forward_30).contentDescription.toString()
        )
    }

    @Test
    fun customElementOrder_rendersWidgetSectionsInConfiguredOrder() {
        val customOrder = listOf(
            WidgetElement.SOURCE_LAUNCHERS,
            WidgetElement.TRANSPORT_CONTROLS,
            WidgetElement.PROGRESS_BAR,
            WidgetElement.VOLUME_SLIDER,
            WidgetElement.TRACK_INFO
        )
        val inflated = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(elementOrder = customOrder, isVolumeSliderExpanded = true),
            mediaState = MediaTrackState()
        ).apply(context, FrameLayout(context))

        val container = inflated.findViewById<LinearLayout>(R.id.widget_content_container)
        assertEquals(5, container.childCount)
        assertEquals(R.id.widget_sources_container, container.getChildAt(0).id)
        assertEquals(R.id.widget_section_transport_controls, container.getChildAt(1).id)
        assertEquals(R.id.widget_section_progress_bar, container.getChildAt(2).id)
        assertEquals(R.id.widget_section_volume_slider, container.getChildAt(3).id)
        assertEquals(R.id.widget_section_track_info, container.getChildAt(4).id)
    }

    @Test
    fun customSourceOrder_rendersServiceButtonsInConfiguredOrder() {
        val customSourceOrder = listOf(
            AudioSource.APPLE_MUSIC,
            AudioSource.YOUTUBE,
            AudioSource.SPOTIFY
        )
        val settings = WidgetSettings(
            enabledSources = AudioSource.entries.associateWith { it in customSourceOrder },
            sourceOrder = customSourceOrder
        )
        val inflated = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = settings,
            mediaState = MediaTrackState()
        ).apply(context, FrameLayout(context))

        assertEquals(View.GONE, inflated.findViewById<View>(R.id.widget_sources_pager_container).visibility)
        val row = inflated.findViewById<LinearLayout>(R.id.widget_sources_row_container)
        assertEquals(3, row.childCount)
        assertEquals("Apple Music", row.getChildAt(0).findViewById<TextView>(R.id.txt_source_item).text.toString())
        assertEquals("YouTube", row.getChildAt(1).findViewById<TextView>(R.id.txt_source_item).text.toString())
        assertEquals("Spotify", row.getChildAt(2).findViewById<TextView>(R.id.txt_source_item).text.toString())
    }

    @Test
    fun customTheme_appliesCustomTextAndAccentColorsToWidget() {
        val customColors = com.droid.mediawidget.model.CustomThemeColors(
            backgroundArgb = 0xFF112233.toInt(),
            accentArgb = 0xFF22C55E.toInt(),
            buttonArgb = 0xFF334155.toInt(),
            textArgb = 0xFFFDE047.toInt()
        )
        val settings = WidgetSettings(
            theme = WidgetTheme.CUSTOM,
            customColors = customColors
        )
        val track = MediaTrackState(
            activeSource = AudioSource.SPOTIFY,
            title = "Custom Track",
            artist = "Custom Artist",
            album = "Custom Album",
            isPlaying = true
        )

        val inflated = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = settings,
            mediaState = track
        ).apply(context, FrameLayout(context))
        val titleView = inflated.findViewById<TextView>(R.id.widget_track_title)
        assertEquals(0xFFFDE047.toInt(), titleView.currentTextColor)
    }

    @Test
    fun uninstalledSourceWithNoReportedTrack_displaysTapCoverArtToInstall() {
        val settings = WidgetSettings()
        val track = MediaTrackState(
            activeSource = AudioSource.TIDAL,
            title = MediaTrackState.NO_TITLE
        )

        val inflated = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = settings,
            mediaState = track
        ).apply(context, FrameLayout(context))
        val titleView = inflated.findViewById<TextView>(R.id.widget_track_title)
        assertEquals("Tap Cover Art to Install", titleView.text.toString())
        assertEquals("No Media Playing", track.displayTitle(isSourceInstalled = true))
        assertEquals("Tap Cover Art to Install", track.displayTitle(isSourceInstalled = false))
    }

    @Test
    fun selectedSourceButton_isHighlightedOverUnselectedButtons() {
        val settings = WidgetSettings()
        val track = MediaTrackState(activeSource = AudioSource.LIBBY)
        val inflated = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = settings,
            mediaState = track
        ).apply(context, FrameLayout(context))

        val container = inflated.findViewById<LinearLayout>(R.id.widget_sources_container)
        val row = container.getChildAt(0) as LinearLayout
        val spotifyBtn = row.getChildAt(0).findViewById<LinearLayout>(R.id.btn_source_item)
        val libbyBtn = row.getChildAt(1).findViewById<LinearLayout>(R.id.btn_source_item)
        assertEquals(0.72f, spotifyBtn.alpha, 0.01f)
        assertEquals(1.0f, libbyBtn.alpha, 0.01f)
    }

    @Test
    fun youtubeSource_hidesLastAlbumLineOnWidget() {
        val settings = WidgetSettings()
        val ytTrack = MediaTrackState(
            activeSource = AudioSource.YOUTUBE,
            title = "Video Title",
            artist = "Channel Name",
            album = "Some Playlist"
        )
        val inflatedYt = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = settings,
            mediaState = ytTrack
        ).apply(context, FrameLayout(context))

        val albumView = inflatedYt.findViewById<TextView>(R.id.widget_track_album)
        assertEquals(android.view.View.GONE, albumView.visibility)

        val chromeTrack = MediaTrackState(
            activeSource = AudioSource.OTHER,
            title = "Web Video",
            artist = "Example Site",
            album = "Chrome",
            customDisplayName = "Chrome",
            customPackageName = "com.android.chrome"
        )
        val inflatedOther = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = settings,
            mediaState = chromeTrack
        ).apply(context, FrameLayout(context))
        assertEquals(android.view.View.GONE, inflatedOther.findViewById<TextView>(R.id.widget_track_album).visibility)
    }

    @Test
    fun allTenSources_wrapIntoThreeRowsOfFourAndResolvePackageNames() {
        assertEquals(AudioSource.AMAZON_MUSIC, AudioSource.fromPackageName("com.amazon.mp3"))
        assertEquals(AudioSource.MUSICOLET, AudioSource.fromPackageName("in.krosbits.musicolet"))

        val settings = WidgetSettings(sourceRowPage = 1)
        val inflated = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = settings,
            mediaState = MediaTrackState()
        ).apply(context, FrameLayout(context))

        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.widget_sources_pager_container).visibility)
        val row3 = inflated.findViewById<LinearLayout>(R.id.widget_sources_row_2_container)
        assertEquals(2, row3.childCount)
        assertEquals("Amazon", row3.getChildAt(0).findViewById<TextView>(R.id.txt_source_item).text.toString())
        assertEquals("Musicolet", row3.getChildAt(1).findViewById<TextView>(R.id.txt_source_item).text.toString())
    }

    @Test
    fun customTheme_respectsBackgroundAndAccentTransparency() {
        val fullyTransparent = com.droid.mediawidget.model.CustomThemeColors(
            backgroundArgb = 0x00112233,
            accentArgb = 0x0022C55E,
            buttonArgb = 0x80334155.toInt(),
            textArgb = 0xCCFDE047.toInt()
        )
        val backdrop = WidgetVisualRenderer.renderWidgetBackdrop(
            widthPx = 120,
            heightPx = 80,
            theme = WidgetTheme.CUSTOM,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = true,
            context = context,
            customColors = fullyTransparent
        )
        val centerPixel = backdrop.getPixel(60, 40)
        assertEquals(0, android.graphics.Color.alpha(centerPixel))

        val resolvedColors = WidgetVisualRenderer.resolveTextColors(
            theme = WidgetTheme.CUSTOM,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = true,
            context = context,
            customColors = fullyTransparent
        )
        assertEquals(0xCC, android.graphics.Color.alpha(resolvedColors.primaryTextColor))
        assertEquals((0xCC * 0.85f).toInt(), android.graphics.Color.alpha(resolvedColors.secondaryTextColor))
        assertEquals((0xCC * 0.65f).toInt(), android.graphics.Color.alpha(resolvedColors.tertiaryTextColor))
    }

    @Test
    fun volumeSliderTogglePill_showsPercentAndTogglesSliderVisibility() {
        val collapsed = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(isVolumeSliderExpanded = false),
            mediaState = MediaTrackState(volumeLevel = 7, maxVolumeLevel = 10)
        ).apply(context, FrameLayout(context))

        val collapsedContainer = collapsed.findViewById<LinearLayout>(R.id.widget_content_container)
        assertEquals(4, collapsedContainer.childCount)
        assertEquals(android.view.View.VISIBLE, collapsed.findViewById<View>(R.id.btn_volume_slider_toggle).visibility)
        assertEquals("70%", collapsed.findViewById<TextView>(R.id.txt_volume_toggle_percent).text.toString())
        assertEquals(null, collapsed.findViewById<View?>(R.id.widget_section_volume_slider))

        val expanded = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(isVolumeSliderExpanded = true),
            mediaState = MediaTrackState(volumeLevel = 7, maxVolumeLevel = 10)
        ).apply(context, FrameLayout(context))

        val expandedContainer = expanded.findViewById<LinearLayout>(R.id.widget_content_container)
        assertEquals(5, expandedContainer.childCount)
        assertEquals(android.view.View.VISIBLE, expanded.findViewById<View>(R.id.btn_volume_slider_toggle).visibility)
        assertEquals("70%", expanded.findViewById<TextView>(R.id.txt_volume_toggle_percent).text.toString())
        assertNotNull(expanded.findViewById<View>(R.id.widget_section_volume_slider))
        assertNotNull(expanded.findViewById<View>(R.id.btn_volume_mute))
    }

    @Test
    fun settingsIconIsSubtleAndBackdropMatchesEqualContentPadding() {
        val inflated = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(isVolumeSliderExpanded = false),
            mediaState = MediaTrackState()
        ).apply(context, FrameLayout(context))

        val settingsBtn = inflated.findViewById<View>(R.id.btn_widget_settings)
        assertEquals(0.45f, settingsBtn.alpha, 0.01f)

        val contentContainer = inflated.findViewById<LinearLayout>(R.id.widget_content_container)
        assertEquals(contentContainer.paddingStart, contentContainer.paddingTop)
        assertEquals(contentContainer.paddingTop, contentContainer.paddingEnd)
        assertEquals(contentContainer.paddingEnd, contentContainer.paddingBottom)

        val backdrop = inflated.findViewById<View>(R.id.widget_backdrop_image)
        val params = backdrop.layoutParams as android.widget.RelativeLayout.LayoutParams
        assertEquals(R.id.widget_content_container, params.getRule(android.widget.RelativeLayout.ALIGN_TOP))
        assertEquals(R.id.widget_content_container, params.getRule(android.widget.RelativeLayout.ALIGN_BOTTOM))
    }

    @Test
    fun volumeActions_doNotChangeSelectedAudioSource() {
        val store = SharedPreferencesStore(context)
        val controller = MediaPlaybackController(AndroidMediaSystemBridge(context), store)
        controller.setActiveSource(AudioSource.TIDAL)

        val provider = MediaControlWidgetProvider()
        listOf(
            MediaControlWidgetProvider.ACTION_VOLUME_UP,
            MediaControlWidgetProvider.ACTION_VOLUME_DOWN,
            MediaControlWidgetProvider.ACTION_TOGGLE_MUTE,
            MediaControlWidgetProvider.ACTION_VOLUME_CHANGED
        ).forEach { action ->
            provider.onReceive(context, Intent(action))
            val current = MediaPlaybackController(AndroidMediaSystemBridge(context), store).mediaState.value
            assertEquals("Action $action must not change activeSource", AudioSource.TIDAL, current.activeSource)
        }

        com.droid.mediawidget.service.SystemVolumeObserver.onSystemChanged(context)
        val afterSystemChange = MediaPlaybackController(AndroidMediaSystemBridge(context), store).mediaState.value
        assertEquals(AudioSource.TIDAL, afterSystemChange.activeSource)
    }

    @Test
    fun compactHeightTier_hidesProgressAndSourcesAndRespectsSectionAndGearToggles() {
        val compactOptions = android.os.Bundle().apply {
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 90)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 96)
        }
        val compactView = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(showSettingsButton = false),
            mediaState = MediaTrackState(),
            options = compactOptions
        ).apply(context, FrameLayout(context))

        assertNotNull(compactView.findViewById<View>(R.id.widget_section_track_info))
        assertNotNull(compactView.findViewById<View>(R.id.widget_section_transport_controls))
        assertEquals(null, compactView.findViewById<View>(R.id.widget_section_progress_bar))
        assertEquals(null, compactView.findViewById<View>(R.id.widget_sources_container))
        assertEquals(View.GONE, compactView.findViewById<View>(R.id.btn_widget_settings).visibility)
        assertEquals(View.GONE, compactView.findViewById<View>(R.id.widget_settings_spacer).visibility)

        // Manual section hiding even at expanded height
        val hiddenView = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(hiddenElements = setOf(WidgetElement.PROGRESS_BAR, WidgetElement.SOURCE_LAUNCHERS)),
            mediaState = MediaTrackState()
        ).apply(context, FrameLayout(context))
        assertEquals(null, hiddenView.findViewById<View>(R.id.widget_section_progress_bar))
        assertEquals(null, hiddenView.findViewById<View>(R.id.widget_sources_container))
    }

    @Test
    fun optInShuffleLike_skipOverride60s_andSleepTimerControlsRenderAndCycle() {
        val store = SharedPreferencesStore(context)
        com.droid.mediawidget.service.SleepTimerManager.cancel(context, store)

        val settings = WidgetSettings(
            theme = WidgetTheme.ALBUM_ART,
            isVolumeSliderExpanded = true,
            enableShuffleButton = true,
            enableLikeButton = true,
            skipIntervalOverrideSeconds = 60
        )
        val track = MediaTrackState(
            title = "Nightcall",
            artist = "Kavinsky",
            isPlaying = true,
            canShuffle = true,
            canLike = true,
            isShuffled = true,
            isLiked = true
        )

        // Cycle sleep timer via provider broadcast -> 15m active
        val provider = MediaControlWidgetProvider()
        provider.onReceive(context, Intent(MediaControlWidgetProvider.ACTION_CYCLE_SLEEP_TIMER))

        val inflated = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = settings,
            mediaState = track
        ).apply(context, FrameLayout(context))

        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.btn_shuffle).visibility)
        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.btn_like).visibility)
        assertEquals("Rewind 60 seconds", inflated.findViewById<View>(R.id.btn_rewind_30).contentDescription.toString())
        assertEquals("Fast forward 60 seconds", inflated.findViewById<View>(R.id.btn_fast_forward_30).contentDescription.toString())
        assertNotNull(inflated.findViewById<View>(R.id.btn_sleep_timer))
        assertNotNull(inflated.findViewById<View>(R.id.btn_audio_output))
        val sleepBadge = inflated.findViewById<TextView>(R.id.widget_sleep_timer_badge)
        assertEquals(View.VISIBLE, sleepBadge.visibility)
        assertTrue(sleepBadge.text.toString().contains("15m"))

        // Clean up timer state
        com.droid.mediawidget.service.SleepTimerManager.cancel(context, store)
    }

    @Test
    fun widgetBackdrop_hasNoHardcodedClipToOutlineAndUsesFitXY() {
        val inflated = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = WidgetSettings(cornerRadiusDp = 4),
            mediaState = MediaTrackState()
        ).apply(context, FrameLayout(context))

        val cardContainer = inflated.findViewById<View>(R.id.widget_card_container)
        val backdrop = inflated.findViewById<android.widget.ImageView>(R.id.widget_backdrop_image)
        assertEquals(false, cardContainer.clipToOutline)
        assertEquals(false, backdrop.clipToOutline)
        assertEquals(android.widget.ImageView.ScaleType.FIT_XY, backdrop.scaleType)
    }

    @Test
    fun estimateContentHeightDp_matchesVisibleSectionsInsteadOfInflatedMaxHeight() {
        val collapsedSettings = WidgetSettings(isVolumeSliderExpanded = false)
        val expandedSettings = WidgetSettings(isVolumeSliderExpanded = true)

        val compactHeight = MediaControlWidgetProvider.estimateContentHeightDp(
            elementsToRender = listOf(WidgetElement.TRACK_INFO, WidgetElement.TRANSPORT_CONTROLS),
            settings = collapsedSettings,
            visibleLauncherCount = 0,
            maxVisibleSourceRows = 1
        )
        val standardHeight = MediaControlWidgetProvider.estimateContentHeightDp(
            elementsToRender = WidgetElement.DEFAULT_ORDER,
            settings = collapsedSettings,
            visibleLauncherCount = 8,
            maxVisibleSourceRows = 2
        )
        val expandedHeight = MediaControlWidgetProvider.estimateContentHeightDp(
            elementsToRender = WidgetElement.DEFAULT_ORDER,
            settings = expandedSettings,
            visibleLauncherCount = 8,
            maxVisibleSourceRows = 2
        )

        assertTrue("Standard height ($standardHeight) should exceed compact ($compactHeight)", standardHeight > compactHeight)
        assertTrue("Expanded height ($expandedHeight) should exceed collapsed ($standardHeight)", expandedHeight > standardHeight)
    }

    @Test
    fun requestProgressOnlyUpdate_updatesOnlyProgressFieldsWithoutBitmaps() {
        val track = MediaTrackState(
            title = "Progress Test",
            artist = "Artist",
            positionMs = 90_000L,
            durationMs = 180_000L,
            isPlaying = true
        )
        val partialViews = MediaControlWidgetProvider.buildProgressOnlyRemoteViews(context, track)
        val parent = FrameLayout(context)
        val inflated = partialViews.apply(context, parent)

        assertEquals("01:30", inflated.findViewById<TextView>(R.id.widget_time_elapsed).text.toString())
        assertEquals("03:00", inflated.findViewById<TextView>(R.id.widget_time_total).text.toString())
        assertEquals(50, inflated.findViewById<ProgressBar>(R.id.widget_progress_bar).progress)
        // Backdrop image must remain untouched (null drawable) in progress-only partial RemoteViews
        val backdrop = inflated.findViewById<android.widget.ImageView>(R.id.widget_backdrop_image)
        assertEquals(null, backdrop.drawable)

        // Verify requestProgressOnlyUpdate executes safely both before and after a full update
        MediaControlWidgetProvider.hasCompletedFullUpdate = false
        MediaControlWidgetProvider.requestProgressOnlyUpdate(context)
        MediaControlWidgetProvider.hasCompletedFullUpdate = true
        MediaControlWidgetProvider.requestProgressOnlyUpdate(context)
    }

    @Test
    fun resolveWidgetDimensionsDp_prefersLandscapeSizeFromOptionAppWidgetSizesAndFallback() {
        val portraitCtx = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                orientation = Configuration.ORIENTATION_PORTRAIT
            }
        )
        val landscapeCtx = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                orientation = Configuration.ORIENTATION_LANDSCAPE
            }
        )

        val sizesOptions = Bundle().apply {
            putParcelableArrayList(
                AppWidgetManager.OPTION_APPWIDGET_SIZES,
                arrayListOf(SizeF(320f, 260f), SizeF(520f, 280f))
            )
        }
        assertEquals(520 to 280, MediaControlWidgetProvider.resolveWidgetDimensionsDp(landscapeCtx, sizesOptions))
        assertEquals(320 to 260, MediaControlWidgetProvider.resolveWidgetDimensionsDp(portraitCtx, sizesOptions))

        val fallbackOptions = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 540)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 240)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 320)
        }
        assertEquals(540 to 240, MediaControlWidgetProvider.resolveWidgetDimensionsDp(landscapeCtx, fallbackOptions))
        assertEquals(300 to 320, MediaControlWidgetProvider.resolveWidgetDimensionsDp(portraitCtx, fallbackOptions))
    }

    @Test
    fun estimateContentHeightDp_accountsForExpandedVolumeRowGapsAndPager() {
        val baseElements = listOf(
            WidgetElement.TRACK_INFO,
            WidgetElement.PROGRESS_BAR,
            WidgetElement.TRANSPORT_CONTROLS,
            WidgetElement.VOLUME_SLIDER,
            WidgetElement.SOURCE_LAUNCHERS
        )
        val collapsed1Row = MediaControlWidgetProvider.estimateContentHeightDp(
            elementsToRender = baseElements,
            settings = WidgetSettings(isVolumeSliderExpanded = false),
            visibleLauncherCount = 4,
            maxVisibleSourceRows = 2
        )
        val expanded1Row = MediaControlWidgetProvider.estimateContentHeightDp(
            elementsToRender = baseElements,
            settings = WidgetSettings(isVolumeSliderExpanded = true),
            visibleLauncherCount = 4,
            maxVisibleSourceRows = 2
        )
        assertEquals(44, expanded1Row - collapsed1Row)

        val collapsed2Rows = MediaControlWidgetProvider.estimateContentHeightDp(
            elementsToRender = baseElements,
            settings = WidgetSettings(isVolumeSliderExpanded = false),
            visibleLauncherCount = 8,
            maxVisibleSourceRows = 2
        )
        assertEquals(48, collapsed2Rows - collapsed1Row) // 42dp row + 6dp margin

        val collapsed3RowsWithPager = MediaControlWidgetProvider.estimateContentHeightDp(
            elementsToRender = baseElements,
            settings = WidgetSettings(isVolumeSliderExpanded = false),
            visibleLauncherCount = 10,
            maxVisibleSourceRows = 2
        )
        assertEquals(34, collapsed3RowsWithPager - collapsed2Rows) // 34dp pager bar
    }

    @Test
    fun tightFitOverflowGuard_reducesVerticalPaddingAndCapsSourceRowsWhenHeightIsTight() {
        val tightOptions = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 360)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 250)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 250)
        }
        val settings = WidgetSettings(isVolumeSliderExpanded = true)
        val inflated = MediaControlWidgetProvider.buildRemoteViewsForProfile(
            context = context,
            settings = settings,
            mediaState = MediaTrackState(),
            options = tightOptions
        ).apply(context, FrameLayout(context))

        val density = context.resources.displayMetrics.density
        val contentContainer = inflated.findViewById<LinearLayout>(R.id.widget_content_container)
        val expectedTightPadPx = (8 * density).toInt()
        assertEquals(expectedTightPadPx, contentContainer.paddingTop)
        assertEquals(expectedTightPadPx, contentContainer.paddingBottom)
        assertEquals(View.GONE, inflated.findViewById<View>(R.id.widget_sources_row_2_container).visibility)
    }
}
