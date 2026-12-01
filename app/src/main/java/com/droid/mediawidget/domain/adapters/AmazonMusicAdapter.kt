package com.droid.mediawidget.domain.adapters

import android.os.Bundle
import com.droid.mediawidget.model.AudioSource
import java.util.Locale

/**
 * Isolated adapter for Amazon Music (`com.amazon.mp3` and `com.amazon.music`).
 * Encapsulates Amazon Music's state-labeled shuffle action semantics strictly inside this adapter:
 * Amazon Music labels its shuffle custom/notification action with the *current* state
 * (e.g. "Shuffle On" means shuffle is currently ON; "Shuffle Off" means shuffle is currently OFF),
 * unlike action-labeled players such as Spotify.
 */
class AmazonMusicAdapter : GenericMediaSourceAdapter(
    source = AudioSource.AMAZON_MUSIC,
    supportsShuffleCapability = true,
    supportsLikeCapability = true,
    preferNativeSkipAction = false
) {
    override fun interpretShuffleText(combined: String, extras: Bundle?): Boolean? {
        if (extras != null) {
            for (key in listOf("is_shuffled", "shuffled", "shuffle", "selected", "checked", "enabled")) {
                if (extras.containsKey(key)) return extras.getBoolean(key)
            }
            for (key in listOf("shuffle_mode", "shuffleMode", "android.support.v4.media.session.SHUFFLE_MODE")) {
                if (extras.containsKey(key)) return extras.getInt(key, 0) != 0
            }
        }
        val lower = combined.lowercase(Locale.ROOT)
        // Amazon Music uses state-labeled shuffle text ("Shuffle On" = currently ON, "Shuffle Off" = currently OFF)
        if (lower.contains("shuffle is on") ||
            lower.contains("shuffle_enabled") ||
            lower.contains("shuffle enabled") ||
            lower.contains("shuffle_on") ||
            lower.contains("shuffle on") ||
            lower.contains("shuffle_mode_on") ||
            lower.contains("shuffle mode on") ||
            lower.contains("shuffle_all") ||
            lower.contains("shuffle all")
        ) {
            return true
        }
        if (lower.contains("shuffle is off") ||
            lower.contains("shuffle_disabled") ||
            lower.contains("shuffle disabled") ||
            lower.contains("shuffle_off") ||
            lower.contains("shuffle off") ||
            lower.contains("shuffle_mode_off") ||
            lower.contains("shuffle mode off") ||
            lower.contains("shuffle_none") ||
            lower.contains("shuffle none")
        ) {
            return false
        }
        return null
    }
}
