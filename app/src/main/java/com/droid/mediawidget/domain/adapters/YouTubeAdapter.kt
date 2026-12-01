package com.droid.mediawidget.domain.adapters

import android.media.Rating
import android.media.session.MediaController
import com.droid.mediawidget.model.AudioSource
import java.util.Locale

/**
 * Isolated adapter for YouTube (`com.google.android.youtube`).
 * Shuffle is unsupported and always hidden. Like uses thumb-up rating (`RATING_THUMB_UP_DOWN`)
 * and is shown only when the active session or notification exposes a like / thumb-up action or rating.
 */
class YouTubeAdapter : GenericMediaSourceAdapter(
    source = AudioSource.YOUTUBE,
    supportsShuffleCapability = false,
    supportsLikeCapability = true,
    preferNativeSkipAction = false
) {
    override fun preferredRatingType(controller: MediaController): Int {
        val advertised = controller.ratingType
        return if (advertised != Rating.RATING_NONE) advertised else Rating.RATING_THUMB_UP_DOWN
    }

    override fun isLikeLabel(raw: String): Boolean {
        val combined = raw.lowercase(Locale.ROOT)
        if (combined.contains("dislike") ||
            combined.contains("thumb_down") ||
            combined.contains("thumbs_down") ||
            combined.contains("thumb down") ||
            combined.contains("thumbs down") ||
            combined.contains("playlist") ||
            combined.contains("queue") ||
            combined.contains("bookmark")
        ) {
            return false
        }
        return combined.contains("like") ||
            combined.contains("unlike") ||
            combined.contains("thumb_up") ||
            combined.contains("thumbs_up") ||
            combined.contains("thumb up") ||
            combined.contains("thumbs up") ||
            combined.contains("thumbup") ||
            combined.contains("thumbsup")
    }
}
