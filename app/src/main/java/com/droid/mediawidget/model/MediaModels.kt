package com.droid.mediawidget.model

import java.util.Locale

enum class WidgetTheme(
    val id: String,
    val title: String,
    val subtitle: String
) {
    SYSTEM_DEFAULT(
        id = "system_default",
        title = "System Default",
        subtitle = "Follows overall system light/dark appearance with adaptive tonal accents"
    ),
    DYNAMIC(
        id = "dynamic",
        title = "Dynamic",
        subtitle = "Adapts radiant backdrop, accents and glow directly to the active audio source brand palette"
    ),
    ALBUM_ART(
        id = "album_art",
        title = "Album Art",
        subtitle = "Extracts dominant and vibrant accents live from the currently playing cover art"
    ),
    GREYSCALE(
        id = "greyscale",
        title = "Monochrome Greyscale",
        subtitle = "Editorial obsidian & platinum palette with desaturated monochrome cover art"
    ),
    LIQUID_GLASS(
        id = "liquid_glass",
        title = "Frosted Glass",
        subtitle = "Translucent frosted glass with specular rim highlights & caustic glow"
    ),
    CUSTOM(
        id = "custom",
        title = "Custom Colors",
        subtitle = "Choose your own colors for background, accents, buttons, and text"
    );

    companion object {
        fun fromId(id: String?): WidgetTheme =
            entries.firstOrNull { it.id == id } ?: SYSTEM_DEFAULT
    }
}

enum class AudioSource(
    val id: String,
    val displayName: String,
    val packageName: String,
    val deepLinkUri: String,
    val webFallbackUrl: String,
    val accentColorArgb: Int,
    val secondaryColorArgb: Int,
    val shortLabel: String = displayName,
    val skipIntervalSeconds: Int = 30,
    val supportsShuffle: Boolean = false,
    val supportsLike: Boolean = false,
    val packageAliases: List<String> = listOfNotNull(packageName.takeIf { it.isNotBlank() }),
) {
    SPOTIFY(
        id = "spotify",
        displayName = "Spotify",
        packageName = "com.spotify.music",
        deepLinkUri = "spotify://",
        webFallbackUrl = "https://open.spotify.com",
        accentColorArgb = 0xFF1DB954.toInt(),
        secondaryColorArgb = 0xFF1ED760.toInt(),
        skipIntervalSeconds = 30,
        supportsShuffle = false,
        supportsLike = false,
    ),
    LIBBY(
        id = "libby",
        displayName = "Libby",
        packageName = "com.overdrive.mobile.android.libby",
        deepLinkUri = "libbyapp://",
        webFallbackUrl = "https://libbyapp.com",
        accentColorArgb = 0xFFC2185B.toInt(),
        secondaryColorArgb = 0xFFF06292.toInt(),
        skipIntervalSeconds = 15,
    ),
    AUDIBLE(
        id = "audible",
        displayName = "Audible",
        packageName = "com.audible.application",
        deepLinkUri = "audible://",
        webFallbackUrl = "https://www.audible.com",
        accentColorArgb = 0xFFFF9100.toInt(),
        secondaryColorArgb = 0xFFFFB74D.toInt(),
        skipIntervalSeconds = 30,
    ),
    TIDAL(
        id = "tidal",
        displayName = "Tidal",
        packageName = "com.aspiro.tidal",
        deepLinkUri = "tidal://",
        webFallbackUrl = "https://tidal.com",
        accentColorArgb = 0xFF00D8E8.toInt(),
        secondaryColorArgb = 0xFF67E8F9.toInt(),
        skipIntervalSeconds = 15,
        supportsShuffle = false,
        supportsLike = false,
    ),
    QOBUZ(
        id = "qobuz",
        displayName = "Qobuz",
        packageName = "com.qobuz.music",
        deepLinkUri = "qobuzapp://",
        webFallbackUrl = "https://www.qobuz.com",
        accentColorArgb = 0xFF1D6CE0.toInt(),
        secondaryColorArgb = 0xFF60A5FA.toInt(),
        skipIntervalSeconds = 15,
        supportsShuffle = false,
        supportsLike = false,
    ),
    YOUTUBE(
        id = "youtube",
        displayName = "YouTube",
        packageName = "com.google.android.youtube",
        deepLinkUri = "vnd.youtube://",
        webFallbackUrl = "https://www.youtube.com",
        accentColorArgb = 0xFFFF0000.toInt(),
        secondaryColorArgb = 0xFFFF5252.toInt(),
        skipIntervalSeconds = 10,
        supportsShuffle = false,
        supportsLike = false,
    ),
    YOUTUBE_MUSIC(
        id = "youtube_music",
        displayName = "YouTube Music",
        packageName = "com.google.android.apps.youtube.music",
        deepLinkUri = "youtubemusic://",
        webFallbackUrl = "https://music.youtube.com",
        accentColorArgb = 0xFFFF0033.toInt(),
        secondaryColorArgb = 0xFFFF4D6D.toInt(),
        shortLabel = "YT Music",
        skipIntervalSeconds = 10,
        supportsShuffle = false,
        supportsLike = false,
    ),
    APPLE_MUSIC(
        id = "apple_music",
        displayName = "Apple Music",
        packageName = "com.apple.android.music",
        deepLinkUri = "music://",
        webFallbackUrl = "https://music.apple.com",
        accentColorArgb = 0xFFFA243C.toInt(),
        secondaryColorArgb = 0xFFFF647F.toInt(),
        skipIntervalSeconds = 15,
        supportsShuffle = false,
        supportsLike = false,
    ),
    AMAZON_MUSIC(
        id = "amazon_music",
        displayName = "Amazon Music",
        packageName = "com.amazon.mp3",
        deepLinkUri = "amzn://music",
        webFallbackUrl = "https://music.amazon.com",
        accentColorArgb = 0xFF00A8E1.toInt(),
        secondaryColorArgb = 0xFF25D1DA.toInt(),
        shortLabel = "Amazon",
        skipIntervalSeconds = 15,
        supportsShuffle = false,
        supportsLike = false,
        packageAliases = listOf("com.amazon.mp3", "com.amazon.music"),
    ),
    MUSICOLET(
        id = "musicolet",
        displayName = "Musicolet",
        packageName = "in.krosbits.musicolet",
        deepLinkUri = "musicolet://",
        webFallbackUrl = "https://krosbits.in/musicolet",
        accentColorArgb = 0xFF00BFA5.toInt(),
        secondaryColorArgb = 0xFF64FFDA.toInt(),
        skipIntervalSeconds = 10,
        supportsShuffle = false,
        supportsLike = false,
    ),
    OTHER(
        id = "other",
        displayName = "Media Player",
        packageName = "",
        deepLinkUri = "",
        webFallbackUrl = "",
        accentColorArgb = 0xFF3B82F6.toInt(),
        secondaryColorArgb = 0xFF60A5FA.toInt(),
    );

    val skipIntervalMs: Long
        get() = skipIntervalSeconds * 1000L

    fun matchesPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        if (this == OTHER) return fromPackageName(pkg) == OTHER
        return packageAliases.any { it.equals(pkg, ignoreCase = true) } || fromPackageName(pkg) == this
    }

    companion object {
        val DEFAULT_ORDER: List<AudioSource> = entries.filter { it != OTHER }

        fun fromIdOrNull(id: String?): AudioSource? {
            if (id.isNullOrBlank()) return null
            return entries.firstOrNull { it.id == id }
        }

        fun fromId(id: String?): AudioSource =
            fromIdOrNull(id) ?: SPOTIFY

        fun normalizeOrder(order: List<AudioSource>): List<AudioSource> {
            val seen = LinkedHashSet<AudioSource>(DEFAULT_ORDER.size)
            order.forEach { if (it != OTHER) seen.add(it) }
            DEFAULT_ORDER.forEach { seen.add(it) }
            return seen.toList()
        }

        fun fromPackageName(pkg: String?): AudioSource? {
            if (pkg.isNullOrBlank()) return null
            val lower = pkg.lowercase(Locale.ROOT)
            if (lower.contains("com.droid.mediawidget")) return null
            return when {
                lower.contains("spotify") -> SPOTIFY
                lower.contains("libby") || lower.contains("overdrive") -> LIBBY
                lower.contains("audible") -> AUDIBLE
                lower.contains("tidal") -> TIDAL
                lower.contains("qobuz") -> QOBUZ
                lower.contains("youtube.music") -> YOUTUBE_MUSIC
                lower.contains("youtube") -> YOUTUBE
                lower.contains("apple.android.music") -> APPLE_MUSIC
                lower.contains("amazon.mp3") || lower.contains("amazon.music") -> AMAZON_MUSIC
                lower.contains("musicolet") -> MUSICOLET
                else -> OTHER
            }
        }
    }
}

enum class DeviceFormFactorProfile(
    val label: String,
    val description: String,
    val previewWidthDp: Int,
    val previewHeightDp: Int
) {
    UNIVERSAL(
        label = "Universal",
        description = "Universal media widget for all devices",
        previewWidthDp = 360,
        previewHeightDp = 200
    );

    companion object {
        val PHONE_STANDARD get() = UNIVERSAL
        val PHONE_COMPACT get() = UNIVERSAL
        val FOLDABLE_UNFOLDED get() = UNIVERSAL
        val GOOGLEBOOK_DESKTOP get() = UNIVERSAL
    }
}

enum class WidgetElement(
    val id: String,
    val label: String
) {
    TRACK_INFO("track_info", "Track Info & Cover Art"),
    PROGRESS_BAR("progress_bar", "Progress Bar"),
    TRANSPORT_CONTROLS("transport_controls", "Playback Controls"),
    VOLUME_SLIDER("volume_slider", "Volume Slider"),
    SOURCE_LAUNCHERS("source_launchers", "Audio Source Launchers");

    companion object {
        val DEFAULT_ORDER: List<WidgetElement> = entries.toList()

        fun fromId(id: String?): WidgetElement? =
            entries.firstOrNull { it.id == id }

        fun normalizeOrder(order: List<WidgetElement>): List<WidgetElement> {
            val seen = LinkedHashSet<WidgetElement>(entries.size)
            order.forEach { seen.add(it) }
            entries.forEach { seen.add(it) }
            return seen.toList()
        }
    }
}

enum class WidgetSizeTier {
    COMPACT_BAR,
    STANDARD,
    EXPANDED
}

enum class CustomThemePreset(
    val id: String,
    val label: String,
    val colors: CustomThemeColors
) {
    DEFAULT(
        id = "default",
        label = "Default",
        colors = CustomThemeColors()
    ),
    NORD(
        id = "nord",
        label = "Nord",
        colors = CustomThemeColors(
            backgroundArgb = 0xE62E3440.toInt(),
            accentArgb = 0xFF88C0D0.toInt(),
            buttonArgb = 0xCC3B4252.toInt(),
            textArgb = 0xFFECEFF4.toInt()
        )
    ),
    DRACULA(
        id = "dracula",
        label = "Dracula",
        colors = CustomThemeColors(
            backgroundArgb = 0xE6282A36.toInt(),
            accentArgb = 0xFFBD93F9.toInt(),
            buttonArgb = 0xCC44475A.toInt(),
            textArgb = 0xFFF8F8F2.toInt()
        )
    ),
    SUNSET(
        id = "sunset",
        label = "Sunset",
        colors = CustomThemeColors(
            backgroundArgb = 0xE62B132C.toInt(),
            accentArgb = 0xFFFF7E5F.toInt(),
            buttonArgb = 0xCC4A1E3D.toInt(),
            textArgb = 0xFFFFF5EB.toInt()
        )
    ),
    FOREST(
        id = "forest",
        label = "Forest",
        colors = CustomThemeColors(
            backgroundArgb = 0xE60D231A.toInt(),
            accentArgb = 0xFF34D399.toInt(),
            buttonArgb = 0xCC16382A.toInt(),
            textArgb = 0xFFECFDF5.toInt()
        )
    ),
    OLED_BLACK(
        id = "oled_black",
        label = "OLED Black",
        colors = CustomThemeColors(
            backgroundArgb = 0xFF000000.toInt(),
            accentArgb = 0xFF38BDF8.toInt(),
            buttonArgb = 0xFF141418.toInt(),
            textArgb = 0xFFFFFFFF.toInt()
        )
    )
}

data class CustomThemeColors(
    val backgroundArgb: Int = 0xFF131C31.toInt(),
    val accentArgb: Int = 0xFF38BDF8.toInt(),
    val buttonArgb: Int = 0xFF1E293B.toInt(),
    val textArgb: Int = 0xFFFFFFFF.toInt()
)

data class DiscoveredMediaApp(
    val packageName: String,
    val displayName: String
)

data class SourceLauncherItem(
    val id: String,
    val builtIn: AudioSource? = null,
    val customPackageName: String? = null,
    val displayName: String,
    val shortLabel: String = displayName,
    val accentColorArgb: Int = AudioSource.OTHER.accentColorArgb
) {
    companion object {
        fun fromBuiltIn(source: AudioSource): SourceLauncherItem = SourceLauncherItem(
            id = source.id,
            builtIn = source,
            customPackageName = null,
            displayName = source.displayName,
            shortLabel = source.shortLabel,
            accentColorArgb = source.accentColorArgb
        )

        fun fromCustomApp(packageName: String, displayName: String): SourceLauncherItem = SourceLauncherItem(
            id = "pkg:$packageName",
            builtIn = null,
            customPackageName = packageName,
            displayName = displayName,
            shortLabel = displayName.take(12),
            accentColorArgb = AudioSource.OTHER.accentColorArgb
        )
    }
}

data class WidgetSettings(
    val theme: WidgetTheme = WidgetTheme.SYSTEM_DEFAULT,
    val enabledSources: Map<AudioSource, Boolean> = AudioSource.entries.associateWith { true },
    val elementOrder: List<WidgetElement> = WidgetElement.DEFAULT_ORDER,
    val sourceOrder: List<AudioSource> = AudioSource.DEFAULT_ORDER,
    val customColors: CustomThemeColors = CustomThemeColors(),
    val isVolumeSliderExpanded: Boolean = false,
    val sourceRowPage: Int = 0,
    val hiddenElements: Set<WidgetElement> = emptySet(),
    val showSettingsButton: Boolean = true,
    val cornerRadiusDp: Int = DEFAULT_CORNER_RADIUS_DP,
    val backdropOpacityPercent: Int = DEFAULT_BACKDROP_OPACITY_PERCENT,
    val useBlurredArtworkBackdrop: Boolean = false,
    val customAppPackages: List<String> = emptyList(),
    val showInstalledSourcesOnly: Boolean = false,
    val enableShuffleButton: Boolean = false,
    val enableLikeButton: Boolean = false,
    val skipIntervalOverrideSeconds: Int? = null
) {
    fun isSourceEnabled(source: AudioSource): Boolean = enabledSources[source] ?: true

    /** Skip interval actually used for [source]: the user's override, or the source's default. */
    fun effectiveSkipSeconds(source: AudioSource): Int =
        skipIntervalOverrideSeconds?.takeIf { it in SKIP_INTERVAL_OPTIONS } ?: source.skipIntervalSeconds

    fun isCustomAppEnabled(packageName: String): Boolean =
        customAppPackages.any { it.equals(packageName, ignoreCase = true) }

    fun isElementVisible(element: WidgetElement): Boolean = element !in hiddenElements

    val normalizedSourceOrder: List<AudioSource>
        get() = AudioSource.normalizeOrder(sourceOrder)

    val visibleSourcesOrder: List<AudioSource>
        get() = normalizedSourceOrder.filter { isSourceEnabled(it) }

    val normalizedElementOrder: List<WidgetElement>
        get() = WidgetElement.normalizeOrder(elementOrder)

    val visibleElementOrder: List<WidgetElement>
        get() = normalizedElementOrder.filter { it !in hiddenElements }

    companion object {
        const val DEFAULT_CORNER_RADIUS_DP = 22
        const val MIN_CORNER_RADIUS_DP = 0
        const val MAX_CORNER_RADIUS_DP = 32
        const val DEFAULT_BACKDROP_OPACITY_PERCENT = 85
        val SKIP_INTERVAL_OPTIONS: List<Int> = listOf(10, 15, 30, 60)
    }
}

data class MediaTrackState(
    val title: String = NO_TITLE,
    val artist: String = NO_ARTIST,
    val album: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volumeLevel: Int = 10,
    val maxVolumeLevel: Int = 15,
    val isMuted: Boolean = false,
    val activeSource: AudioSource = AudioSource.SPOTIFY,
    val albumArtId: Long? = null,
    val customPackageName: String? = null,
    val customDisplayName: String? = null,
    val isShuffled: Boolean = false,
    val isLiked: Boolean = false,
    /** True when the active MediaSession actually exposes a shuffle action. */
    val canShuffle: Boolean = false,
    /** True when the active MediaSession actually exposes a like / rating action. */
    val canLike: Boolean = false
) {
    val progressPercent: Int
        get() {
            if (durationMs <= 0L) return 0
            val clamped = positionMs.coerceIn(0L, durationMs)
            return ((clamped * 100L) / durationMs).toInt().coerceIn(0, 100)
        }

    val volumePercent: Int
        get() {
            if (isMuted || maxVolumeLevel <= 0) return 0
            val clamped = volumeLevel.coerceIn(0, maxVolumeLevel)
            return Math.round(clamped * 100f / maxVolumeLevel).coerceIn(0, 100)
        }

    val formattedPosition: String
        get() = formatMillis(positionMs)

    val formattedDuration: String
        get() = if (durationMs > 0L) formatMillis(durationMs) else "--:--"

    fun displayTitle(isSourceInstalled: Boolean): String =
        if (!isSourceInstalled && title == NO_TITLE) NOT_INSTALLED_TITLE else title

    companion object {
        const val NO_TITLE = "No Media Playing"
        const val NOT_INSTALLED_TITLE = "Tap Cover Art to Install"
        const val NO_ARTIST = ""

        fun formatMillis(ms: Long): String {
            val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }
}
