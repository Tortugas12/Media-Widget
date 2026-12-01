package com.droid.mediawidget.domain

import com.droid.mediawidget.data.PreferencesStore
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.MediaTrackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

interface MediaSystemBridge {
    fun isSourceRunning(source: AudioSource, targetPackage: String? = null): Boolean = false
    fun isSourcePlaying(source: AudioSource, targetPackage: String? = null): Boolean? = null
    fun startSourceInBackground(source: AudioSource, targetPackage: String? = null): Boolean = false
    fun dispatchPlayPause(targetSource: AudioSource? = null, targetPackage: String? = null)
    fun dispatchPause(targetSource: AudioSource? = null, targetPackage: String? = null)
    fun pauseAllOtherPlayingSources(exceptSource: AudioSource, exceptPackage: String? = null) {}
    fun dispatchNext(targetSource: AudioSource? = null, targetPackage: String? = null)
    fun dispatchPrevious(targetSource: AudioSource? = null, targetPackage: String? = null)
    fun dispatchRewind30s(
        targetSource: AudioSource? = null,
        targetPackage: String? = null,
        stepMs: Long = (targetSource ?: AudioSource.SPOTIFY).skipIntervalMs
    )
    fun dispatchFastForward30s(
        targetSource: AudioSource? = null,
        targetPackage: String? = null,
        stepMs: Long = (targetSource ?: AudioSource.SPOTIFY).skipIntervalMs
    )
    fun dispatchShuffle(
        targetSource: AudioSource? = null,
        targetPackage: String? = null,
        currentlyShuffled: Boolean = false
    ) {}
    fun dispatchLike(
        targetSource: AudioSource? = null,
        targetPackage: String? = null,
        currentlyLiked: Boolean = false
    ) {}
    fun getCurrentMusicVolume(): Int
    fun getMaxMusicVolume(): Int
    fun setMusicVolume(level: Int, showSystemUi: Boolean = true)
    fun adjustMusicVolume(direction: Int, showSystemUi: Boolean = true): Int
    fun isSystemMusicActive(): Boolean
    fun launchSourceApp(source: AudioSource, targetPackage: String? = null): Boolean
}

class FakeMediaSystemBridge : MediaSystemBridge {
    var playPauseCallCount = 0
    var pauseCallCount = 0
    var pauseAllOtherCallCount = 0
    var nextCallCount = 0
    var previousCallCount = 0
    var rewindCallCount = 0
    var fastForwardCallCount = 0
    var shuffleCallCount = 0
    var likeCallCount = 0
    var lastTargetSource: AudioSource? = null
    var lastTargetPackage: String? = null
    var lastSeekStepMs: Long = 0L
    var lastPausedSource: AudioSource? = null
    var lastPausedPackage: String? = null
    var lastPauseAllExceptSource: AudioSource? = null
    var lastPauseAllExceptPackage: String? = null
    var currentVolume = 10
    var maxVolume = 15
    var musicActive = false
    var runningSources = mutableSetOf<AudioSource>()
    var backgroundStartedSources = mutableListOf<AudioSource>()
    var launchedSources = mutableListOf<AudioSource>()

    override fun isSourceRunning(source: AudioSource, targetPackage: String?): Boolean = runningSources.contains(source)

    override fun startSourceInBackground(source: AudioSource, targetPackage: String?): Boolean {
        backgroundStartedSources.add(source)
        runningSources.add(source)
        return true
    }

    override fun dispatchPlayPause(targetSource: AudioSource?, targetPackage: String?) {
        playPauseCallCount++
        lastTargetSource = targetSource
        lastTargetPackage = targetPackage
        musicActive = !musicActive
    }

    override fun dispatchPause(targetSource: AudioSource?, targetPackage: String?) {
        pauseCallCount++
        lastPausedSource = targetSource
        lastPausedPackage = targetPackage
        musicActive = false
    }

    override fun pauseAllOtherPlayingSources(exceptSource: AudioSource, exceptPackage: String?) {
        pauseAllOtherCallCount++
        lastPauseAllExceptSource = exceptSource
        lastPauseAllExceptPackage = exceptPackage
        if (musicActive) {
            pauseCallCount++
            musicActive = false
        }
    }

    override fun dispatchNext(targetSource: AudioSource?, targetPackage: String?) {
        nextCallCount++
        lastTargetSource = targetSource
        lastTargetPackage = targetPackage
    }

    override fun dispatchPrevious(targetSource: AudioSource?, targetPackage: String?) {
        previousCallCount++
        lastTargetSource = targetSource
        lastTargetPackage = targetPackage
    }

    override fun dispatchRewind30s(targetSource: AudioSource?, targetPackage: String?, stepMs: Long) {
        rewindCallCount++
        lastTargetSource = targetSource
        lastTargetPackage = targetPackage
        lastSeekStepMs = stepMs
    }

    override fun dispatchFastForward30s(targetSource: AudioSource?, targetPackage: String?, stepMs: Long) {
        fastForwardCallCount++
        lastTargetSource = targetSource
        lastTargetPackage = targetPackage
        lastSeekStepMs = stepMs
    }

    override fun dispatchShuffle(
        targetSource: AudioSource?,
        targetPackage: String?,
        currentlyShuffled: Boolean
    ) {
        shuffleCallCount++
        lastTargetSource = targetSource
        lastTargetPackage = targetPackage
    }

    override fun dispatchLike(targetSource: AudioSource?, targetPackage: String?, currentlyLiked: Boolean) {
        likeCallCount++
        lastTargetSource = targetSource
        lastTargetPackage = targetPackage
    }

    override fun getCurrentMusicVolume(): Int = currentVolume

    override fun getMaxMusicVolume(): Int = maxVolume

    override fun setMusicVolume(level: Int, showSystemUi: Boolean) {
        currentVolume = level.coerceIn(0, maxVolume)
    }

    override fun adjustMusicVolume(direction: Int, showSystemUi: Boolean): Int {
        currentVolume = (currentVolume + direction).coerceIn(0, maxVolume)
        return currentVolume
    }

    override fun isSystemMusicActive(): Boolean = musicActive

    override fun launchSourceApp(source: AudioSource, targetPackage: String?): Boolean {
        launchedSources.add(source)
        return true
    }
}

/**
 * Drives playback and volume through [MediaSystemBridge], directing playback actions
 * specifically to the currently selected audio source.
 */
class MediaPlaybackController(
    private val bridge: MediaSystemBridge,
    private val store: PreferencesStore
) {
    private var preMuteVolume: Int = store.getInt(KEY_PRE_MUTE_VOLUME, 8).coerceAtLeast(1)

    private val _mediaState = MutableStateFlow(loadOrInitState())
    val mediaState: StateFlow<MediaTrackState> = _mediaState.asStateFlow()

    private fun loadOrInitState(): MediaTrackState {
        val currentVol = bridge.getCurrentMusicVolume()
        val maxVol = bridge.getMaxMusicVolume().coerceAtLeast(1)
        val savedDuration = store.getLong(KEY_DURATION_MS, 0L).coerceAtLeast(0L)
        val savedPosition = store.getLong(KEY_POSITION_MS, 0L)
            .coerceAtLeast(0L)
            .let { if (savedDuration > 0L) it.coerceAtMost(savedDuration) else it }
        val customPkg = store.getString(KEY_CUSTOM_PKG, "").takeIf { it.isNotEmpty() }
        val customName = store.getString(KEY_CUSTOM_NAME, "").takeIf { it.isNotEmpty() }
        return MediaTrackState(
            title = store.getString(KEY_TITLE, MediaTrackState.NO_TITLE),
            artist = store.getString(KEY_ARTIST, MediaTrackState.NO_ARTIST),
            album = store.getString(KEY_ALBUM, ""),
            isPlaying = store.getBoolean(KEY_IS_PLAYING, bridge.isSystemMusicActive()),
            positionMs = savedPosition,
            durationMs = savedDuration,
            activeSource = AudioSource.fromId(store.getString(KEY_ACTIVE_SOURCE, AudioSource.SPOTIFY.id)),
            customPackageName = customPkg,
            customDisplayName = customName,
            isShuffled = store.getBoolean(KEY_IS_SHUFFLED, false),
            isLiked = store.getBoolean(KEY_IS_LIKED, false),
            canShuffle = store.getBoolean(KEY_CAN_SHUFFLE, false),
            canLike = store.getBoolean(KEY_CAN_LIKE, false)
        ).withVolume(currentVol, maxVol)
    }

    /** Effective skip step for the active source, honoring the user's global override. */
    private fun skipStepMs(source: AudioSource): Long {
        val override = store.getInt(com.droid.mediawidget.data.WidgetSettingsRepository.KEY_SKIP_INTERVAL_OVERRIDE, 0)
        val seconds = override.takeIf { it in com.droid.mediawidget.model.WidgetSettings.SKIP_INTERVAL_OPTIONS }
            ?: source.skipIntervalSeconds
        return seconds * 1000L
    }

    /** Applies the current system volume [level] (of [max] real steps). */
    private fun MediaTrackState.withVolume(level: Int, max: Int): MediaTrackState = copy(
        volumeLevel = level,
        maxVolumeLevel = max,
        isMuted = level == 0
    )

    fun togglePlayPause() {
        val current = _mediaState.value
        val now = System.currentTimeMillis()
        store.putLong(KEY_LAST_TOGGLE_MS, now)
        bridge.dispatchPlayPause(current.activeSource, current.customPackageName)
        updateAndPersist(current.copy(isPlaying = !current.isPlaying))
    }

    fun skipNext() {
        val current = _mediaState.value
        bridge.dispatchNext(current.activeSource, current.customPackageName)
        updateAndPersist(current.copy(positionMs = 0L))
    }

    fun skipPrevious() {
        val current = _mediaState.value
        bridge.dispatchPrevious(current.activeSource, current.customPackageName)
        updateAndPersist(current.copy(positionMs = 0L))
    }

    fun rewind30Seconds() {
        val current = _mediaState.value
        val stepMs = skipStepMs(current.activeSource)
        bridge.dispatchRewind30s(current.activeSource, current.customPackageName, stepMs)
        seekEstimate(-stepMs)
    }

    fun fastForward30Seconds() {
        val current = _mediaState.value
        val stepMs = skipStepMs(current.activeSource)
        bridge.dispatchFastForward30s(current.activeSource, current.customPackageName, stepMs)
        seekEstimate(stepMs)
    }

    /** Only dispatches when the active session actually exposes a shuffle action. */
    fun toggleShuffle() {
        val current = _mediaState.value
        if (!current.canShuffle && !current.activeSource.supportsShuffle) return
        store.putLong(KEY_LAST_SHUFFLE_TOGGLE_MS, System.currentTimeMillis())
        bridge.dispatchShuffle(current.activeSource, current.customPackageName, current.isShuffled)
        updateAndPersist(current.copy(isShuffled = !current.isShuffled))
    }

    /** Only dispatches when the active session actually exposes a like / rating action. */
    fun toggleLike() {
        val current = _mediaState.value
        if (!current.canLike && !current.activeSource.supportsLike) return
        store.putLong(KEY_LAST_LIKE_TOGGLE_MS, System.currentTimeMillis())
        bridge.dispatchLike(current.activeSource, current.customPackageName, current.isLiked)
        updateAndPersist(current.copy(isLiked = !current.isLiked))
    }

    /** Called when the sleep timer expires: pauses the active source if it is playing. */
    fun pauseForSleepTimer() {
        val current = _mediaState.value
        store.putLong(KEY_LAST_TOGGLE_MS, System.currentTimeMillis())
        bridge.dispatchPause(current.activeSource, current.customPackageName)
        updateAndPersist(current.copy(isPlaying = false))
    }

    private fun seekEstimate(deltaMs: Long) {
        val current = _mediaState.value
        val upper = if (current.durationMs > 0L) current.durationMs else Long.MAX_VALUE
        updateAndPersist(current.copy(positionMs = (current.positionMs + deltaMs).coerceIn(0L, upper)))
    }

    /** Moves the media volume by [delta] real system steps, exactly like the hardware keys. */
    fun adjustVolume(delta: Int) {
        val max = bridge.getMaxMusicVolume().coerceAtLeast(1)
        setVolumeLevel((bridge.getCurrentMusicVolume() + delta).coerceIn(0, max))
    }

    fun setVolumeLevel(level: Int) {
        val max = bridge.getMaxMusicVolume().coerceAtLeast(1)
        val target = level.coerceIn(0, max)
        if (target > 0) {
            preMuteVolume = target
            store.putInt(KEY_PRE_MUTE_VOLUME, preMuteVolume)
        }
        bridge.setMusicVolume(target, showSystemUi = false)
        refreshVolume()
    }

    fun setVolumeFraction(fraction: Float) {
        val max = bridge.getMaxMusicVolume().coerceAtLeast(1)
        setVolumeLevel((fraction.coerceIn(0f, 1f) * max).roundToInt())
    }

    fun toggleMute() {
        val current = _mediaState.value
        val max = bridge.getMaxMusicVolume().coerceAtLeast(1)
        if (current.isMuted || current.volumeLevel == 0) {
            setVolumeLevel(preMuteVolume.coerceIn(1, max))
        } else {
            preMuteVolume = current.volumeLevel.coerceAtLeast(1)
            store.putInt(KEY_PRE_MUTE_VOLUME, preMuteVolume)
            bridge.setMusicVolume(0, showSystemUi = false)
            refreshVolume()
        }
    }

    private fun refreshVolume() {
        val max = bridge.getMaxMusicVolume().coerceAtLeast(1)
        updateAndPersist(_mediaState.value.withVolume(bridge.getCurrentMusicVolume(), max))
    }

    /** Re-reads system volume and playing state (e.g. after hardware button presses). */
    fun syncSystemAudioState() {
        val level = bridge.getCurrentMusicVolume()
        val max = bridge.getMaxMusicVolume().coerceAtLeast(1)
        if (level > 0) {
            preMuteVolume = level
            store.putInt(KEY_PRE_MUTE_VOLUME, preMuteVolume)
        }
        var next = _mediaState.value.withVolume(level, max)
        val sinceToggle = System.currentTimeMillis() - store.getLong(KEY_LAST_TOGGLE_MS, 0L)
        if (sinceToggle > TOGGLE_SETTLE_MS) {
            val selectedPlaying = bridge.isSourcePlaying(next.activeSource, next.customPackageName)
            next = next.copy(isPlaying = selectedPlaying ?: bridge.isSystemMusicActive())
        }
        updateAndPersist(next)
    }

    fun setActiveSource(source: AudioSource) {
        val current = _mediaState.value
        val previousSource = current.activeSource
        if (previousSource != source) {
            bridge.pauseAllOtherPlayingSources(exceptSource = source, exceptPackage = null)
            saveSourceState(previousSource, current)

            val now = System.currentTimeMillis()
            store.putString(KEY_SWITCHED_AWAY_SOURCE, previousSource.id)
            store.putString(KEY_SWITCHED_AWAY_PKG, current.customPackageName ?: "")
            store.putLong(KEY_SWITCHED_AWAY_TIME, now)
            store.putLong(KEY_LAST_TOGGLE_MS, now)

            val restored = loadSourceState(source).copy(
                activeSource = source,
                isPlaying = false,
                volumeLevel = current.volumeLevel,
                maxVolumeLevel = current.maxVolumeLevel,
                isMuted = current.isMuted
            )
            updateAndPersist(restored)
        }
        // If the selected audio source app is not currently running, start it in the background
        if (!bridge.isSourceRunning(source, _mediaState.value.customPackageName)) {
            bridge.startSourceInBackground(source, _mediaState.value.customPackageName)
        }
    }

    fun setActiveCustomApp(packageName: String, displayName: String) {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty()) return
        val current = _mediaState.value
        val isSame = current.activeSource == AudioSource.OTHER &&
            current.customPackageName.equals(cleanPkg, ignoreCase = true)
        if (!isSame) {
            bridge.pauseAllOtherPlayingSources(exceptSource = AudioSource.OTHER, exceptPackage = cleanPkg)
            saveSourceState(current.activeSource, current)
            val now = System.currentTimeMillis()
            store.putString(KEY_SWITCHED_AWAY_SOURCE, current.activeSource.id)
            store.putString(KEY_SWITCHED_AWAY_PKG, current.customPackageName ?: "")
            store.putLong(KEY_SWITCHED_AWAY_TIME, now)
            store.putLong(KEY_LAST_TOGGLE_MS, now)

            val restored = loadCustomAppState(cleanPkg, displayName).copy(
                activeSource = AudioSource.OTHER,
                customPackageName = cleanPkg,
                customDisplayName = displayName,
                isPlaying = false,
                volumeLevel = current.volumeLevel,
                maxVolumeLevel = current.maxVolumeLevel,
                isMuted = current.isMuted
            )
            updateAndPersist(restored)
        }
        if (!bridge.isSourceRunning(AudioSource.OTHER, cleanPkg)) {
            bridge.startSourceInBackground(AudioSource.OTHER, cleanPkg)
        }
    }

    private fun saveSourceState(source: AudioSource, state: MediaTrackState) {
        if (state.title != MediaTrackState.NO_TITLE) {
            val keySuffix = if (source == AudioSource.OTHER && !state.customPackageName.isNullOrBlank()) {
                "pkg_${state.customPackageName}"
            } else {
                source.id
            }
            store.putString("source_title_$keySuffix", state.title)
            store.putString("source_artist_$keySuffix", state.artist)
            store.putString("source_album_$keySuffix", state.album)
            store.putLong("source_duration_$keySuffix", state.durationMs)
            store.putLong("source_pos_$keySuffix", state.positionMs)
            store.putBoolean("source_shuffled_$keySuffix", state.isShuffled)
            store.putBoolean("source_liked_$keySuffix", state.isLiked)
            store.putBoolean("source_can_shuffle_$keySuffix", state.canShuffle)
            store.putBoolean("source_can_like_$keySuffix", state.canLike)
            if (source == AudioSource.OTHER) {
                store.putString("source_title_${source.id}", state.title)
                store.putString("source_artist_${source.id}", state.artist)
                store.putString("source_album_${source.id}", state.album)
                store.putLong("source_duration_${source.id}", state.durationMs)
                store.putLong("source_pos_${source.id}", state.positionMs)
                store.putString("source_pkg_${source.id}", state.customPackageName ?: "")
                store.putString("source_name_${source.id}", state.customDisplayName ?: "")
            }
        }
    }

    private fun loadCustomAppState(packageName: String, displayName: String): MediaTrackState {
        val keySuffix = "pkg_$packageName"
        return MediaTrackState(
            title = store.getString("source_title_$keySuffix", MediaTrackState.NO_TITLE),
            artist = store.getString("source_artist_$keySuffix", MediaTrackState.NO_ARTIST),
            album = store.getString("source_album_$keySuffix", ""),
            durationMs = store.getLong("source_duration_$keySuffix", 0L),
            positionMs = store.getLong("source_pos_$keySuffix", 0L),
            activeSource = AudioSource.OTHER,
            customPackageName = packageName,
            customDisplayName = displayName,
            isShuffled = store.getBoolean("source_shuffled_$keySuffix", false),
            isLiked = store.getBoolean("source_liked_$keySuffix", false),
            canShuffle = store.getBoolean("source_can_shuffle_$keySuffix", false),
            canLike = store.getBoolean("source_can_like_$keySuffix", false)
        )
    }

    private fun loadSourceState(source: AudioSource): MediaTrackState {
        val savedTitle = store.getString("source_title_${source.id}", MediaTrackState.NO_TITLE)
        val savedArtist = store.getString("source_artist_${source.id}", MediaTrackState.NO_ARTIST)
        val savedAlbum = store.getString("source_album_${source.id}", "")
        val savedDuration = store.getLong("source_duration_${source.id}", 0L)
        val savedPos = store.getLong("source_pos_${source.id}", 0L)
        val savedShuffled = store.getBoolean("source_shuffled_${source.id}", false)
        val savedLiked = store.getBoolean("source_liked_${source.id}", false)
        val savedCanShuffle = store.getBoolean("source_can_shuffle_${source.id}", false)
        val savedCanLike = store.getBoolean("source_can_like_${source.id}", false)
        val customPkg = if (source == AudioSource.OTHER) {
            store.getString("source_pkg_${source.id}", "").takeIf { it.isNotEmpty() }
        } else null
        val customName = if (source == AudioSource.OTHER) {
            store.getString("source_name_${source.id}", "").takeIf { it.isNotEmpty() }
        } else null
        return MediaTrackState(
            title = savedTitle,
            artist = savedArtist,
            album = savedAlbum,
            durationMs = savedDuration,
            positionMs = savedPos,
            activeSource = source,
            customPackageName = customPkg,
            customDisplayName = customName,
            isShuffled = savedShuffled,
            isLiked = savedLiked,
            canShuffle = savedCanShuffle,
            canLike = savedCanLike
        )
    }

    fun onSourceAppLaunched(source: AudioSource): Boolean {
        setActiveSource(source)
        return bridge.launchSourceApp(source, _mediaState.value.customPackageName)
    }

    /** Applies track info broadcast by a player app (e.g. Spotify's device broadcast status). */
    fun onExternalMediaBroadcast(
        title: String?,
        artist: String?,
        album: String?,
        durationMs: Long?,
        positionMs: Long?,
        isPlaying: Boolean?,
        source: AudioSource?,
        sourcePackageName: String? = null,
        customDisplayName: String? = null,
        isShuffled: Boolean? = null,
        isLiked: Boolean? = null,
        canShuffle: Boolean? = null,
        canLike: Boolean? = null
    ) {
        val current = _mediaState.value
        val incomingSource = source ?: AudioSource.fromPackageName(sourcePackageName)

        // 1. If this broadcast belongs to the source we recently switched away from, ignore it during the grace period
        val switchedAwayId = store.getString(KEY_SWITCHED_AWAY_SOURCE, "").takeIf { it.isNotEmpty() }
        val switchedAwaySource = AudioSource.fromIdOrNull(switchedAwayId)
        val switchedAwayPkg = store.getString(KEY_SWITCHED_AWAY_PKG, "").takeIf { it.isNotEmpty() }
        val switchedAwayTime = store.getLong(KEY_SWITCHED_AWAY_TIME, 0L)
        val now = System.currentTimeMillis()
        val sinceSwitch = now - switchedAwayTime
        val matchesSwitchedAway = switchedAwaySource != null &&
            incomingSource == switchedAwaySource &&
            (switchedAwaySource != AudioSource.OTHER ||
                switchedAwayPkg == null ||
                switchedAwayPkg.equals(sourcePackageName, ignoreCase = true))
        if (matchesSwitchedAway && sinceSwitch < SOURCE_SWITCH_GRACE_PERIOD_MS) {
            return
        }

        val isDifferentSource = incomingSource != null && (
            incomingSource != current.activeSource ||
            (incomingSource == AudioSource.OTHER && !sourcePackageName.isNullOrBlank() &&
                !current.customPackageName.isNullOrBlank() &&
                !sourcePackageName.equals(current.customPackageName, ignoreCase = true))
        )

        // Ignore broadcasts from a different source unless it is actively playing
        if (isDifferentSource && isPlaying != true) {
            return
        }

        // If a different media source starts playing, pause the widget's current source and switch to the new source
        if (isDifferentSource && isPlaying == true) {
            if (current.isPlaying || bridge.isSourcePlaying(current.activeSource, current.customPackageName) == true) {
                bridge.dispatchPause(current.activeSource, current.customPackageName)
            }
            saveSourceState(current.activeSource, current)
        }

        val nextDuration = durationMs?.takeIf { it > 0L } ?: current.durationMs
        val rawPosition = positionMs?.takeIf { it >= 0L } ?: current.positionMs
        val nextPosition = if (nextDuration > 0L) rawPosition.coerceIn(0L, nextDuration) else rawPosition
        val nextCustomPkg = if (incomingSource == AudioSource.OTHER) {
            sourcePackageName ?: current.customPackageName
        } else null
        val nextCustomName = if (incomingSource == AudioSource.OTHER) {
            customDisplayName ?: current.customDisplayName
        } else null

        val sinceShuffleToggle = now - store.getLong(KEY_LAST_SHUFFLE_TOGGLE_MS, 0L)
        val sinceLikeToggle = now - store.getLong(KEY_LAST_LIKE_TOGGLE_MS, 0L)
        val effectiveShuffled = if (!isDifferentSource && sinceShuffleToggle in 0L until TOGGLE_SETTLE_MS) {
            current.isShuffled
        } else {
            isShuffled ?: (if (isDifferentSource) false else current.isShuffled)
        }
        val effectiveLiked = if (!isDifferentSource && sinceLikeToggle in 0L until TOGGLE_SETTLE_MS) {
            current.isLiked
        } else {
            isLiked ?: (if (isDifferentSource) false else current.isLiked)
        }

        val updated = current.copy(
            title = title?.takeIf { it.isNotBlank() } ?: current.title,
            artist = artist?.takeIf { it.isNotBlank() } ?: current.artist,
            album = album?.takeIf { it.isNotBlank() } ?: current.album,
            durationMs = nextDuration,
            positionMs = nextPosition,
            isPlaying = isPlaying ?: current.isPlaying,
            activeSource = incomingSource ?: current.activeSource,
            customPackageName = nextCustomPkg,
            customDisplayName = nextCustomName,
            isShuffled = effectiveShuffled,
            isLiked = effectiveLiked,
            canShuffle = canShuffle ?: (if (isDifferentSource) false else current.canShuffle),
            canLike = canLike ?: (if (isDifferentSource) false else current.canLike)
        ).withVolume(bridge.getCurrentMusicVolume(), bridge.getMaxMusicVolume().coerceAtLeast(1))

        if (incomingSource != null && updated.title != MediaTrackState.NO_TITLE) {
            saveSourceState(incomingSource, updated)
        }
        updateAndPersist(updated)
    }

    fun reloadFromStorage(): MediaTrackState {
        val loaded = loadOrInitState()
        _mediaState.value = loaded
        return loaded
    }

    private fun updateAndPersist(state: MediaTrackState) {
        _mediaState.value = state
        store.putString(KEY_TITLE, state.title)
        store.putString(KEY_ARTIST, state.artist)
        store.putString(KEY_ALBUM, state.album)
        store.putLong(KEY_DURATION_MS, state.durationMs)
        store.putLong(KEY_POSITION_MS, state.positionMs)
        store.putBoolean(KEY_IS_PLAYING, state.isPlaying)
        store.putBoolean(KEY_IS_MUTED, state.isMuted)
        store.putString(KEY_ACTIVE_SOURCE, state.activeSource.id)
        store.putString(KEY_CUSTOM_PKG, state.customPackageName ?: "")
        store.putString(KEY_CUSTOM_NAME, state.customDisplayName ?: "")
        store.putBoolean(KEY_IS_SHUFFLED, state.isShuffled)
        store.putBoolean(KEY_IS_LIKED, state.isLiked)
        store.putBoolean(KEY_CAN_SHUFFLE, state.canShuffle)
        store.putBoolean(KEY_CAN_LIKE, state.canLike)
    }

    companion object {
        const val SEEK_STEP_MS = 30_000L
        private const val TOGGLE_SETTLE_MS = 1_500L
        const val SOURCE_SWITCH_GRACE_PERIOD_MS = 15_000L

        const val KEY_SWITCHED_AWAY_SOURCE = "media_switched_away_source"
        const val KEY_SWITCHED_AWAY_PKG = "media_switched_away_pkg"
        const val KEY_SWITCHED_AWAY_TIME = "media_switched_away_time"
        const val KEY_LAST_SHUFFLE_TOGGLE_MS = "media2_last_shuffle_toggle_ms"
        const val KEY_LAST_LIKE_TOGGLE_MS = "media2_last_like_toggle_ms"

        private const val KEY_TITLE = "media2_title"
        private const val KEY_ARTIST = "media2_artist"
        private const val KEY_ALBUM = "media2_album"
        private const val KEY_DURATION_MS = "media2_duration_ms"
        private const val KEY_POSITION_MS = "media2_position_ms"
        private const val KEY_IS_PLAYING = "media2_is_playing"
        private const val KEY_IS_MUTED = "media2_is_muted"
        const val KEY_ACTIVE_SOURCE = "media2_active_source"
        const val KEY_CUSTOM_PKG = "media2_custom_pkg"
        const val KEY_CUSTOM_NAME = "media2_custom_name"
        private const val KEY_IS_SHUFFLED = "media2_is_shuffled"
        private const val KEY_IS_LIKED = "media2_is_liked"
        private const val KEY_CAN_SHUFFLE = "media2_can_shuffle"
        private const val KEY_CAN_LIKE = "media2_can_like"
        private const val KEY_PRE_MUTE_VOLUME = "media_pre_mute_volume"
        private const val KEY_LAST_TOGGLE_MS = "media2_last_toggle_ms"
    }
}
