package com.droid.mediawidget.domain.adapters

import android.media.session.PlaybackState
import android.os.Bundle
import com.droid.mediawidget.model.AudioSource
import java.util.Locale

/**
 * Isolated adapter for Spotify (`com.spotify.music`).
 * Handles Spotify's custom actions (`ADD_TO_COLLECTION` / `REMOVE_FROM_COLLECTION`,
 * `TURN_SHUFFLE_ON` / `TURN_SHUFFLE_OFF`, `TOGGLE_SHUFFLE`) as well as standard
 * `PlaybackState` / `MediaControllerCompat` shuffle mode.
 */
class SpotifyAdapter : GenericMediaSourceAdapter(
    source = AudioSource.SPOTIFY,
    supportsShuffleCapability = true,
    supportsLikeCapability = true,
    preferNativeSkipAction = false
) {
    override fun findShuffleCustomAction(state: PlaybackState?): PlaybackState.CustomAction? {
        val actions = state?.customActions ?: return null
        val exact = actions.firstOrNull { custom ->
            val id = custom.action.uppercase(Locale.ROOT)
            id.contains("TURN_SHUFFLE_ON") ||
                id.contains("TURN_SHUFFLE_OFF") ||
                id.contains("TOGGLE_SHUFFLE") ||
                id.contains("SMART_SHUFFLE")
        }
        return exact ?: super.findShuffleCustomAction(state)
    }

    override fun findLikeCustomAction(state: PlaybackState?): PlaybackState.CustomAction? {
        val actions = state?.customActions ?: return null
        val exact = actions.firstOrNull { custom ->
            val id = custom.action.uppercase(Locale.ROOT)
            id.contains("ADD_TO_COLLECTION") ||
                id.contains("REMOVE_FROM_COLLECTION") ||
                id.contains("ADD_TO_YOUR_LIBRARY") ||
                id.contains("REMOVE_FROM_YOUR_LIBRARY")
        }
        return exact ?: super.findLikeCustomAction(state)
    }

    override fun interpretShuffleText(combined: String, extras: Bundle?): Boolean? {
        val upper = combined.uppercase(Locale.ROOT)
        // Spotify exposes the action to perform next: TURN_SHUFFLE_OFF means shuffle is currently ON.
        if (upper.contains("TURN_SHUFFLE_OFF") || upper.contains("TURN_SMART_SHUFFLE_OFF")) {
            return true
        }
        if (upper.contains("TURN_SHUFFLE_ON") || upper.contains("TURN_SMART_SHUFFLE_ON")) {
            return false
        }
        return super.interpretShuffleText(combined, extras)
    }

    override fun interpretLikeText(combined: String, extras: Bundle?): Boolean? {
        val upper = combined.uppercase(Locale.ROOT)
        if (upper.contains("REMOVE_FROM_COLLECTION") || upper.contains("REMOVE_FROM_YOUR_LIBRARY")) {
            return true
        }
        if (upper.contains("ADD_TO_COLLECTION") || upper.contains("ADD_TO_YOUR_LIBRARY")) {
            return false
        }
        return super.interpretLikeText(combined, extras)
    }
}
