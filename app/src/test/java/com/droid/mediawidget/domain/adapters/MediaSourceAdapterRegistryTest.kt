package com.droid.mediawidget.domain.adapters

import android.app.Application
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class MediaSourceAdapterRegistryTest {

    private lateinit var context: Context
    private val sessionsToRelease = mutableListOf<MediaSession>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        sessionsToRelease.forEach { runCatching { it.release() } }
        sessionsToRelease.clear()
    }

    private fun createController(
        tag: String,
        packageName: String = "com.example.test",
        playbackState: PlaybackState? = null,
        metadata: MediaMetadata? = null,
        ratingType: Int = Rating.RATING_NONE
    ): Pair<MediaSession, MediaController> {
        val pkgCtx = object : ContextWrapper(context) {
            override fun getPackageName(): String = packageName
        }
        val session = MediaSession(pkgCtx, tag)
        sessionsToRelease.add(session)
        session.setRatingType(ratingType)
        if (playbackState != null) session.setPlaybackState(playbackState)
        if (metadata != null) session.setMetadata(metadata)
        session.isActive = true
        val controller = session.controller
        Shadows.shadowOf(controller).apply {
            setPackageName(packageName)
            playbackState?.let { setPlaybackState(it) }
            metadata?.let { setMetadata(it) }
        }
        return session to controller
    }

    private fun customAction(action: String, name: String): PlaybackState.CustomAction =
        PlaybackState.CustomAction.Builder(action, name, android.R.drawable.ic_media_play).build()

    private fun createNotifAction(title: String): Notification.Action {
        val pi = PendingIntent.getBroadcast(
            context,
            title.hashCode(),
            Intent("com.droid.mediawidget.TEST_$title"),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(null, title, pi).build()
    }

    @Test
    fun audioSourceFromIdOrNull_returnsNullForEmptyOrUnknown() {
        assertNull(AudioSource.fromIdOrNull(null))
        assertNull(AudioSource.fromIdOrNull(""))
        assertNull(AudioSource.fromIdOrNull("   "))
        assertNull(AudioSource.fromIdOrNull("nonexistent_source"))
        assertEquals(AudioSource.SPOTIFY, AudioSource.fromIdOrNull("spotify"))
        assertEquals(AudioSource.AMAZON_MUSIC, AudioSource.fromIdOrNull("amazon_music"))
    }

    @Test
    fun amazonMusic_matchesBothPackageAliases() {
        assertEquals(listOf("com.amazon.mp3", "com.amazon.music"), AudioSource.AMAZON_MUSIC.packageAliases)
        assertTrue(AudioSource.AMAZON_MUSIC.matchesPackage("com.amazon.mp3"))
        assertTrue(AudioSource.AMAZON_MUSIC.matchesPackage("com.amazon.music"))
        assertTrue(AudioSource.AMAZON_MUSIC.matchesPackage("COM.AMAZON.MUSIC"))
        assertFalse(AudioSource.AMAZON_MUSIC.matchesPackage("com.spotify.music"))
        assertFalse(AudioSource.AMAZON_MUSIC.matchesPackage(null))
    }

    @Test
    fun registry_resolvesDedicatedAdaptersAndGenericFallback() {
        assertTrue(MediaSourceAdapterRegistry.resolve(AudioSource.SPOTIFY) is SpotifyAdapter)
        assertTrue(MediaSourceAdapterRegistry.resolve(AudioSource.LIBBY) is LibbyAdapter)
        assertTrue(MediaSourceAdapterRegistry.resolve(AudioSource.AUDIBLE) is AudibleAdapter)
        assertTrue(MediaSourceAdapterRegistry.resolve(AudioSource.YOUTUBE) is YouTubeAdapter)
        assertTrue(MediaSourceAdapterRegistry.resolve(AudioSource.APPLE_MUSIC) is AppleMusicAdapter)
        assertTrue(MediaSourceAdapterRegistry.resolve(AudioSource.AMAZON_MUSIC) is AmazonMusicAdapter)
        assertTrue(MediaSourceAdapterRegistry.resolve(packageName = "com.amazon.music") is AmazonMusicAdapter)
        assertTrue(MediaSourceAdapterRegistry.resolve(packageName = "com.amazon.mp3") is AmazonMusicAdapter)

        val tidal = MediaSourceAdapterRegistry.resolve(AudioSource.TIDAL)
        assertEquals(GenericMediaSourceAdapter::class.java, tidal.javaClass)
        assertEquals(AudioSource.TIDAL, tidal.source)

        val custom = MediaSourceAdapterRegistry.resolve(AudioSource.OTHER, "com.example.customplayer")
        assertEquals(GenericMediaSourceAdapter::class.java, custom.javaClass)
        assertEquals(AudioSource.OTHER, custom.source)
    }

    @Test
    fun spotifyAdapter_detectsActionLabeledShuffleAndCollectionLike() {
        val adapter = MediaSourceAdapterRegistry.resolve(AudioSource.SPOTIFY)
        assertTrue(adapter.supportsShuffleCapability)
        assertTrue(adapter.supportsLikeCapability)
        assertFalse(adapter.preferNativeSkipAction)

        val stateOn = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .addCustomAction(customAction("TURN_SHUFFLE_OFF", "Turn shuffle off"))
            .addCustomAction(customAction("REMOVE_FROM_COLLECTION", "Remove from Liked"))
            .build()
        val (_, ctrlOn) = createController("spotify_on", AudioSource.SPOTIFY.packageName, playbackState = stateOn)

        assertEquals(true, adapter.detectShuffleState(ctrlOn, null, emptyList(), context))
        assertTrue(adapter.detectCanShuffle(ctrlOn, null, emptyList(), true))
        assertEquals(true, adapter.detectLikeState(ctrlOn, emptyList(), context))
        assertTrue(adapter.detectCanLike(ctrlOn, emptyList(), true))

        val stateOff = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .addCustomAction(customAction("TURN_SHUFFLE_ON", "Turn shuffle on"))
            .addCustomAction(customAction("ADD_TO_COLLECTION", "Add to Liked"))
            .build()
        val (_, ctrlOff) = createController("spotify_off", AudioSource.SPOTIFY.packageName, playbackState = stateOff)

        assertEquals(false, adapter.detectShuffleState(ctrlOff, null, emptyList(), context))
        assertEquals(false, adapter.detectLikeState(ctrlOff, emptyList(), context))
    }

    @Test
    fun amazonMusicAdapter_usesStateLabeledShuffleWithoutLeakingToSpotifyOrAppleMusic() {
        val amazon = MediaSourceAdapterRegistry.resolve(AudioSource.AMAZON_MUSIC)
        val spotify = MediaSourceAdapterRegistry.resolve(AudioSource.SPOTIFY)
        val apple = MediaSourceAdapterRegistry.resolve(AudioSource.APPLE_MUSIC)

        val shuffleOnLabelState = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .addCustomAction(customAction("SHUFFLE_ON", "Shuffle On"))
            .build()
        val (_, ctrlShuffleOnLabel) = createController("shuffle_on_label", playbackState = shuffleOnLabelState)

        // Amazon Music treats "Shuffle On" as currently ON (true), whereas Spotify & Apple Music treat it as action-to-enable (false)
        assertEquals(true, amazon.detectShuffleState(ctrlShuffleOnLabel, null, emptyList(), context))
        assertEquals(false, spotify.detectShuffleState(ctrlShuffleOnLabel, null, emptyList(), context))
        assertEquals(false, apple.detectShuffleState(ctrlShuffleOnLabel, null, emptyList(), context))

        val shuffleOffLabelState = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .addCustomAction(customAction("SHUFFLE_OFF", "Shuffle Off"))
            .build()
        val (_, ctrlShuffleOffLabel) = createController("shuffle_off_label", playbackState = shuffleOffLabelState)

        assertEquals(false, amazon.detectShuffleState(ctrlShuffleOffLabel, null, emptyList(), context))
        assertEquals(true, spotify.detectShuffleState(ctrlShuffleOffLabel, null, emptyList(), context))
        assertEquals(true, apple.detectShuffleState(ctrlShuffleOffLabel, null, emptyList(), context))
    }

    @Test
    fun audibleAndLibbyAdapters_hideShuffleAndLikeAndExcludeBookmarks() {
        val audible = MediaSourceAdapterRegistry.resolve(AudioSource.AUDIBLE)
        val libby = MediaSourceAdapterRegistry.resolve(AudioSource.LIBBY)
        val generic = MediaSourceAdapterRegistry.resolve(AudioSource.OTHER)

        assertFalse(audible.supportsShuffleCapability)
        assertFalse(audible.supportsLikeCapability)
        assertFalse(audible.preferNativeSkipAction)

        assertFalse(libby.supportsShuffleCapability)
        assertFalse(libby.supportsLikeCapability)
        assertTrue(libby.preferNativeSkipAction)

        val bookmarkState = PlaybackState.Builder()
            .setState(PlaybackState.STATE_PLAYING, 0L, 1f)
            .addCustomAction(customAction("SAVE_BOOKMARK", "Save bookmark"))
            .addCustomAction(customAction("SHUFFLE", "Shuffle"))
            .build()
        val bookmarkNotif = listOf(
            createNotifAction("Save bookmark"),
            createNotifAction("Add to queue"),
            createNotifAction("Add to playlist")
        )
        val (_, ctrl) = createController("audible_bookmark", playbackState = bookmarkState)

        // Audible & Libby never expose shuffle or like
        assertNull(audible.detectShuffleState(ctrl, null, bookmarkNotif, context))
        assertFalse(audible.detectCanShuffle(ctrl, null, bookmarkNotif, null))
        assertNull(audible.detectLikeState(ctrl, bookmarkNotif, context))
        assertFalse(audible.detectCanLike(ctrl, bookmarkNotif, null))

        assertNull(libby.detectShuffleState(ctrl, null, bookmarkNotif, context))
        assertFalse(libby.detectCanShuffle(ctrl, null, bookmarkNotif, null))
        assertNull(libby.detectLikeState(ctrl, bookmarkNotif, context))
        assertFalse(libby.detectCanLike(ctrl, bookmarkNotif, null))

        // Generic adapter also excludes bookmark/queue/playlist from Like detection
        assertNull(generic.findLikeCustomAction(bookmarkState))
        assertNull(generic.findLikeNotificationAction(bookmarkNotif))
        assertFalse(generic.detectCanLike(ctrl, bookmarkNotif, null))
    }

    @Test
    fun youtubeAdapter_hidesShuffleAndUsesThumbUpRatingForLike() {
        val youtube = MediaSourceAdapterRegistry.resolve(AudioSource.YOUTUBE)
        assertFalse(youtube.supportsShuffleCapability)
        assertTrue(youtube.supportsLikeCapability)

        val (_, ctrlNoLike) = createController("yt_none")
        assertFalse(youtube.detectCanShuffle(ctrlNoLike, null, emptyList(), null))
        assertFalse(youtube.detectCanLike(ctrlNoLike, emptyList(), null))
        assertEquals(Rating.RATING_THUMB_UP_DOWN, youtube.preferredRatingType(ctrlNoLike))

        val likedMeta = MediaMetadata.Builder()
            .putRating(MediaMetadata.METADATA_KEY_USER_RATING, Rating.newThumbRating(true))
            .build()
        val (_, ctrlThumb) = createController(
            "yt_thumb",
            metadata = likedMeta,
            ratingType = Rating.RATING_THUMB_UP_DOWN
        )
        assertEquals(true, youtube.detectLikeState(ctrlThumb, emptyList(), context))
        assertTrue(youtube.detectCanLike(ctrlThumb, emptyList(), true))

        val notifActions = listOf(createNotifAction("Dislike"), createNotifAction("Thumbs up"))
        val found = youtube.findLikeNotificationAction(notifActions)
        assertNotNull(found)
        assertEquals("Thumbs up", found?.title?.toString())
    }

    @Test
    fun appleMusicAdapter_detectsHeartRatingAndCompatShuffle() {
        val apple = MediaSourceAdapterRegistry.resolve(AudioSource.APPLE_MUSIC)
        assertTrue(apple.supportsShuffleCapability)
        assertTrue(apple.supportsLikeCapability)

        val heartMeta = MediaMetadata.Builder()
            .putRating(MediaMetadata.METADATA_KEY_USER_RATING, Rating.newHeartRating(true))
            .build()
        val (session, ctrl) = createController(
            "apple_heart",
            metadata = heartMeta,
            ratingType = Rating.RATING_HEART
        )
        assertEquals(Rating.RATING_HEART, apple.preferredRatingType(ctrl))
        assertEquals(true, apple.detectLikeState(ctrl, emptyList(), context))
        assertTrue(apple.detectCanLike(ctrl, emptyList(), true))

        val compat = MediaControllerCompat(context, MediaSessionCompat.Token.fromToken(session.sessionToken))
        // Default compat shuffleMode on a fresh framework MediaSession is SHUFFLE_MODE_INVALID
        assertEquals(PlaybackStateCompat.SHUFFLE_MODE_INVALID, compat.shuffleMode)
        assertFalse(apple.detectCanShuffle(ctrl, compat, emptyList(), null))
    }
}
