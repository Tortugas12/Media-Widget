package com.droid.mediawidget.service

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droid.mediawidget.data.SharedPreferencesStore
import com.droid.mediawidget.domain.FakeMediaSystemBridge
import com.droid.mediawidget.domain.MediaPlaybackController
import com.droid.mediawidget.model.AudioSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class ActiveMediaSessionRegistryTest {

    private lateinit var context: Context
    private val sessions = mutableListOf<MediaSession>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ActiveMediaSessionRegistry.activeController = null
        ActiveMediaSessionRegistry.allControllers = emptyList()
        ActiveMediaSessionRegistry.updateNotificationActions(AudioSource.SPOTIFY.packageName, null)
        ActiveMediaSessionRegistry.updateNotificationActions(AudioSource.AMAZON_MUSIC.packageName, null)
        context.getSharedPreferences(SharedPreferencesStore.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @After
    fun tearDown() {
        sessions.forEach { runCatching { it.release() } }
        sessions.clear()
        ActiveMediaSessionRegistry.activeController = null
        ActiveMediaSessionRegistry.allControllers = emptyList()
    }

    private fun createController(
        packageName: String,
        playbackState: PlaybackState? = null,
        metadata: MediaMetadata? = null,
        extras: Bundle? = null
    ): MediaController {
        val pkgCtx = object : ContextWrapper(context) {
            override fun getPackageName(): String = packageName
        }
        val session = MediaSession(pkgCtx, "test_${packageName}_${sessions.size}")
        sessions.add(session)
        playbackState?.let { session.setPlaybackState(it) }
        metadata?.let { session.setMetadata(it) }
        extras?.let { session.setExtras(it) }
        session.isActive = true
        val controller = session.controller
        Shadows.shadowOf(controller).apply {
            setPackageName(packageName)
            playbackState?.let { setPlaybackState(it) }
            metadata?.let { setMetadata(it) }
            extras?.let { setExtras(it) }
        }
        return controller
    }

    private fun dummyPendingIntent(): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent("com.droid.mediawidget.TEST_ACTION"),
            PendingIntent.FLAG_IMMUTABLE
        )

    @Test
    fun computeLivePositionMs_handlesNullPausedPlayingAndClamping() {
        assertEquals(0L, ActiveMediaSessionRegistry.computeLivePositionMs(null, 100_000L))

        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
        val updateTime = SystemClock.elapsedRealtime() - 5_000L

        val paused = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PAUSED, 45_000L, 1.0f, updateTime)
            .build()
        assertEquals(45_000L, ActiveMediaSessionRegistry.computeLivePositionMs(paused, 100_000L))

        val playing = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 45_000L, 1.0f, updateTime)
            .build()
        val live = ActiveMediaSessionRegistry.computeLivePositionMs(playing, 100_000L)
        assertTrue("Expected live position >= 49000, was $live", live >= 49_000L)

        val clamped = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 99_000L, 1.0f, updateTime)
            .build()
        assertEquals(100_000L, ActiveMediaSessionRegistry.computeLivePositionMs(clamped, 100_000L))
    }

    @Test
    fun getControllerForSource_andSelectBestController_prioritizesPlayingAndPreferred() {
        val spotifyPaused = createController(
            AudioSource.SPOTIFY.packageName,
            PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 0L, 1f).build()
        )
        val tidalPlaying = createController(
            AudioSource.TIDAL.packageName,
            PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0L, 1f).build()
        )
        val otherStopped = createController(
            "com.example.otherplayer",
            PlaybackState.Builder().setState(PlaybackState.STATE_STOPPED, 0L, 1f).build()
        )

        ActiveMediaSessionRegistry.allControllers = listOf(spotifyPaused, tidalPlaying, otherStopped)

        assertEquals(spotifyPaused, ActiveMediaSessionRegistry.getControllerForSource(AudioSource.SPOTIFY))
        assertEquals(tidalPlaying, ActiveMediaSessionRegistry.getControllerForSource(AudioSource.TIDAL))
        assertEquals(otherStopped, ActiveMediaSessionRegistry.getControllerForSource(AudioSource.OTHER))
        assertEquals(
            tidalPlaying,
            ActiveMediaSessionRegistry.getControllerForSource(AudioSource.SPOTIFY, AudioSource.TIDAL.packageName)
        )
        assertNull(ActiveMediaSessionRegistry.getControllerForSource(AudioSource.AUDIBLE))

        // Outside grace period, an actively playing controller wins over a paused preferred source
        assertEquals(
            tidalPlaying,
            ActiveMediaSessionRegistry.selectBestController(
                listOf(spotifyPaused, tidalPlaying),
                preferredSource = AudioSource.SPOTIFY,
                inSwitchGracePeriod = false
            )
        )
        // Inside grace period, preferred source is kept even if paused
        assertEquals(
            spotifyPaused,
            ActiveMediaSessionRegistry.selectBestController(
                listOf(spotifyPaused, tidalPlaying),
                preferredSource = AudioSource.SPOTIFY,
                inSwitchGracePeriod = true
            )
        )
        // Without preferred source, playing controller wins
        assertEquals(
            tidalPlaying,
            ActiveMediaSessionRegistry.selectBestController(listOf(spotifyPaused, tidalPlaying), null, false)
        )
        assertNull(ActiveMediaSessionRegistry.selectBestController(emptyList(), AudioSource.SPOTIFY, false))
    }

    @Test
    fun detectShuffleState_readsExtrasCustomActionsAndAmazonInversion() {
        val stateWithMode = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .setExtras(Bundle().apply { putInt("shuffle_mode", 1) })
            .build()
        assertEquals(
            true,
            ActiveMediaSessionRegistry.detectShuffleState(createController(AudioSource.SPOTIFY.packageName, stateWithMode))
        )

        val ctrlWithExtra = createController(
            AudioSource.SPOTIFY.packageName,
            PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0L, 1f).build(),
            extras = Bundle().apply { putBoolean("is_shuffled", false) }
        )
        assertEquals(false, ActiveMediaSessionRegistry.detectShuffleState(ctrlWithExtra))

        val spotifyShuffleOffAction = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .addCustomAction("turn_shuffle_off", "Turn shuffle off", android.R.drawable.ic_media_play)
            .build()
        assertEquals(
            true,
            ActiveMediaSessionRegistry.detectShuffleState(createController(AudioSource.SPOTIFY.packageName, spotifyShuffleOffAction))
        )

        // Amazon Music reports inverted shuffle action labels
        val amazonShuffleOnAction = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .addCustomAction("turn_shuffle_on", "Turn shuffle on", android.R.drawable.ic_media_play)
            .build()
        assertEquals(
            true,
            ActiveMediaSessionRegistry.detectShuffleState(
                createController(AudioSource.AMAZON_MUSIC.packageName, amazonShuffleOnAction)
            )
        )
    }

    @Test
    fun detectLikeState_readsMetadataRatingCustomActionsAndNotificationActions() {
        val heartMeta = MediaMetadata.Builder()
            .putRating(MediaMetadata.METADATA_KEY_USER_RATING, Rating.newHeartRating(true))
            .build()
        assertEquals(
            true,
            ActiveMediaSessionRegistry.detectLikeState(
                createController(AudioSource.SPOTIFY.packageName, metadata = heartMeta)
            )
        )

        val unratedMeta = MediaMetadata.Builder()
            .putRating(MediaMetadata.METADATA_KEY_USER_RATING, Rating.newUnratedRating(Rating.RATING_HEART))
            .build()
        assertEquals(
            false,
            ActiveMediaSessionRegistry.detectLikeState(
                createController(AudioSource.SPOTIFY.packageName, metadata = unratedMeta)
            )
        )

        val addLibraryState = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .addCustomAction("add_to_library", "Add to library", android.R.drawable.ic_input_add)
            .build()
        assertEquals(
            false,
            ActiveMediaSessionRegistry.detectLikeState(
                createController(AudioSource.SPOTIFY.packageName, playbackState = addLibraryState)
            )
        )

        val removeLibraryState = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .addCustomAction("remove_from_library", "Remove from library", android.R.drawable.ic_delete)
            .build()
        assertEquals(
            true,
            ActiveMediaSessionRegistry.detectLikeState(
                createController(AudioSource.SPOTIFY.packageName, playbackState = removeLibraryState)
            )
        )

        val dislikeAction = Notification.Action.Builder(
            Icon.createWithResource(context, android.R.drawable.ic_delete),
            "Dislike",
            dummyPendingIntent()
        ).build()
        val likeAction = Notification.Action.Builder(
            Icon.createWithResource(context, android.R.drawable.ic_input_add),
            "Unlike",
            dummyPendingIntent()
        ).build()
        ActiveMediaSessionRegistry.updateNotificationActions(
            AudioSource.AMAZON_MUSIC.packageName,
            arrayOf(dislikeAction, likeAction)
        )
        assertNotNull(ActiveMediaSessionRegistry.findLikeNotificationAction(AudioSource.AMAZON_MUSIC.packageName))
        assertEquals(
            true,
            ActiveMediaSessionRegistry.detectLikeState(
                createController(
                    AudioSource.AMAZON_MUSIC.packageName,
                    PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0L, 1f).build()
                )
            )
        )
    }

    @Test
    fun extractAndPersistControllerState_persistsTrackMetadataAndRespectsGracePeriod() {
        val store = SharedPreferencesStore(context)
        store.putString(MediaPlaybackController.KEY_ACTIVE_SOURCE, AudioSource.SPOTIFY.id)

        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Midnight City")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "M83")
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "Hurry Up, We're Dreaming")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 243_000L)
            .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bitmap)
            .putRating(MediaMetadata.METADATA_KEY_USER_RATING, Rating.newHeartRating(true))
            .build()
        val state = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 30_000L, 1f)
            .setExtras(Bundle().apply { putBoolean("is_shuffled", true) })
            .build()
        val spotifyController = createController(AudioSource.SPOTIFY.packageName, state, metadata)

        ActiveMediaSessionRegistry.extractAndPersistControllerState(context, spotifyController)

        val persisted = MediaPlaybackController(FakeMediaSystemBridge(), store).mediaState.value
        assertEquals("Midnight City", persisted.title)
        assertEquals("M83", persisted.artist)
        assertEquals("Hurry Up, We're Dreaming", persisted.album)
        assertEquals(243_000L, persisted.durationMs)
        assertTrue(persisted.isShuffled)
        assertTrue(persisted.isLiked)

        // Switch away to Tidal and set grace period; stale Spotify updates should be ignored
        store.putString(MediaPlaybackController.KEY_ACTIVE_SOURCE, AudioSource.TIDAL.id)
        store.putString(MediaPlaybackController.KEY_SWITCHED_AWAY_SOURCE, AudioSource.SPOTIFY.id)
        store.putLong(MediaPlaybackController.KEY_SWITCHED_AWAY_TIME, System.currentTimeMillis())

        val newSpotifyMeta = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Should Be Ignored")
            .build()
        val newSpotifyController = createController(AudioSource.SPOTIFY.packageName, state, newSpotifyMeta)
        ActiveMediaSessionRegistry.extractAndPersistControllerState(context, newSpotifyController)

        val afterIgnored = MediaPlaybackController(FakeMediaSystemBridge(), store).mediaState.value
        assertEquals("Midnight City", afterIgnored.title)
    }

    @Test
    fun bufferingBackgroundSpotify_doesNotHijackSelectedSource() {
        val store = SharedPreferencesStore(context)
        store.putString(MediaPlaybackController.KEY_ACTIVE_SOURCE, AudioSource.TIDAL.id)

        val spotifyBuffering = createController(
            AudioSource.SPOTIFY.packageName,
            PlaybackState.Builder().setState(PlaybackState.STATE_BUFFERING, 0L, 1f).build(),
            MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Spotify Buffering").build()
        )
        val tidalPaused = createController(
            AudioSource.TIDAL.packageName,
            PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 0L, 1f).build()
        )

        assertEquals(
            tidalPaused,
            ActiveMediaSessionRegistry.selectBestController(
                listOf(spotifyBuffering, tidalPaused),
                preferredSource = AudioSource.TIDAL,
                inSwitchGracePeriod = false
            )
        )

        ActiveMediaSessionRegistry.extractAndPersistControllerState(context, spotifyBuffering)
        val persisted = MediaPlaybackController(FakeMediaSystemBridge(), store).mediaState.value
        assertEquals(AudioSource.TIDAL, persisted.activeSource)
    }

    @Test
    fun detectCapabilities_andActiveSessionStates_reflectLiveControllers() {
        val spotifyWithActions = createController(
            AudioSource.SPOTIFY.packageName,
            PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
                .addCustomAction("turn_shuffle_on", "Shuffle", android.R.drawable.ic_media_play)
                .addCustomAction("add_to_library", "Like", android.R.drawable.ic_input_add)
                .build()
        )
        val audiblePausedPlain = createController(
            AudioSource.AUDIBLE.packageName,
            PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 0L, 1f).build()
        )

        ActiveMediaSessionRegistry.allControllers = listOf(spotifyWithActions, audiblePausedPlain)

        assertTrue(ActiveMediaSessionRegistry.detectCanShuffle(spotifyWithActions, context))
        assertTrue(ActiveMediaSessionRegistry.detectCanLike(spotifyWithActions, context))
        assertFalse(ActiveMediaSessionRegistry.detectCanShuffle(audiblePausedPlain, context))
        assertFalse(ActiveMediaSessionRegistry.detectCanLike(audiblePausedPlain, context))

        val states = ActiveMediaSessionRegistry.getActiveSessionStates()
        assertEquals(true, states[AudioSource.SPOTIFY.packageName])
        assertEquals(false, states[AudioSource.AUDIBLE.packageName])
        assertEquals(true, ActiveMediaSessionRegistry.getSessionStateForSource(AudioSource.SPOTIFY))
        assertEquals(false, ActiveMediaSessionRegistry.getSessionStateForSource(AudioSource.AUDIBLE))
        assertNull(ActiveMediaSessionRegistry.getSessionStateForSource(AudioSource.LIBBY))
    }

    @Test
    fun selectBestController_honorsPreferredPackageForCustomApps() {
        val customA = createController(
            "com.example.player.a",
            PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 0L, 1f).build()
        )
        val customB = createController(
            "com.example.player.b",
            PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 0L, 1f).build()
        )
        val chosen = ActiveMediaSessionRegistry.selectBestController(
            controllers = listOf(customA, customB),
            preferredSource = AudioSource.OTHER,
            inSwitchGracePeriod = true,
            preferredPackage = "com.example.player.b"
        )
        assertEquals(customB, chosen)
    }

    @Test
    fun extractAndPersistControllerState_emptySwitchedAwayIdDoesNotSuppressSpotify() {
        val store = SharedPreferencesStore(context)
        store.putString(MediaPlaybackController.KEY_ACTIVE_SOURCE, AudioSource.SPOTIFY.id)
        store.putString(MediaPlaybackController.KEY_SWITCHED_AWAY_SOURCE, "")
        store.putLong(MediaPlaybackController.KEY_SWITCHED_AWAY_TIME, System.currentTimeMillis())

        val spotifyMeta = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Starlight")
            .build()
        val spotifyState = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 5_000L, 1f)
            .build()
        val spotifyCtrl = createController(AudioSource.SPOTIFY.packageName, spotifyState, spotifyMeta)

        ActiveMediaSessionRegistry.extractAndPersistControllerState(context, spotifyCtrl)

        val persisted = MediaPlaybackController(FakeMediaSystemBridge(), store).mediaState.value
        assertEquals("Starlight", persisted.title)
    }

    @Test
    fun inspectActiveSession_returnsDiagnosticSnapshotForActiveController() {
        val state = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .addCustomAction("TURN_SHUFFLE_OFF", "Turn shuffle off", android.R.drawable.ic_media_play)
            .build()
        val ctrl = createController(AudioSource.SPOTIFY.packageName, state)
        ActiveMediaSessionRegistry.allControllers = listOf(ctrl)
        ActiveMediaSessionRegistry.activeController = ctrl

        val snapshot = ActiveMediaSessionRegistry.inspectActiveSession(context)
        assertNotNull(snapshot)
        assertEquals(AudioSource.SPOTIFY.packageName, snapshot?.packageName)
        assertEquals("SpotifyAdapter", snapshot?.adapterName)
        assertEquals("PLAYING", snapshot?.playbackStateLabel)
        assertEquals(true, snapshot?.canShuffle)
        assertEquals(true, snapshot?.isShuffled)
        assertTrue(snapshot?.customActions?.any { it.contains("TURN_SHUFFLE_OFF") } == true)
    }

    @Test
    fun dispatchLike_ratingFallbackDispatchesSingleRatingEvent() {
        val pkgCtx = object : ContextWrapper(context) {
            override fun getPackageName(): String = AudioSource.APPLE_MUSIC.packageName
        }
        val session = MediaSession(pkgCtx, "apple_rating_test")
        sessions.add(session)
        var ratingDispatchCount = 0
        session.setCallback(object : MediaSession.Callback() {
            override fun onSetRating(rating: Rating) {
                ratingDispatchCount++
            }
        })
        session.setRatingType(Rating.RATING_HEART)
        session.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0L, 1f).build())
        session.isActive = true
        val ctrl = session.controller
        Shadows.shadowOf(ctrl).apply {
            setPackageName(AudioSource.APPLE_MUSIC.packageName)
            setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0L, 1f).build())
        }
        ActiveMediaSessionRegistry.allControllers = listOf(ctrl)
        ActiveMediaSessionRegistry.activeController = ctrl

        val bridge = com.droid.mediawidget.domain.AndroidMediaSystemBridge(context)
        bridge.dispatchLike(AudioSource.APPLE_MUSIC, null, currentlyLiked = false)

        // Ensure single-dispatch path (either compat or platform, never both)
        assertTrue("Expected at most 1 rating dispatch, got $ratingDispatchCount", ratingDispatchCount <= 1)
    }
}
