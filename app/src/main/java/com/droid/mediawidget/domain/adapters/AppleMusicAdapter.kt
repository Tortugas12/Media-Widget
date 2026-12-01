package com.droid.mediawidget.domain.adapters

import android.media.Rating
import android.media.session.MediaController
import com.droid.mediawidget.model.AudioSource

/**
 * Isolated adapter for Apple Music (`com.apple.android.music`).
 * Supports `MediaControllerCompat.shuffleMode` as well as `RATING_HEART` and
 * favorite/love custom or notification actions.
 */
class AppleMusicAdapter : GenericMediaSourceAdapter(
    source = AudioSource.APPLE_MUSIC,
    supportsShuffleCapability = true,
    supportsLikeCapability = true,
    preferNativeSkipAction = false
) {
    override fun preferredRatingType(controller: MediaController): Int {
        val advertised = controller.ratingType
        return if (advertised != Rating.RATING_NONE) advertised else Rating.RATING_HEART
    }
}
