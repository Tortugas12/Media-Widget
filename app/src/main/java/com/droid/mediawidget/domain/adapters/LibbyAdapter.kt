package com.droid.mediawidget.domain.adapters

import com.droid.mediawidget.model.AudioSource

/**
 * Isolated adapter for Libby (`com.overdrive.mobile.android.libby`).
 * Audiobooks do not support shuffle or like controls, and Libby prefers native 15s skip/custom
 * actions before falling back to `seekTo`.
 */
class LibbyAdapter : GenericMediaSourceAdapter(
    source = AudioSource.LIBBY,
    supportsShuffleCapability = false,
    supportsLikeCapability = false,
    preferNativeSkipAction = true
)
