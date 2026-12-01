package com.droid.mediawidget.domain.adapters

import com.droid.mediawidget.model.AudioSource

/**
 * Isolated adapter for Audible (`com.audible.application`).
 * Audiobooks do not support shuffle or like controls (preventing "Save bookmark" from ever
 * appearing as a Like button) and use standard 30s `seekTo` / skip behavior.
 */
class AudibleAdapter : GenericMediaSourceAdapter(
    source = AudioSource.AUDIBLE,
    supportsShuffleCapability = false,
    supportsLikeCapability = false,
    preferNativeSkipAction = false
)
