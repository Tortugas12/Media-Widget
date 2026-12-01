package com.droid.mediawidget.domain.adapters

import com.droid.mediawidget.model.AudioSource
import java.util.concurrent.ConcurrentHashMap

/**
 * Central registry resolving the isolated [MediaSourceAdapter] for any [AudioSource] or package.
 * Priority apps (Spotify, Libby, Audible, YouTube, Apple Music, Amazon Music) receive dedicated
 * adapters; all other built-in and custom apps receive [GenericMediaSourceAdapter].
 */
object MediaSourceAdapterRegistry {

    private val dedicatedAdapters: Map<AudioSource, MediaSourceAdapter> = mapOf(
        AudioSource.SPOTIFY to SpotifyAdapter(),
        AudioSource.LIBBY to LibbyAdapter(),
        AudioSource.AUDIBLE to AudibleAdapter(),
        AudioSource.YOUTUBE to YouTubeAdapter(),
        AudioSource.APPLE_MUSIC to AppleMusicAdapter(),
        AudioSource.AMAZON_MUSIC to AmazonMusicAdapter()
    )

    private val genericAdapters = ConcurrentHashMap<AudioSource, GenericMediaSourceAdapter>()

    fun resolve(source: AudioSource? = null, packageName: String? = null): MediaSourceAdapter {
        val effectiveSource = when {
            source != null && source != AudioSource.OTHER -> source
            !packageName.isNullOrBlank() -> AudioSource.fromPackageName(packageName) ?: (source ?: AudioSource.OTHER)
            else -> source ?: AudioSource.OTHER
        }
        return dedicatedAdapters[effectiveSource]
            ?: genericAdapters.computeIfAbsent(effectiveSource) { GenericMediaSourceAdapter(it) }
    }
}
