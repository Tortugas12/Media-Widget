package com.droid.mediawidget.domain

import com.droid.mediawidget.data.InMemoryPreferencesStore
import com.droid.mediawidget.model.AudioSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MediaPlaybackControllerTest {

    private lateinit var fakeBridge: FakeMediaSystemBridge
    private lateinit var storage: InMemoryPreferencesStore
    private lateinit var controller: MediaPlaybackController

    @Before
    fun setUp() {
        fakeBridge = FakeMediaSystemBridge()
        storage = InMemoryPreferencesStore()
        controller = MediaPlaybackController(fakeBridge, storage)
    }

    @Test
    fun togglePlayPause_dispatchesTargetedEventToActiveSource() {
        controller.setActiveSource(AudioSource.LIBBY)
        controller.togglePlayPause()
        assertEquals(1, fakeBridge.playPauseCallCount)
        assertEquals(AudioSource.LIBBY, fakeBridge.lastTargetSource)
    }

    @Test
    fun rewindAndFastForward30Seconds_adjustsPositionBy30000MsWithinBounds() {
        controller.onExternalMediaBroadcast(
            title = "Midnight Horizon",
            artist = "Aurora Synth",
            album = "Solar Echoes",
            durationMs = 240_000L,
            positionMs = 45_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY
        )

        // Fast forward by 30s -> 75,000ms
        controller.fastForward30Seconds()
        assertEquals(75_000L, controller.mediaState.value.positionMs)
        assertEquals(1, fakeBridge.fastForwardCallCount)

        // Rewind by 30s -> 45,000ms
        controller.rewind30Seconds()
        assertEquals(45_000L, controller.mediaState.value.positionMs)
        assertEquals(1, fakeBridge.rewindCallCount)

        // Rewind by 30s twice -> clamps at 0ms
        controller.rewind30Seconds()
        controller.rewind30Seconds()
        assertEquals(0L, controller.mediaState.value.positionMs)

        // Fast forward near end -> clamps at durationMs (240,000ms)
        controller.onExternalMediaBroadcast(
            title = "Midnight Horizon",
            artist = "Aurora Synth",
            album = "Solar Echoes",
            durationMs = 240_000L,
            positionMs = 225_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY
        )
        controller.fastForward30Seconds()
        assertEquals(240_000L, controller.mediaState.value.positionMs)
    }

    @Test
    fun skipNextAndPrevious_dispatchSystemEventsAndResetPosition() {
        controller.onExternalMediaBroadcast(
            title = "Digital Love",
            artist = "Daft Punk",
            album = "Discovery",
            durationMs = 300_000L,
            positionMs = 120_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY
        )
        controller.skipNext()
        assertEquals(1, fakeBridge.nextCallCount)
        assertEquals(0L, controller.mediaState.value.positionMs)
        // Never invents track data: title stays whatever the player last reported
        assertEquals("Digital Love", controller.mediaState.value.title)

        controller.skipPrevious()
        assertEquals(1, fakeBridge.previousCallCount)
    }

    @Test
    fun defaultState_showsHonestPlaceholderInsteadOfSampleTracks() {
        val state = controller.mediaState.value
        assertEquals(com.droid.mediawidget.model.MediaTrackState.NO_TITLE, state.title)
        assertEquals("", state.artist)
        assertEquals(0L, state.durationMs)
        assertEquals("--:--", state.formattedDuration)
    }

    @Test
    fun volumeSteps_adjustsMatchingHardwareSteps() {
        fakeBridge.currentVolume = 7
        fakeBridge.maxVolume = 15
        controller.syncSystemAudioState()
        assertEquals(7, controller.mediaState.value.volumeLevel)
        assertEquals(47, controller.mediaState.value.volumePercent) // 7/15 rounded

        controller.adjustVolume(1)
        assertEquals(8, controller.mediaState.value.volumeLevel)
        assertEquals(8, fakeBridge.currentVolume)
        assertEquals(53, controller.mediaState.value.volumePercent)

        controller.adjustVolume(-1)
        assertEquals(7, controller.mediaState.value.volumeLevel)
        assertEquals(7, fakeBridge.currentVolume)
        assertEquals(47, controller.mediaState.value.volumePercent)

        // Clamped to 0..maxVolume
        controller.adjustVolume(-50)
        assertEquals(0, controller.mediaState.value.volumeLevel)
        assertEquals(0, fakeBridge.currentVolume)
        assertEquals(0, controller.mediaState.value.volumePercent)

        controller.adjustVolume(50)
        assertEquals(15, controller.mediaState.value.volumeLevel)
        assertEquals(15, fakeBridge.currentVolume)
        assertEquals(100, controller.mediaState.value.volumePercent)
    }

    @Test
    fun volumePercent_followsExternalVolumeChanges() {
        fakeBridge.currentVolume = 7
        controller.syncSystemAudioState()
        assertEquals(7, controller.mediaState.value.volumeLevel)

        // Hardware buttons change the volume outside the app
        fakeBridge.currentVolume = 15
        controller.syncSystemAudioState()
        assertEquals(15, controller.mediaState.value.volumeLevel)
        assertEquals(100, controller.mediaState.value.volumePercent)
    }

    @Test
    fun volumeControls_adjustsVolumeUpDownAndMute() {
        fakeBridge.currentVolume = 7
        fakeBridge.maxVolume = 15
        controller.syncSystemAudioState()
        assertEquals(7, controller.mediaState.value.volumeLevel)
        assertEquals(15, controller.mediaState.value.maxVolumeLevel)

        controller.adjustVolume(1)
        assertEquals(8, controller.mediaState.value.volumeLevel)

        controller.adjustVolume(-3)
        assertEquals(5, controller.mediaState.value.volumeLevel)

        controller.toggleMute()
        assertTrue(controller.mediaState.value.isMuted)
        assertEquals(0, controller.mediaState.value.volumeLevel)

        controller.toggleMute()
        assertFalse(controller.mediaState.value.isMuted)
        assertEquals(5, controller.mediaState.value.volumeLevel)

        // Set volume slider fraction directly (e.g. 60% of 15 = 9)
        controller.setVolumeFraction(0.6f)
        assertEquals(9, controller.mediaState.value.volumeLevel)
        assertFalse(controller.mediaState.value.isMuted)

        controller.setVolumeFraction(0.0f)
        assertEquals(0, controller.mediaState.value.volumeLevel)
        assertTrue(controller.mediaState.value.isMuted)
    }

    @Test
    fun setActiveSource_setsAudioSourceInBackgroundWithoutLaunchingApp() {
        controller.setActiveSource(AudioSource.AUDIBLE)
        assertEquals(AudioSource.AUDIBLE, controller.mediaState.value.activeSource)
        assertEquals(0, fakeBridge.launchedSources.size)
    }

    @Test
    fun setActiveSource_startsSourceInBackgroundIfInactive() {
        assertFalse(fakeBridge.isSourceRunning(AudioSource.LIBBY))
        controller.setActiveSource(AudioSource.LIBBY)
        assertEquals(listOf(AudioSource.LIBBY), fakeBridge.backgroundStartedSources)
        assertTrue(fakeBridge.isSourceRunning(AudioSource.LIBBY))
        assertEquals(0, fakeBridge.launchedSources.size)
    }

    @Test
    fun setActiveSource_doesNotStartInBackgroundIfAlreadyRunning() {
        fakeBridge.runningSources.add(AudioSource.LIBBY)
        controller.setActiveSource(AudioSource.LIBBY)
        assertTrue(fakeBridge.backgroundStartedSources.isEmpty())
        assertEquals(0, fakeBridge.launchedSources.size)
    }

    @Test
    fun selectActiveSource_switchesSourceAndLaunchesApp() {
        controller.onExternalMediaBroadcast(
            title = "Some Song",
            artist = "Some Artist",
            album = null,
            durationMs = 100_000L,
            positionMs = 10_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY
        )
        controller.onSourceAppLaunched(AudioSource.AUDIBLE)
        assertEquals(AudioSource.AUDIBLE, controller.mediaState.value.activeSource)
        assertEquals(listOf(AudioSource.AUDIBLE), fakeBridge.launchedSources)
        // Previous app's track info must not be shown under the new source
        assertEquals(com.droid.mediawidget.model.MediaTrackState.NO_TITLE, controller.mediaState.value.title)
    }

    @Test
    fun setActiveSource_whenOriginalSourceIsPlaying_pausesOriginalSource() {
        controller.onExternalMediaBroadcast(
            title = "Midnight Horizon",
            artist = "Aurora Synth",
            album = "Solar Echoes",
            durationMs = 240_000L,
            positionMs = 45_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY
        )
        fakeBridge.musicActive = true
        assertTrue(controller.mediaState.value.isPlaying)

        controller.setActiveSource(AudioSource.LIBBY)

        assertEquals(1, fakeBridge.pauseAllOtherCallCount)
        assertEquals(AudioSource.LIBBY, fakeBridge.lastPauseAllExceptSource)
        assertEquals(1, fakeBridge.pauseCallCount)
        assertFalse(controller.mediaState.value.isPlaying)
        assertFalse(fakeBridge.musicActive)
        assertEquals(AudioSource.LIBBY, controller.mediaState.value.activeSource)
    }

    @Test
    fun setActiveSource_whenOriginalSourceIsPaused_doesNotTriggerPauseCall() {
        controller.onExternalMediaBroadcast(
            title = "Midnight Horizon",
            artist = "Aurora Synth",
            album = "Solar Echoes",
            durationMs = 240_000L,
            positionMs = 45_000L,
            isPlaying = false,
            source = AudioSource.SPOTIFY
        )
        fakeBridge.musicActive = false
        assertFalse(controller.mediaState.value.isPlaying)

        controller.setActiveSource(AudioSource.LIBBY)

        assertEquals(0, fakeBridge.pauseCallCount)
        assertEquals(AudioSource.LIBBY, controller.mediaState.value.activeSource)
    }

    @Test
    fun switchFromInactiveLibbyToSpotify_doesNotTriggerPauseCall() {
        controller.setActiveSource(AudioSource.LIBBY)
        assertEquals(AudioSource.LIBBY, controller.mediaState.value.activeSource)
        assertFalse(controller.mediaState.value.isPlaying)
        fakeBridge.pauseCallCount = 0

        controller.setActiveSource(AudioSource.SPOTIFY)
        assertEquals(0, fakeBridge.pauseCallCount)
        assertEquals(AudioSource.SPOTIFY, controller.mediaState.value.activeSource)
    }

    @Test
    fun externalPauseBroadcastFromPreviousSource_doesNotRevertUserSelectedSource() {
        // User is playing Spotify
        controller.onExternalMediaBroadcast(
            title = "Track A",
            artist = "Artist A",
            album = null,
            durationMs = 100_000L,
            positionMs = 10_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY
        )
        // User taps Libby once -> pauses Spotify and sets activeSource to LIBBY
        controller.setActiveSource(AudioSource.LIBBY)
        assertEquals(AudioSource.LIBBY, controller.mediaState.value.activeSource)
        assertFalse(controller.mediaState.value.isPlaying)

        // Spotify finishes pausing in the background and broadcasts its paused state
        controller.onExternalMediaBroadcast(
            title = "Track A",
            artist = "Artist A",
            album = null,
            durationMs = 100_000L,
            positionMs = 10_000L,
            isPlaying = false,
            source = AudioSource.SPOTIFY
        )

        // Must still be LIBBY! It should not revert back to Spotify
        assertEquals(AudioSource.LIBBY, controller.mediaState.value.activeSource)
    }

    @Test
    fun externalPlayBroadcastFromOtherSource_switchesActiveSourceWhenActivelyPlaying() {
        controller.setActiveSource(AudioSource.LIBBY)
        assertEquals(AudioSource.LIBBY, controller.mediaState.value.activeSource)

        // External player starts playing music -> widget switches to new playing source
        controller.onExternalMediaBroadcast(
            title = "New Song",
            artist = "New Artist",
            album = "New Album",
            durationMs = 180_000L,
            positionMs = 0L,
            isPlaying = true,
            source = AudioSource.AUDIBLE
        )

        assertEquals(AudioSource.AUDIBLE, controller.mediaState.value.activeSource)
        assertTrue(controller.mediaState.value.isPlaying)
        assertEquals("New Song", controller.mediaState.value.title)
    }

    @Test
    fun switchingBetweenAnySources_pausesOriginalAndSwitchesInOneTap() {
        // Spotify is playing
        controller.onExternalMediaBroadcast(
            title = "Track A",
            artist = "Artist A",
            album = null,
            durationMs = 100_000L,
            positionMs = 10_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY
        )
        fakeBridge.musicActive = true

        // 1. Single tap to Libby
        controller.setActiveSource(AudioSource.LIBBY)
        assertEquals(AudioSource.LIBBY, controller.mediaState.value.activeSource)
        assertFalse(controller.mediaState.value.isPlaying)
        assertEquals(AudioSource.LIBBY, fakeBridge.lastPauseAllExceptSource)

        // Delayed event from Spotify while pausing
        controller.onExternalMediaBroadcast(
            title = "Track A",
            artist = "Artist A",
            album = null,
            durationMs = 100_000L,
            positionMs = 10_000L,
            isPlaying = true, // even if delayed event claims still playing
            source = AudioSource.SPOTIFY
        )
        assertEquals(AudioSource.LIBBY, controller.mediaState.value.activeSource)

        // 2. Single tap from Libby to Audible
        controller.setActiveSource(AudioSource.AUDIBLE)
        assertEquals(AudioSource.AUDIBLE, controller.mediaState.value.activeSource)

        // 3. Single tap from Audible back to Spotify
        controller.setActiveSource(AudioSource.SPOTIFY)
        assertEquals(AudioSource.SPOTIFY, controller.mediaState.value.activeSource)
    }

    @Test
    fun switchingSources_restoresPerSourceMetadataAutomatically() {
        // Spotify playing
        controller.onExternalMediaBroadcast(
            title = "Spotify Track",
            artist = "Spotify Artist",
            album = "Spotify Album",
            durationMs = 200_000L,
            positionMs = 50_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY
        )
        assertEquals("Spotify Track", controller.mediaState.value.title)

        // Switch to Libby and broadcast Libby track
        controller.setActiveSource(AudioSource.LIBBY)
        controller.onExternalMediaBroadcast(
            title = "Libby Audiobook",
            artist = "Author Name",
            album = "Chapter 1",
            durationMs = 900_000L,
            positionMs = 120_000L,
            isPlaying = false,
            source = AudioSource.LIBBY
        )
        assertEquals("Libby Audiobook", controller.mediaState.value.title)
        assertEquals(AudioSource.LIBBY, controller.mediaState.value.activeSource)

        // Switch back to Spotify -> Spotify's track info is restored automatically!
        controller.setActiveSource(AudioSource.SPOTIFY)
        assertEquals(AudioSource.SPOTIFY, controller.mediaState.value.activeSource)
        assertEquals("Spotify Track", controller.mediaState.value.title)
        assertEquals("Spotify Artist", controller.mediaState.value.artist)

        // Switch back to Libby -> Libby's track info is restored automatically!
        controller.setActiveSource(AudioSource.LIBBY)
        assertEquals(AudioSource.LIBBY, controller.mediaState.value.activeSource)
        assertEquals("Libby Audiobook", controller.mediaState.value.title)
        assertEquals("Author Name", controller.mediaState.value.artist)
    }

    @Test
    fun externalSourceBesidesBuiltIns_pausesOriginalAndSwitchesControlsAndMetadata() {
        // 1. Spotify is actively playing
        controller.onExternalMediaBroadcast(
            title = "Spotify Song",
            artist = "Spotify Artist",
            album = "Spotify Album",
            durationMs = 210_000L,
            positionMs = 30_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY
        )
        fakeBridge.musicActive = true
        assertEquals(AudioSource.SPOTIFY, controller.mediaState.value.activeSource)
        assertTrue(controller.mediaState.value.isPlaying)

        // 2. An arbitrary external media player (e.g. SoundCloud) starts playing
        val customPkg = "com.soundcloud.android"
        controller.onExternalMediaBroadcast(
            title = "Starboy",
            artist = "The Weeknd",
            album = "Starboy",
            durationMs = 230_000L,
            positionMs = 15_000L,
            isPlaying = true,
            source = null,
            sourcePackageName = customPkg,
            customDisplayName = "SoundCloud"
        )

        // Verifications:
        // - Spotify was paused
        assertEquals(AudioSource.SPOTIFY, fakeBridge.lastPausedSource)
        // - Active source is OTHER with custom package & name
        assertEquals(AudioSource.OTHER, controller.mediaState.value.activeSource)
        assertEquals(customPkg, controller.mediaState.value.customPackageName)
        assertEquals("SoundCloud", controller.mediaState.value.customDisplayName)
        assertEquals("Starboy", controller.mediaState.value.title)
        assertEquals("The Weeknd", controller.mediaState.value.artist)
        assertTrue(controller.mediaState.value.isPlaying)

        // - Transport controls target the external player package
        controller.togglePlayPause()
        assertEquals(AudioSource.OTHER, fakeBridge.lastTargetSource)
        assertEquals(customPkg, fakeBridge.lastTargetPackage)

        controller.skipNext()
        assertEquals(AudioSource.OTHER, fakeBridge.lastTargetSource)
        assertEquals(customPkg, fakeBridge.lastTargetPackage)

        controller.rewind30Seconds()
        assertEquals(AudioSource.OTHER, fakeBridge.lastTargetSource)
        assertEquals(customPkg, fakeBridge.lastTargetPackage)

        // 3. User taps Spotify button on widget while external player is active
        fakeBridge.musicActive = true
        controller.onExternalMediaBroadcast(
            title = "Starboy",
            artist = "The Weeknd",
            album = "Starboy",
            durationMs = 230_000L,
            positionMs = 15_000L,
            isPlaying = true,
            source = AudioSource.OTHER,
            sourcePackageName = customPkg,
            customDisplayName = "SoundCloud"
        )
        controller.setActiveSource(AudioSource.SPOTIFY)

        // Verifications:
        // - All other playing sources (including external player) were paused
        assertEquals(AudioSource.SPOTIFY, fakeBridge.lastPauseAllExceptSource)
        assertEquals(null, fakeBridge.lastPauseAllExceptPackage)
        // - Widget switches to Spotify
        assertEquals(AudioSource.SPOTIFY, controller.mediaState.value.activeSource)
        assertFalse(controller.mediaState.value.isPlaying)
        // - Spotify track info was restored
        assertEquals("Spotify Song", controller.mediaState.value.title)
        assertEquals("Spotify Artist", controller.mediaState.value.artist)
    }

    @Test
    fun skipForwardAndRewind_usesSelectedSourceSkipInterval() {
        // Spotify: 30s
        controller.setActiveSource(AudioSource.SPOTIFY)
        controller.onExternalMediaBroadcast("Track", "Artist", "Album", 200_000L, 60_000L, true, AudioSource.SPOTIFY)
        controller.fastForward30Seconds()
        assertEquals(90_000L, controller.mediaState.value.positionMs)
        assertEquals(30_000L, fakeBridge.lastSeekStepMs)
        controller.rewind30Seconds()
        assertEquals(60_000L, controller.mediaState.value.positionMs)
        assertEquals(30_000L, fakeBridge.lastSeekStepMs)

        // Libby: 15s
        controller.setActiveSource(AudioSource.LIBBY)
        controller.onExternalMediaBroadcast("Book", "Author", "Chapter", 200_000L, 60_000L, true, AudioSource.LIBBY)
        controller.fastForward30Seconds()
        assertEquals(75_000L, controller.mediaState.value.positionMs)
        assertEquals(15_000L, fakeBridge.lastSeekStepMs)
        controller.rewind30Seconds()
        assertEquals(60_000L, controller.mediaState.value.positionMs)
        assertEquals(15_000L, fakeBridge.lastSeekStepMs)

        // YouTube: 10s
        controller.setActiveSource(AudioSource.YOUTUBE)
        controller.onExternalMediaBroadcast("Video", "Channel", "", 200_000L, 60_000L, true, AudioSource.YOUTUBE)
        controller.fastForward30Seconds()
        assertEquals(70_000L, controller.mediaState.value.positionMs)
        assertEquals(10_000L, fakeBridge.lastSeekStepMs)
        controller.rewind30Seconds()
        assertEquals(60_000L, controller.mediaState.value.positionMs)
        assertEquals(10_000L, fakeBridge.lastSeekStepMs)
    }

    @Test
    fun toggleShuffleAndLike_areDisabledForAllSources() {
        AudioSource.entries.forEach { source ->
            assertFalse("${source.id} should not support shuffle", source.supportsShuffle)
            assertFalse("${source.id} should not support like", source.supportsLike)
            controller.setActiveSource(source)
            controller.toggleShuffle()
            controller.toggleLike()
        }
        assertEquals(0, fakeBridge.shuffleCallCount)
        assertEquals(0, fakeBridge.likeCallCount)
    }

    @Test
    fun emptySwitchedAwayId_neverSuppressesSpotifyBroadcasts() {
        // Fresh store with recent timestamp but empty switchedAwayId must NOT default to SPOTIFY
        storage.putString(MediaPlaybackController.KEY_SWITCHED_AWAY_SOURCE, "")
        storage.putLong(MediaPlaybackController.KEY_SWITCHED_AWAY_TIME, System.currentTimeMillis())

        controller.onExternalMediaBroadcast(
            title = "Blinding Lights",
            artist = "The Weeknd",
            album = "After Hours",
            durationMs = 200_000L,
            positionMs = 15_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY
        )

        assertEquals(AudioSource.SPOTIFY, controller.mediaState.value.activeSource)
        assertEquals("Blinding Lights", controller.mediaState.value.title)
        assertTrue(controller.mediaState.value.isPlaying)
    }

    @Test
    fun togglePlayPause_doesNotRearmSwitchGracePeriod() {
        storage.putLong(MediaPlaybackController.KEY_SWITCHED_AWAY_TIME, 12345L)
        controller.togglePlayPause()
        assertEquals(12345L, storage.getLong(MediaPlaybackController.KEY_SWITCHED_AWAY_TIME, 0L))
    }

    @Test
    fun switchingBetweenTwoCustomApps_pausesOthersAndSuppressesOnlyOutgoingPackage() {
        val pkgA = "com.example.player.a"
        val pkgB = "com.example.player.b"
        controller.setActiveCustomApp(pkgA, "Player A")
        controller.onExternalMediaBroadcast(
            title = "Song A",
            artist = "Artist A",
            album = "Album A",
            durationMs = 180_000L,
            positionMs = 10_000L,
            isPlaying = true,
            source = AudioSource.OTHER,
            sourcePackageName = pkgA,
            customDisplayName = "Player A"
        )
        fakeBridge.musicActive = true

        // Switch from custom app A -> custom app B
        controller.setActiveCustomApp(pkgB, "Player B")
        assertEquals(AudioSource.OTHER, controller.mediaState.value.activeSource)
        assertEquals(pkgB, controller.mediaState.value.customPackageName)
        assertEquals(AudioSource.OTHER, fakeBridge.lastPauseAllExceptSource)
        assertEquals(pkgB, fakeBridge.lastPauseAllExceptPackage)
        assertEquals(pkgA, storage.getString(MediaPlaybackController.KEY_SWITCHED_AWAY_PKG, ""))

        // Stale broadcast from outgoing pkgA during grace period is suppressed
        controller.onExternalMediaBroadcast(
            title = "Stale A",
            artist = "Artist A",
            album = "Album A",
            durationMs = 180_000L,
            positionMs = 12_000L,
            isPlaying = true,
            source = AudioSource.OTHER,
            sourcePackageName = pkgA,
            customDisplayName = "Player A"
        )
        assertEquals(pkgB, controller.mediaState.value.customPackageName)

        // Broadcast from incoming pkgB is accepted immediately
        controller.onExternalMediaBroadcast(
            title = "Song B",
            artist = "Artist B",
            album = "Album B",
            durationMs = 200_000L,
            positionMs = 5_000L,
            isPlaying = true,
            source = AudioSource.OTHER,
            sourcePackageName = pkgB,
            customDisplayName = "Player B"
        )
        assertEquals("Song B", controller.mediaState.value.title)
        assertEquals(pkgB, controller.mediaState.value.customPackageName)
    }

    @Test
    fun shuffleAndLikeOptimisticToggles_surviveImmediateStaleBroadcastDuringSettleWindow() {
        controller.onExternalMediaBroadcast(
            title = "Track",
            artist = "Artist",
            album = "Album",
            durationMs = 200_000L,
            positionMs = 10_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY,
            isShuffled = false,
            isLiked = false,
            canShuffle = true,
            canLike = true
        )

        controller.toggleShuffle()
        controller.toggleLike()
        assertTrue(controller.mediaState.value.isShuffled)
        assertTrue(controller.mediaState.value.isLiked)

        // Immediate stale sync reports old false values within 1500ms settle window
        controller.onExternalMediaBroadcast(
            title = "Track",
            artist = "Artist",
            album = "Album",
            durationMs = 200_000L,
            positionMs = 11_000L,
            isPlaying = true,
            source = AudioSource.SPOTIFY,
            isShuffled = false,
            isLiked = false,
            canShuffle = true,
            canLike = true
        )
        assertTrue(controller.mediaState.value.isShuffled)
        assertTrue(controller.mediaState.value.isLiked)
    }
}
