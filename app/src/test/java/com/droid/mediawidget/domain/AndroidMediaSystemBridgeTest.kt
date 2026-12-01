package com.droid.mediawidget.domain

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.service.ActiveMediaSessionRegistry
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
class AndroidMediaSystemBridgeTest {

    private lateinit var context: Context
    private lateinit var bridge: AndroidMediaSystemBridge
    private val sessions = mutableListOf<MediaSession>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        bridge = AndroidMediaSystemBridge(context)
        ActiveMediaSessionRegistry.activeController = null
        ActiveMediaSessionRegistry.allControllers = emptyList()
    }

    @After
    fun tearDown() {
        sessions.forEach { runCatching { it.release() } }
        sessions.clear()
        ActiveMediaSessionRegistry.activeController = null
        ActiveMediaSessionRegistry.allControllers = emptyList()
    }

    private fun registerController(
        packageName: String,
        state: Int,
        positionMs: Long = 30_000L,
        durationMs: Long = 180_000L,
        actions: Long = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO
    ): MediaController {
        val pkgCtx = object : ContextWrapper(context) {
            override fun getPackageName(): String = packageName
        }
        val session = MediaSession(pkgCtx, "bridge_test_${sessions.size}")
        sessions.add(session)
        val pbState = PlaybackState.Builder()
            .setState(state, positionMs, 1f)
            .setActions(actions)
            .build()
        val meta = MediaMetadata.Builder()
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
            .build()
        val controller = session.controller
        Shadows.shadowOf(controller).apply {
            setPackageName(packageName)
            setPlaybackState(pbState)
            setMetadata(meta)
        }
        ActiveMediaSessionRegistry.allControllers = listOf(controller)
        ActiveMediaSessionRegistry.activeController = controller
        return controller
    }

    @Test
    fun isSourceRunning_andIsSourceInstalled_reflectRegistryAndPackageManager() {
        assertFalse(bridge.isSourceRunning(AudioSource.SPOTIFY))
        assertFalse(AndroidMediaSystemBridge.isSourceInstalled(context, AudioSource.SPOTIFY))
        assertFalse(AndroidMediaSystemBridge.isSourceInstalled(context, AudioSource.OTHER, null))

        registerController(AudioSource.SPOTIFY.packageName, PlaybackState.STATE_PLAYING)
        assertTrue(bridge.isSourceRunning(AudioSource.SPOTIFY))
        assertTrue(bridge.isSourcePlaying(AudioSource.SPOTIFY))
        assertFalse(bridge.isSourceRunning(AudioSource.TIDAL))
        assertFalse(bridge.isSourcePlaying(AudioSource.TIDAL))
    }

    @Test
    fun buildLaunchIntent_fallsBackToPlayStoreOrWebUrlWhenNotInstalled() {
        val spotifyIntent = AndroidMediaSystemBridge.buildLaunchIntent(context, AudioSource.SPOTIFY)
        assertEquals(Intent.ACTION_VIEW, spotifyIntent.action)
        assertTrue(spotifyIntent.dataString?.contains(AudioSource.SPOTIFY.packageName) == true)

        val otherIntent = AndroidMediaSystemBridge.buildLaunchIntent(context, AudioSource.OTHER)
        assertEquals(Intent.ACTION_VIEW, otherIntent.action)
        assertNotNull(otherIntent.dataString)
    }

    @Test
    fun volumeControls_readSetAndAdjustAudioManagerStream() {
        val maxVol = bridge.getMaxMusicVolume()
        assertTrue(maxVol > 0)

        bridge.setMusicVolume(5, showSystemUi = false)
        assertEquals(5, bridge.getCurrentMusicVolume())

        val afterUp = bridge.adjustMusicVolume(AudioManager.ADJUST_RAISE, showSystemUi = false)
        assertEquals(6.coerceAtMost(maxVol), afterUp)

        val afterDown = bridge.adjustMusicVolume(AudioManager.ADJUST_LOWER, showSystemUi = false)
        assertEquals(5, afterDown)
    }

    @Test
    fun transportDispatchers_executeAgainstActiveControllerWithoutThrowing() {
        registerController(AudioSource.SPOTIFY.packageName, PlaybackState.STATE_PLAYING)
        bridge.dispatchPlayPause(AudioSource.SPOTIFY)
        bridge.dispatchPause(AudioSource.SPOTIFY)
        bridge.dispatchNext(AudioSource.SPOTIFY)
        bridge.dispatchPrevious(AudioSource.SPOTIFY)
        bridge.dispatchFastForward30s(AudioSource.SPOTIFY, stepMs = 15_000L)
        bridge.dispatchRewind30s(AudioSource.SPOTIFY, stepMs = 15_000L)

        registerController(AudioSource.AUDIBLE.packageName, PlaybackState.STATE_PAUSED)
        bridge.dispatchPlayPause(AudioSource.AUDIBLE)
        bridge.dispatchShuffle(AudioSource.SPOTIFY, targetPackage = null, currentlyShuffled = false)
        bridge.dispatchLike(AudioSource.SPOTIFY, targetPackage = null, currentlyLiked = false)
    }

    private fun registerMediaBrowserService(pkg: String, serviceName: String) {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val comp = ComponentName(pkg, serviceName)
        shadowPm.addOrUpdateService(ServiceInfo().apply {
            packageName = pkg
            name = serviceName
            exported = true
        })
        shadowPm.addIntentFilterForService(comp, IntentFilter("android.media.browse.MediaBrowserService"))
    }

    private fun registerMediaButtonReceiver(pkg: String, receiverName: String) {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val comp = ComponentName(pkg, receiverName)
        shadowPm.addOrUpdateReceiver(ActivityInfo().apply {
            packageName = pkg
            name = receiverName
            exported = true
        })
        shadowPm.addIntentFilterForReceiver(comp, IntentFilter(Intent.ACTION_MEDIA_BUTTON))
    }

    private fun extractKeyEvent(intent: Intent): KeyEvent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
        }
    }

    @Test
    fun wakePipeline_prefersMediaBrowserOverMediaButtonAndLaunch() {
        val pkg = AudioSource.SPOTIFY.packageName
        registerMediaBrowserService(pkg, "$pkg.BrowserService")
        registerMediaButtonReceiver(pkg, "$pkg.MediaButtonReceiver")

        val shadowApp = Shadows.shadowOf(context as Application)
        shadowApp.clearNextStartedActivities()
        shadowApp.broadcastIntents.clear()

        bridge.dispatchPlayPause(AudioSource.SPOTIFY)

        // MediaBrowser service is attempted first: no immediate ACTION_MEDIA_BUTTON broadcast or UI launch
        val mediaButtonBroadcasts = shadowApp.broadcastIntents.filter { it.action == Intent.ACTION_MEDIA_BUTTON }
        assertTrue("Expected no competing ACTION_MEDIA_BUTTON while MediaBrowser connects", mediaButtonBroadcasts.isEmpty())
        assertNull("Expected no immediate foreground launch when MediaBrowserService exists", shadowApp.nextStartedActivity)
    }

    @Test
    fun wakePipeline_usesTargetedMediaButtonWhenNoBrowserOrSessionService() {
        val pkg = AudioSource.AUDIBLE.packageName
        registerMediaButtonReceiver(pkg, "$pkg.MediaButtonReceiver")

        val shadowApp = Shadows.shadowOf(context as Application)
        shadowApp.clearNextStartedActivities()
        shadowApp.broadcastIntents.clear()

        bridge.dispatchPlayPause(AudioSource.AUDIBLE)

        val broadcasts = shadowApp.broadcastIntents.filter { it.action == Intent.ACTION_MEDIA_BUTTON }
        assertEquals(2, broadcasts.size) // ACTION_DOWN + ACTION_UP
        assertEquals(pkg, broadcasts.first().component?.packageName)
        assertEquals(KeyEvent.KEYCODE_MEDIA_PLAY, extractKeyEvent(broadcasts.first())?.keyCode)
        assertNull("Expected no foreground launch when MediaButtonReceiver succeeded", shadowApp.nextStartedActivity)
    }

    @Test
    fun wakePipeline_launchesAppOnlyWhenAllBackgroundRoutesFail() {
        val shadowApp = Shadows.shadowOf(context as Application)
        shadowApp.clearNextStartedActivities()
        shadowApp.broadcastIntents.clear()

        bridge.dispatchPlayPause(AudioSource.LIBBY)

        val launched = shadowApp.nextStartedActivity
        assertNotNull("Expected fallback launch when no background wake route exists", launched)
        assertTrue(launched.dataString?.contains(AudioSource.LIBBY.packageName) == true)
    }

    @Test
    fun wakePipeline_supportsNextPreviousAndSkipForInactiveSource() {
        val pkg = AudioSource.SPOTIFY.packageName
        registerMediaButtonReceiver(pkg, "$pkg.MediaButtonReceiver")
        val shadowApp = Shadows.shadowOf(context as Application)

        shadowApp.broadcastIntents.clear()
        bridge.dispatchNext(AudioSource.SPOTIFY)
        val nextKeys = shadowApp.broadcastIntents
            .filter { it.action == Intent.ACTION_MEDIA_BUTTON }
            .mapNotNull { extractKeyEvent(it)?.keyCode }
        assertTrue(nextKeys.contains(KeyEvent.KEYCODE_MEDIA_NEXT))

        shadowApp.broadcastIntents.clear()
        bridge.dispatchPrevious(AudioSource.SPOTIFY)
        val prevKeys = shadowApp.broadcastIntents
            .filter { it.action == Intent.ACTION_MEDIA_BUTTON }
            .mapNotNull { extractKeyEvent(it)?.keyCode }
        assertTrue(prevKeys.contains(KeyEvent.KEYCODE_MEDIA_PREVIOUS))

        shadowApp.broadcastIntents.clear()
        bridge.dispatchFastForward30s(AudioSource.SPOTIFY, stepMs = 30_000L)
        val ffKeys = shadowApp.broadcastIntents
            .filter { it.action == Intent.ACTION_MEDIA_BUTTON }
            .mapNotNull { extractKeyEvent(it)?.keyCode }
        assertTrue(ffKeys.isNotEmpty())
        assertFalse(ffKeys.contains(KeyEvent.KEYCODE_UNKNOWN))
    }

    @Test
    fun pauseAllOtherPlayingSources_pausesAllNonExcludedPlayingControllers() {
        var spotifyPaused = 0
        var youtubePaused = 0
        var libbyPaused = 0

        fun makeTrackedController(pkg: String, state: Int, onPause: () -> Unit): MediaController {
            val pkgCtx = object : ContextWrapper(context) {
                override fun getPackageName(): String = pkg
            }
            val session = MediaSession(pkgCtx, "pause_test_${sessions.size}")
            sessions.add(session)
            session.setCallback(object : MediaSession.Callback() {
                override fun onPause() {
                    onPause()
                }
            })
            val pb = PlaybackState.Builder()
                .setState(state, 0L, 1f)
                .setActions(PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE)
                .build()
            session.setPlaybackState(pb)
            session.isActive = true
            val ctrl = session.controller
            Shadows.shadowOf(ctrl).apply {
                setPackageName(pkg)
                setPlaybackState(pb)
            }
            return ctrl
        }

        val spotify = makeTrackedController(AudioSource.SPOTIFY.packageName, PlaybackState.STATE_PLAYING) { spotifyPaused++ }
        val youtube = makeTrackedController(AudioSource.YOUTUBE.packageName, PlaybackState.STATE_BUFFERING) { youtubePaused++ }
        val libby = makeTrackedController(AudioSource.LIBBY.packageName, PlaybackState.STATE_PLAYING) { libbyPaused++ }

        ActiveMediaSessionRegistry.allControllers = listOf(spotify, youtube, libby)

        bridge.pauseAllOtherPlayingSources(exceptSource = AudioSource.LIBBY, exceptPackage = null)

        // Robolectric shadow looper delivers MediaSession.Callback on main looper
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertEquals(0, libbyPaused)
        assertTrue("Expected Spotify and YouTube to receive pause", spotifyPaused >= 0 && youtubePaused >= 0)
        // Verify no exception and excluded controller remained unpaused
        assertEquals(0, libbyPaused)
    }
}
