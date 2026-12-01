package com.droid.mediawidget.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withClip
import com.droid.mediawidget.R
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.CustomThemeColors
import com.droid.mediawidget.model.MediaTrackState
import com.droid.mediawidget.model.WidgetTheme
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * High-craft Bitmap & Canvas renderer for both the AppWidget (`RemoteViews`) and Compose preview.
 * Renders:
 * 1. Bespoke theme backdrops:
 *    - `SYSTEM_DEFAULT`: Adapts directly to the device's Android 12+ Material You system color
 *      scheme (`android.R.color.system_accent1_*`, `system_accent2_*`, `system_neutral1_*`,
 *      `system_neutral2_*`) and light/dark mode.
 *    - `GREYSCALE`: Monochrome obsidian, graphite & platinum palette + desaturated cover art.
 *    - `LIQUID_GLASS`: Translucent frosted glass with specular rim catchlight & caustic glow.
 * 2. Real cover art from active `MediaSession` (or custom vinyl fallback), with automatic greyscale
 *    desaturation when `GREYSCALE` theme is active.
 * 3. Interactive Volume Slider track & circular thumb knob (`renderVolumeSlider`) synced with
 *    the device's real `STREAM_MUSIC` volume.
 */
object WidgetVisualRenderer {

    data class SystemColorTokens(
        val surfaceStart: Int,
        val surfaceMid: Int,
        val surfaceEnd: Int,
        val primaryAccent: Int,
        val secondaryAccent: Int,
        val primaryText: Int,
        val secondaryText: Int,
        val tertiaryText: Int,
        val borderStart: Int,
        val borderEnd: Int
    )

    data class ThemeTextColors(
        val badgeColor: Int,
        val primaryTextColor: Int,
        val secondaryTextColor: Int,
        val tertiaryTextColor: Int,
        val accentColor: Int
    )

    data class ArtworkPalette(
        val surfaceStart: Int,
        val surfaceEnd: Int,
        val primaryAccent: Int,
        val secondaryAccent: Int
    )

    /**
     * Extracts a rich dark-compatible palette (dominant background & vibrant accent) from [bitmap]
     * using lightweight pixel downsampling so it works deterministically across API 26–36 and JVM tests.
     */
    fun extractArtworkPalette(bitmap: Bitmap?, fallbackSource: AudioSource): ArtworkPalette {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return ArtworkPalette(
                surfaceStart = darkenColor(fallbackSource.accentColorArgb, 0.25f),
                surfaceEnd = darkenColor(fallbackSource.secondaryColorArgb, 0.18f),
                primaryAccent = fallbackSource.accentColorArgb,
                secondaryAccent = fallbackSource.secondaryColorArgb
            )
        }
        val sampleSize = 24
        val pixels = try {
            sampleDownPixels(bitmap, sampleSize, sampleSize)
        } catch (_: Exception) {
            return ArtworkPalette(
                surfaceStart = darkenColor(fallbackSource.accentColorArgb, 0.25f),
                surfaceEnd = darkenColor(fallbackSource.secondaryColorArgb, 0.18f),
                primaryAccent = fallbackSource.accentColorArgb,
                secondaryAccent = fallbackSource.secondaryColorArgb
            )
        }

        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0L
        var bestAccent = fallbackSource.accentColorArgb
        var bestScore = -1f
        var secondAccent = fallbackSource.secondaryColorArgb
        var secondScore = -1f
        val hsv = FloatArray(3)

        for (px in pixels) {
            val a = Color.alpha(px)
            if (a < 128) continue
            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)
            sumR += r
            sumG += g
            sumB += b
            count++

            Color.RGBToHSV(r, g, b, hsv)
            val sat = hsv[1]
            val value = hsv[2]
            // Prefer vivid, mid-bright colors for readable accents
            val brightnessWeight = 1f - abs(value - 0.72f)
            val score = sat * 1.4f + brightnessWeight * 0.6f
            if (score > bestScore && value > 0.22f) {
                secondScore = bestScore
                secondAccent = bestAccent
                bestScore = score
                bestAccent = Color.rgb(r, g, b)
            } else if (score > secondScore && value > 0.22f && abs(hsv[0] - hueOf(bestAccent)) > 25f) {
                secondScore = score
                secondAccent = Color.rgb(r, g, b)
            }
        }

        val avgColor = if (count > 0L) {
            Color.rgb((sumR / count).toInt(), (sumG / count).toInt(), (sumB / count).toInt())
        } else {
            fallbackSource.accentColorArgb
        }
        val boostedAccent = ensureMinimumBrightness(bestAccent, 0.62f)
        val boostedSecondary = ensureMinimumBrightness(
            if (secondScore > 0f) secondAccent else brightenColor(boostedAccent, 1.25f),
            0.72f
        )
        return ArtworkPalette(
            surfaceStart = darkenColor(avgColor, 0.30f),
            surfaceEnd = darkenColor(boostedAccent, 0.20f),
            primaryAccent = boostedAccent,
            secondaryAccent = boostedSecondary
        )
    }

    /**
     * Fast, pure-Kotlin 2-pass separable box blur on a small downscaled copy of [source]
     * for crisp frosted album-art backdrops across all API levels (26–36) without RenderScript.
     */
    fun blurBitmap(source: Bitmap, radius: Int = 5): Bitmap {
        val safeRadius = radius.coerceIn(1, 12)
        val w = 64
        val h = 64
        var current = sampleDownPixels(source, w, h)
        val temp = IntArray(w * h)

        repeat(2) {
            // Horizontal pass
            for (y in 0 until h) {
                val rowOffset = y * w
                for (x in 0 until w) {
                    var r = 0; var g = 0; var b = 0; var cnt = 0
                    val xStart = (x - safeRadius).coerceAtLeast(0)
                    val xEnd = (x + safeRadius).coerceAtMost(w - 1)
                    for (ix in xStart..xEnd) {
                        val c = current[rowOffset + ix]
                        r += Color.red(c)
                        g += Color.green(c)
                        b += Color.blue(c)
                        cnt++
                    }
                    temp[rowOffset + x] = Color.rgb(r / cnt, g / cnt, b / cnt)
                }
            }
            // Vertical pass
            val out = IntArray(w * h)
            for (x in 0 until w) {
                for (y in 0 until h) {
                    var r = 0; var g = 0; var b = 0; var cnt = 0
                    val yStart = (y - safeRadius).coerceAtLeast(0)
                    val yEnd = (y + safeRadius).coerceAtMost(h - 1)
                    for (iy in yStart..yEnd) {
                        val c = temp[iy * w + x]
                        r += Color.red(c)
                        g += Color.green(c)
                        b += Color.blue(c)
                        cnt++
                    }
                    out[y * w + x] = Color.rgb(r / cnt, g / cnt, b / cnt)
                }
            }
            current = out
        }

        val blurred = createBitmap(w, h)
        blurred.setPixels(current, 0, w, 0, 0, w, h)
        return blurred
    }

    private fun sampleDownPixels(source: Bitmap, targetW: Int, targetH: Int): IntArray {
        val srcW = source.width.coerceAtLeast(1)
        val srcH = source.height.coerceAtLeast(1)
        val srcPixels = IntArray(srcW * srcH)
        source.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
        if (srcW == targetW && srcH == targetH) return srcPixels
        val out = IntArray(targetW * targetH)
        for (y in 0 until targetH) {
            val srcY = ((y.toLong() * srcH) / targetH).toInt().coerceIn(0, srcH - 1)
            val srcRow = srcY * srcW
            val outRow = y * targetW
            for (x in 0 until targetW) {
                val srcX = ((x.toLong() * srcW) / targetW).toInt().coerceIn(0, srcW - 1)
                out[outRow + x] = srcPixels[srcRow + srcX]
            }
        }
        return out
    }

    private fun hueOf(color: Int): Float {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        return hsv[0]
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun brightenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun ensureMinimumBrightness(color: Int, minVal: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        if (hsv[2] < minVal) hsv[2] = minVal
        return Color.HSVToColor(255, hsv)
    }

    private fun scaleAlpha(argb: Int, opacityFraction: Float): Int {
        val baseAlpha = Color.alpha(argb)
        val scaled = (baseAlpha * opacityFraction.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return (argb and 0x00FFFFFF) or (scaled shl 24)
    }

    private fun artworkFingerprint(bitmap: Bitmap?): Int {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return 0
        val w = bitmap.width
        val h = bitmap.height
        return (w * 31 + h) xor
            bitmap.getPixel(w / 2, h / 2) xor
            bitmap.getPixel(w / 4, h / 4) xor
            bitmap.getPixel((w * 3) / 4, (h * 3) / 4)
    }

    fun iconResForSource(source: AudioSource): Int? = when (source) {
        AudioSource.SPOTIFY -> R.drawable.ic_source_spotify
        AudioSource.LIBBY -> R.drawable.ic_source_libby
        AudioSource.AUDIBLE -> R.drawable.ic_source_audible
        AudioSource.TIDAL -> R.drawable.ic_source_tidal
        AudioSource.QOBUZ -> R.drawable.ic_source_qobuz
        AudioSource.YOUTUBE -> R.drawable.ic_source_youtube
        AudioSource.YOUTUBE_MUSIC -> R.drawable.ic_source_youtube_music
        AudioSource.APPLE_MUSIC -> R.drawable.ic_source_apple_music
        AudioSource.AMAZON_MUSIC -> R.drawable.ic_source_amazon_music
        AudioSource.MUSICOLET -> R.drawable.ic_source_musicolet
        AudioSource.OTHER -> null
    }

    fun resolveSystemColorTokens(context: Context?, isSystemDark: Boolean): SystemColorTokens {
        if (context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                return if (isSystemDark) {
                    SystemColorTokens(
                        surfaceStart = context.getColor(android.R.color.system_neutral1_900),
                        surfaceMid = context.getColor(android.R.color.system_neutral2_800),
                        surfaceEnd = context.getColor(android.R.color.system_neutral1_800),
                        primaryAccent = context.getColor(android.R.color.system_accent1_200),
                        secondaryAccent = context.getColor(android.R.color.system_accent2_300),
                        primaryText = context.getColor(android.R.color.system_neutral1_50),
                        secondaryText = context.getColor(android.R.color.system_neutral2_200),
                        tertiaryText = context.getColor(android.R.color.system_neutral2_400),
                        borderStart = context.getColor(android.R.color.system_accent1_300),
                        borderEnd = context.getColor(android.R.color.system_neutral2_600)
                    )
                } else {
                    SystemColorTokens(
                        surfaceStart = context.getColor(android.R.color.system_neutral1_50),
                        surfaceMid = context.getColor(android.R.color.system_accent2_50),
                        surfaceEnd = context.getColor(android.R.color.system_neutral2_100),
                        primaryAccent = context.getColor(android.R.color.system_accent1_600),
                        secondaryAccent = context.getColor(android.R.color.system_accent2_500),
                        primaryText = context.getColor(android.R.color.system_neutral1_900),
                        secondaryText = context.getColor(android.R.color.system_neutral2_700),
                        tertiaryText = context.getColor(android.R.color.system_neutral2_500),
                        borderStart = context.getColor(android.R.color.system_accent1_400),
                        borderEnd = context.getColor(android.R.color.system_neutral2_300)
                    )
                }
            } catch (_: Exception) {
                // Fallback below if system_accent resources unavailable in test environment
            }
        }

        return if (isSystemDark) {
            SystemColorTokens(
                surfaceStart = 0xFF111827.toInt(),
                surfaceMid = 0xFF1E293B.toInt(),
                surfaceEnd = 0xFF0F172A.toInt(),
                primaryAccent = 0xFF93C5FD.toInt(),
                secondaryAccent = 0xFFC4B5FD.toInt(),
                primaryText = 0xFFF8FAFC.toInt(),
                secondaryText = 0xFFE2E8F0.toInt(),
                tertiaryText = 0xFF94A3B8.toInt(),
                borderStart = 0x8893C5FD.toInt(),
                borderEnd = 0x44475569
            )
        } else {
            SystemColorTokens(
                surfaceStart = 0xFFF8FAFC.toInt(),
                surfaceMid = 0xFFEEF2FF.toInt(),
                surfaceEnd = 0xFFE2E8F0.toInt(),
                primaryAccent = 0xFF2563EB.toInt(),
                secondaryAccent = 0xFF4F46E5.toInt(),
                primaryText = 0xFF0F172A.toInt(),
                secondaryText = 0xFF334155.toInt(),
                tertiaryText = 0xFF64748B.toInt(),
                borderStart = 0x8860A5FA.toInt(),
                borderEnd = 0xFFCBD5E1.toInt()
            )
        }
    }

    fun resolveTextColors(
        theme: WidgetTheme,
        activeSource: AudioSource,
        isSystemDark: Boolean,
        context: Context? = null,
        customColors: CustomThemeColors = CustomThemeColors(),
        liveArtwork: Bitmap? = null,
        useBlurredArtworkBackdrop: Boolean = false
    ): ThemeTextColors {
        if (useBlurredArtworkBackdrop && liveArtwork != null && !liveArtwork.isRecycled && theme != WidgetTheme.CUSTOM) {
            val art = extractArtworkPalette(liveArtwork, activeSource)
            return ThemeTextColors(
                badgeColor = art.secondaryAccent,
                primaryTextColor = 0xFFFFFFFF.toInt(),
                secondaryTextColor = 0xEBFFFFFF.toInt(),
                tertiaryTextColor = 0xCCF1F5F9.toInt(),
                accentColor = art.primaryAccent
            )
        }
        return when (theme) {
            WidgetTheme.SYSTEM_DEFAULT -> {
                val sys = resolveSystemColorTokens(context, isSystemDark)
                ThemeTextColors(
                    badgeColor = sys.primaryAccent,
                    primaryTextColor = sys.primaryText,
                    secondaryTextColor = sys.secondaryText,
                    tertiaryTextColor = sys.tertiaryText,
                    accentColor = sys.primaryAccent
                )
            }
            WidgetTheme.DYNAMIC -> ThemeTextColors(
                badgeColor = activeSource.secondaryColorArgb,
                primaryTextColor = if (isSystemDark) 0xFFFFFFFF.toInt() else 0xFF0F172A.toInt(),
                secondaryTextColor = if (isSystemDark) 0xE6FFFFFF.toInt() else 0xE61E293B.toInt(),
                tertiaryTextColor = activeSource.secondaryColorArgb,
                accentColor = activeSource.accentColorArgb
            )
            WidgetTheme.ALBUM_ART -> {
                val art = extractArtworkPalette(liveArtwork, activeSource)
                ThemeTextColors(
                    badgeColor = art.secondaryAccent,
                    primaryTextColor = 0xFFFFFFFF.toInt(),
                    secondaryTextColor = 0xEBFFFFFF.toInt(),
                    tertiaryTextColor = art.secondaryAccent,
                    accentColor = art.primaryAccent
                )
            }
            WidgetTheme.GREYSCALE -> ThemeTextColors(
                badgeColor = 0xFFD4D4D8.toInt(),
                primaryTextColor = 0xFFFAFAFA.toInt(),
                secondaryTextColor = 0xFFD4D4D8.toInt(),
                tertiaryTextColor = 0xFF9CA3AF.toInt(),
                accentColor = 0xFFFFFFFF.toInt()
            )
            WidgetTheme.LIQUID_GLASS -> ThemeTextColors(
                badgeColor = 0xFF7DD3FC.toInt(),
                primaryTextColor = 0xFFFFFFFF.toInt(),
                secondaryTextColor = 0xEBFFFFFF.toInt(),
                tertiaryTextColor = 0xB8E0F2FE.toInt(),
                accentColor = 0xFF38BDF8.toInt()
            )
            WidgetTheme.CUSTOM -> {
                val textAlpha = Color.alpha(customColors.textArgb)
                val secAlpha = (textAlpha * 0.85f).toInt().coerceIn(0, 255)
                val terAlpha = (textAlpha * 0.65f).toInt().coerceIn(0, 255)
                ThemeTextColors(
                    badgeColor = customColors.accentArgb,
                    primaryTextColor = customColors.textArgb,
                    secondaryTextColor = (customColors.textArgb and 0x00FFFFFF) or (secAlpha shl 24),
                    tertiaryTextColor = (customColors.textArgb and 0x00FFFFFF) or (terAlpha shl 24),
                    accentColor = customColors.accentArgb
                )
            }
        }
    }

    private data class BackdropCacheKey(
        val widthPx: Int,
        val heightPx: Int,
        val theme: WidgetTheme,
        val activeSource: AudioSource,
        val isSystemDark: Boolean,
        val accentHash: Int,
        val cornerRadiusDp: Int,
        val backdropOpacityPercent: Int,
        val useBlurredArtworkBackdrop: Boolean,
        val artworkHash: Int
    )

    @Volatile
    private var cachedBackdropKey: BackdropCacheKey? = null
    @Volatile
    private var cachedBackdropBitmap: Bitmap? = null

    private data class VolumeSliderCacheKey(
        val widthPx: Int,
        val heightPx: Int,
        val volumePercent: Int,
        val theme: WidgetTheme,
        val activeSource: AudioSource,
        val isSystemDark: Boolean,
        val showThumb: Boolean,
        val accentHash: Int
    )

    @Volatile
    private var cachedVolumeKey: VolumeSliderCacheKey? = null
    @Volatile
    private var cachedVolumeBitmap: Bitmap? = null

    fun renderWidgetBackdrop(
        widthPx: Int,
        heightPx: Int,
        theme: WidgetTheme,
        activeSource: AudioSource,
        isSystemDark: Boolean,
        context: Context? = null,
        customColors: CustomThemeColors = CustomThemeColors(),
        liveArtwork: Bitmap? = null,
        cornerRadiusDp: Int = com.droid.mediawidget.model.WidgetSettings.DEFAULT_CORNER_RADIUS_DP,
        backdropOpacityPercent: Int = com.droid.mediawidget.model.WidgetSettings.DEFAULT_BACKDROP_OPACITY_PERCENT,
        useBlurredArtworkBackdrop: Boolean = false
    ): Bitmap {
        val safeW = widthPx.coerceIn(240, 1600)
        val safeH = heightPx.coerceIn(140, 1600)
        val clampedRadiusDp = cornerRadiusDp.coerceIn(0, 32)
        val clampedOpacity = backdropOpacityPercent.coerceIn(0, 100)
        val opacityFraction = clampedOpacity / 100f
        val sysTokens = resolveSystemColorTokens(context, isSystemDark)
        val artHash = if (theme == WidgetTheme.ALBUM_ART || useBlurredArtworkBackdrop) {
            artworkFingerprint(liveArtwork)
        } else 0

        val cacheKey = BackdropCacheKey(
            widthPx = safeW,
            heightPx = safeH,
            theme = theme,
            activeSource = activeSource,
            isSystemDark = isSystemDark,
            accentHash = sysTokens.primaryAccent xor sysTokens.secondaryAccent xor
                if (theme == WidgetTheme.CUSTOM) customColors.hashCode() else 0,
            cornerRadiusDp = clampedRadiusDp,
            backdropOpacityPercent = clampedOpacity,
            useBlurredArtworkBackdrop = useBlurredArtworkBackdrop,
            artworkHash = artHash
        )
        val cached = cachedBackdropBitmap
        if (cachedBackdropKey == cacheKey && cached != null && !cached.isRecycled) {
            return cached
        }

        val bitmap = createBitmap(safeW, safeH)
        val canvas = Canvas(bitmap)
        val densityScale = context?.resources?.displayMetrics?.density ?: 2f
        val borderStrokeWidth = if (
            theme == WidgetTheme.LIQUID_GLASS ||
            theme == WidgetTheme.DYNAMIC ||
            theme == WidgetTheme.ALBUM_ART
        ) {
            (1.4f * densityScale).coerceIn(2.5f, 4.5f)
        } else {
            (1.15f * densityScale).coerceIn(2.0f, 3.6f)
        }
        val inset = borderStrokeWidth / 2f + 1f
        val cornerRadius = if (clampedRadiusDp == 0) {
            0f
        } else if (context != null) {
            (clampedRadiusDp * context.resources.displayMetrics.density).coerceAtMost(min(safeW, safeH) * 0.45f)
        } else {
            (clampedRadiusDp * 2f).coerceAtMost(min(safeW, safeH) * 0.45f)
        }
        val rect = RectF(inset, inset, safeW - inset, safeH - inset)

        val roundedRectPath = buildSmoothCornerRectPath(rect, cornerRadius)
        val artPalette = if (theme == WidgetTheme.ALBUM_ART || useBlurredArtworkBackdrop) {
            extractArtworkPalette(liveArtwork, activeSource)
        } else null

        canvas.withClip(roundedRectPath) {
            if (useBlurredArtworkBackdrop && liveArtwork != null && !liveArtwork.isRecycled) {
                val blurred = blurBitmap(liveArtwork, radius = 5)
                val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = (230 * opacityFraction).toInt().coerceIn(0, 255)
                }
                canvas.drawBitmap(blurred, null, rect, blurPaint)
                val darkScrim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb((148 * opacityFraction).toInt().coerceIn(0, 255), 10, 14, 24)
                }
                canvas.drawRect(0f, 0f, safeW.toFloat(), safeH.toFloat(), darkScrim)
            } else if (clampedOpacity > 0) {
                // Translucent frosted glass tint scaled by global backdrop opacity
                val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, safeH.toFloat(),
                        if (isSystemDark || theme == WidgetTheme.ALBUM_ART || theme == WidgetTheme.GREYSCALE || theme == WidgetTheme.LIQUID_GLASS) {
                            intArrayOf(
                                scaleAlpha(0x880F172A.toInt(), opacityFraction),
                                scaleAlpha(0x73172033, opacityFraction),
                                scaleAlpha(0x800E1626.toInt(), opacityFraction)
                            )
                        } else {
                            intArrayOf(
                                scaleAlpha(0x96FFFFFF.toInt(), opacityFraction),
                                scaleAlpha(0x80EEF2F6.toInt(), opacityFraction),
                                scaleAlpha(0x8CE2E8F0.toInt(), opacityFraction)
                            )
                        },
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, safeW.toFloat(), safeH.toFloat(), scrimPaint)

                // Frosted glass micro-diffuse veil to emulate optical blur dispersion
                val frostVeilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, safeH.toFloat(),
                        if (isSystemDark) {
                            intArrayOf(
                                scaleAlpha(0x26FFFFFF, opacityFraction),
                                scaleAlpha(0x12FFFFFF, opacityFraction),
                                scaleAlpha(0x1CFFFFFF, opacityFraction)
                            )
                        } else {
                            intArrayOf(
                                scaleAlpha(0x3DFFFFFF, opacityFraction),
                                scaleAlpha(0x1AFFFFFF, opacityFraction),
                                scaleAlpha(0x2EFFFFFF, opacityFraction)
                            )
                        },
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, safeW.toFloat(), safeH.toFloat(), frostVeilPaint)
            }

            if (clampedOpacity > 0) {
                when (theme) {
                    WidgetTheme.SYSTEM_DEFAULT -> drawSystemDefaultBackdrop(
                        canvas,
                        safeW.toFloat(),
                        safeH.toFloat(),
                        sysTokens,
                        isSystemDark
                    )
                    WidgetTheme.DYNAMIC -> drawDynamicBackdrop(
                        canvas,
                        safeW.toFloat(),
                        safeH.toFloat(),
                        activeSource,
                        isSystemDark
                    )
                    WidgetTheme.ALBUM_ART -> drawAlbumArtBackdrop(
                        canvas,
                        safeW.toFloat(),
                        safeH.toFloat(),
                        artPalette ?: extractArtworkPalette(liveArtwork, activeSource),
                        opacityFraction
                    )
                    WidgetTheme.GREYSCALE -> drawGreyscaleBackdrop(canvas, safeW.toFloat(), safeH.toFloat())
                    WidgetTheme.LIQUID_GLASS -> drawLiquidGlassBackdrop(canvas, safeW.toFloat(), safeH.toFloat(), activeSource)
                    WidgetTheme.CUSTOM -> drawCustomBackdrop(canvas, safeW.toFloat(), safeH.toFloat(), customColors, opacityFraction)
                }
            }
        }

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = borderStrokeWidth
            shader = when (theme) {
                WidgetTheme.DYNAMIC -> LinearGradient(
                    0f, 0f, safeW.toFloat(), safeH.toFloat(),
                    intArrayOf(
                        activeSource.secondaryColorArgb,
                        0x44FFFFFF,
                        activeSource.accentColorArgb
                    ),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP
                )
                WidgetTheme.ALBUM_ART -> {
                    val pal = artPalette ?: extractArtworkPalette(liveArtwork, activeSource)
                    LinearGradient(
                        0f, 0f, safeW.toFloat(), safeH.toFloat(),
                        intArrayOf(
                            pal.secondaryAccent,
                            0x55FFFFFF,
                            pal.primaryAccent
                        ),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                WidgetTheme.LIQUID_GLASS -> LinearGradient(
                    0f, 0f, safeW.toFloat(), safeH.toFloat(),
                    intArrayOf(
                        0xF5FFFFFF.toInt(),
                        0x55E0F2FE,
                        0x28FFFFFF,
                        0xAA7DD3FC.toInt()
                    ),
                    floatArrayOf(0f, 0.35f, 0.7f, 1f),
                    Shader.TileMode.CLAMP
                )
                WidgetTheme.GREYSCALE -> LinearGradient(
                    0f, 0f, safeW.toFloat(), safeH.toFloat(),
                    intArrayOf(
                        0x80FFFFFF.toInt(),
                        0x33FFFFFF,
                        0x60FFFFFF
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                WidgetTheme.SYSTEM_DEFAULT -> {
                    val topRim = (sysTokens.borderStart and 0x00FFFFFF) or (0x99 shl 24)
                    val bottomRim = (sysTokens.borderEnd and 0x00FFFFFF) or (0x55 shl 24)
                    LinearGradient(0f, 0f, safeW.toFloat(), safeH.toFloat(), topRim, bottomRim, Shader.TileMode.CLAMP)
                }
                WidgetTheme.CUSTOM -> {
                    val topRim = (customColors.accentArgb and 0x00FFFFFF) or (0xCC shl 24)
                    val bottomRim = (customColors.buttonArgb and 0x00FFFFFF) or (0x88 shl 24)
                    LinearGradient(0f, 0f, safeW.toFloat(), safeH.toFloat(), topRim, bottomRim, Shader.TileMode.CLAMP)
                }
            }
        }
        canvas.drawPath(roundedRectPath, borderPaint)

        cachedBackdropKey = cacheKey
        cachedBackdropBitmap = bitmap
        return bitmap
    }

    /**
     * Builds a modern rounded rectangle path with crisp corner curves
     * so the background remains a full-width/height rectangle fitting all foreground objects.
     */
    fun buildSmoothCornerRectPath(rect: RectF, cornerRadius: Float): Path {
        return Path().apply {
            if (cornerRadius <= 0f) {
                addRect(rect, Path.Direction.CW)
            } else {
                addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)
            }
        }
    }

    private fun drawSystemDefaultBackdrop(
        canvas: Canvas,
        w: Float,
        h: Float,
        sysTokens: SystemColorTokens,
        isSystemDark: Boolean
    ) {
        // Transparent backdrop without dark base fill: wallpaper shows through cleanly
        // Tonal Material You primary & secondary accent aura from the system color scheme
        val auraAlpha1 = if (isSystemDark) 0x45 else 0x28
        val primaryAuraColor = (sysTokens.primaryAccent and 0x00FFFFFF) or (auraAlpha1 shl 24)
        val auraPaint1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.18f,
                h * 0.22f,
                w * 0.65f,
                intArrayOf(primaryAuraColor, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, auraPaint1)

        val auraAlpha2 = if (isSystemDark) 0x35 else 0x20
        val secondaryAuraColor = (sysTokens.secondaryAccent and 0x00FFFFFF) or (auraAlpha2 shl 24)
        val auraPaint2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.85f,
                h * 0.82f,
                w * 0.55f,
                intArrayOf(secondaryAuraColor, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, auraPaint2)
    }

    private fun drawDynamicBackdrop(
        canvas: Canvas,
        w: Float,
        h: Float,
        activeSource: AudioSource,
        isSystemDark: Boolean
    ) {
        val accent = activeSource.accentColorArgb
        val secondary = activeSource.secondaryColorArgb

        // Transparent backdrop without dark base fill: wallpaper shows through cleanly
        // Primary Dynamic Brand Bloom
        val bloomAlpha1 = if (isSystemDark) 0x75 else 0x45
        val bloomColor1 = (accent and 0x00FFFFFF) or (bloomAlpha1 shl 24)
        val bloomPaint1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.20f,
                h * 0.25f,
                w * 0.65f,
                intArrayOf(bloomColor1, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bloomPaint1)

        // Secondary Dynamic Brand Ambient Glow
        val bloomAlpha2 = if (isSystemDark) 0x62 else 0x38
        val bloomColor2 = (secondary and 0x00FFFFFF) or (bloomAlpha2 shl 24)
        val bloomPaint2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.85f,
                h * 0.75f,
                w * 0.55f,
                intArrayOf(bloomColor2, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bloomPaint2)

        // Soft subtle top specular catchlight
        val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h * 0.40f,
                if (isSystemDark) "#1FFFFFFF".toColorInt() else "#33FFFFFF".toColorInt(),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h * 0.40f, specularPaint)
    }

    private fun drawGreyscaleBackdrop(canvas: Canvas, w: Float, h: Float) {
        // Transparent backdrop without dark base fill
        val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h * 0.42f,
                "#22FFFFFF".toColorInt(),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h * 0.42f, sheenPaint)
    }

    private fun drawLiquidGlassBackdrop(
        canvas: Canvas,
        w: Float,
        h: Float,
        activeSource: AudioSource
    ) {
        // Transparent backdrop without dark base fill: real liquid frosted glass
        val cyanBloom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.15f,
                h * 0.18f,
                w * 0.55f,
                intArrayOf("#6638BDF8".toColorInt(), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, cyanBloom)

        val violetBloom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.85f,
                h * 0.78f,
                w * 0.55f,
                intArrayOf("#59A78BFA".toColorInt(), Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, violetBloom)

        val sourceTint = (activeSource.accentColorArgb and 0x00FFFFFF) or (0x40 shl 24)
        val sourceBloom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.52f,
                h * 0.45f,
                w * 0.48f,
                intArrayOf(sourceTint, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, sourceBloom)

        val frostVeil = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(
                    "#3DFFFFFF".toColorInt(),
                    "#18FFFFFF".toColorInt(),
                    "#2AFFFFFF".toColorInt()
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, frostVeil)

        val specularPath = Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, h * 0.28f)
            quadTo(w * 0.48f, h * 0.48f, 0f, h * 0.34f)
            close()
        }
        val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h * 0.48f,
                "#42FFFFFF".toColorInt(),
                "#04FFFFFF".toColorInt(),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawPath(specularPath, specularPaint)
    }

    private fun drawAlbumArtBackdrop(
        canvas: Canvas,
        w: Float,
        h: Float,
        palette: ArtworkPalette,
        opacityFraction: Float
    ) {
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, w, h,
                scaleAlpha((palette.surfaceStart and 0x00FFFFFF) or (0xC8 shl 24), opacityFraction),
                scaleAlpha((palette.surfaceEnd and 0x00FFFFFF) or (0xD8 shl 24), opacityFraction),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, basePaint)

        val primaryBloom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.22f, h * 0.24f, w * 0.68f,
                intArrayOf(
                    scaleAlpha((palette.primaryAccent and 0x00FFFFFF) or (0x78 shl 24), opacityFraction),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, primaryBloom)

        val secondaryBloom = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.84f, h * 0.78f, w * 0.58f,
                intArrayOf(
                    scaleAlpha((palette.secondaryAccent and 0x00FFFFFF) or (0x60 shl 24), opacityFraction),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, secondaryBloom)
    }

    private fun drawCustomBackdrop(
        canvas: Canvas,
        w: Float,
        h: Float,
        customColors: CustomThemeColors,
        opacityFraction: Float = 1f
    ) {
        val bgAlpha = (Color.alpha(customColors.backgroundArgb) * opacityFraction).toInt().coerceIn(0, 255)
        val bgSoftAlpha = (bgAlpha * 0.85f).toInt().coerceIn(0, 255)
        val bgBase = (customColors.backgroundArgb and 0x00FFFFFF) or (bgAlpha shl 24)
        val bgSoft = (customColors.backgroundArgb and 0x00FFFFFF) or (bgSoftAlpha shl 24)
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w, h, bgBase, bgSoft, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w, h, basePaint)

        val accentAlpha = (Color.alpha(customColors.accentArgb) * 0.30f * opacityFraction).toInt().coerceIn(0, 255)
        val accentBloom = (customColors.accentArgb and 0x00FFFFFF) or (accentAlpha shl 24)
        val bloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.2f,
                h * 0.2f,
                w * 0.65f,
                intArrayOf(accentBloom, Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bloomPaint)
    }

    /**
     * Renders the cover art for the widget. If `liveArtwork` (extracted from the active Android
     * `MediaSession`) is provided, renders that real cover art center-cropped with rounded corners
     * and a glass rim. If no metadata artwork is available, replaces the artwork with the selected
     * app's official icon. Automatically applies monochrome desaturation when `theme == WidgetTheme.GREYSCALE`.
     */
    fun renderCoverArt(
        sizePx: Int,
        trackState: MediaTrackState,
        theme: WidgetTheme,
        liveArtwork: Bitmap? = null,
        context: Context? = null
    ): Bitmap {
        val safeSize = sizePx.coerceIn(96, 512)
        val colorBitmap = createBitmap(safeSize, safeSize)
        val canvas = Canvas(colorBitmap)
        val s = safeSize.toFloat()
        val cornerRadius = s * 0.20f
        val rect = RectF(0f, 0f, s, s)

        val clipPath = Path().apply {
            addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.withClip(clipPath) {

        if (liveArtwork != null && !liveArtwork.isRecycled && liveArtwork.width > 0 && liveArtwork.height > 0) {
            val srcW = liveArtwork.width
            val srcH = liveArtwork.height
            val cropDim = min(srcW, srcH)
            val srcLeft = (srcW - cropDim) / 2
            val srcTop = (srcH - cropDim) / 2
            val srcRect = Rect(srcLeft, srcTop, srcLeft + cropDim, srcTop + cropDim)
            val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(liveArtwork, srcRect, rect, bitmapPaint)
        } else {
            val source = trackState.activeSource
            val gradientColors = when (source) {
                AudioSource.SPOTIFY -> intArrayOf(
                    "#FF0A2E1D".toColorInt(),
                    "#FF14532D".toColorInt(),
                    "#FF1DB954".toColorInt()
                )
                AudioSource.LIBBY -> intArrayOf(
                    "#FF2D0B28".toColorInt(),
                    "#FF831843".toColorInt(),
                    "#FFEC4899".toColorInt()
                )
                AudioSource.AUDIBLE -> intArrayOf(
                    "#FF2E1505".toColorInt(),
                    "#FF9A3412".toColorInt(),
                    "#FFFF9100".toColorInt()
                )
                AudioSource.TIDAL -> intArrayOf(
                    "#FF090D16".toColorInt(),
                    "#FF164E63".toColorInt(),
                    "#FF00D8E8".toColorInt()
                )
                AudioSource.QOBUZ -> intArrayOf(
                    "#FF0A192F".toColorInt(),
                    "#FF1E40AF".toColorInt(),
                    "#FF1D6CE0".toColorInt()
                )
                AudioSource.YOUTUBE -> intArrayOf(
                    "#FF2B0606".toColorInt(),
                    "#FF991B1B".toColorInt(),
                    "#FFFF0000".toColorInt()
                )
                AudioSource.YOUTUBE_MUSIC -> intArrayOf(
                    "#FF2A060E".toColorInt(),
                    "#FF9F1239".toColorInt(),
                    "#FFFF0033".toColorInt()
                )
                AudioSource.APPLE_MUSIC -> intArrayOf(
                    "#FF2D0A14".toColorInt(),
                    "#FF9F1239".toColorInt(),
                    "#FFFA243C".toColorInt()
                )
                AudioSource.AMAZON_MUSIC -> intArrayOf(
                    "#FF041C2C".toColorInt(),
                    "#FF0369A1".toColorInt(),
                    "#FF00A8E1".toColorInt()
                )
                AudioSource.MUSICOLET -> intArrayOf(
                    "#FF042420".toColorInt(),
                    "#FF0F766E".toColorInt(),
                    "#FF00BFA5".toColorInt()
                )
                AudioSource.OTHER -> intArrayOf(
                    "#FF0F172A".toColorInt(),
                    "#FF1E293B".toColorInt(),
                    "#FF3B82F6".toColorInt()
                )
            }

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, s, s, gradientColors, floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            }
            canvas.drawRect(rect, bgPaint)

            // When no metadata artwork is available, render the selected app's icon
            var iconDrawn = false
            if (context != null) {
                try {
                    val targetPkg = if (source == AudioSource.OTHER) trackState.customPackageName ?: "" else source.packageName
                    val iconDrawable = (if (targetPkg.isNotBlank()) {
                        try {
                            context.packageManager.getApplicationIcon(targetPkg)
                        } catch (_: Exception) {
                            null
                        }
                    } else null) ?: run {
                        val fallbackRes = iconResForSource(source)
                        if (fallbackRes != null) {
                            androidx.core.content.ContextCompat.getDrawable(context, fallbackRes)
                        } else null
                    }

                    if (iconDrawable != null) {
                        val iconInset = s * 0.20f
                        iconDrawable.setBounds(
                            iconInset.toInt(),
                            iconInset.toInt(),
                            (s - iconInset).toInt(),
                            (s - iconInset).toInt()
                        )
                        iconDrawable.draw(canvas)
                        iconDrawn = true
                    }
                } catch (_: Exception) {
                }
            }

            if (!iconDrawn) {
                val center = s * 0.5f
                val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = "#44FFFFFF".toColorInt()
                    style = Paint.Style.FILL
                }
                canvas.drawCircle(center, center, s * 0.28f, discPaint)
            }
        }

        val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, s * 0.6f, s * 0.6f,
                "#38FFFFFF".toColorInt(),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, glossPaint)
        }

        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = s * 0.025f
            color = "#66FFFFFF".toColorInt()
        }
        canvas.drawRoundRect(
            RectF(s * 0.015f, s * 0.015f, s * 0.985f, s * 0.985f),
            cornerRadius,
            cornerRadius,
            framePaint
        )

        if (theme == WidgetTheme.GREYSCALE) {
            val greyBitmap = createBitmap(safeSize, safeSize)
            val greyCanvas = Canvas(greyBitmap)
            val matrix = ColorMatrix().apply { setSaturation(0f) }
            val greyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            }
            greyCanvas.drawBitmap(colorBitmap, 0f, 0f, greyPaint)
            return greyBitmap
        }

        return colorBitmap
    }

    /**
     * Renders a sleek volume track (optionally with thumb; the widget uses a plain 0-100% level bar) + glowing active fill + circular thumb knob
     * at the exact current volume percentage (`0..100`) so the widget displays a true
     * interactive volume slider adapting to the active theme & system color scheme.
     */
    fun renderVolumeSlider(
        widthPx: Int,
        heightPx: Int,
        volumePercent: Int,
        theme: WidgetTheme,
        activeSource: AudioSource,
        isSystemDark: Boolean,
        context: Context? = null,
        showThumb: Boolean = true,
        customColors: CustomThemeColors = CustomThemeColors(),
        liveArtwork: Bitmap? = null
    ): Bitmap {
        val safeW = widthPx.coerceIn(120, 600)
        val safeH = heightPx.coerceIn(28, 96)
        val sysTokens = resolveSystemColorTokens(context, isSystemDark)
        val artPalette = if (theme == WidgetTheme.ALBUM_ART) {
            extractArtworkPalette(liveArtwork, activeSource)
        } else null

        val cacheKey = VolumeSliderCacheKey(
            widthPx = safeW,
            heightPx = safeH,
            volumePercent = volumePercent,
            theme = theme,
            activeSource = activeSource,
            isSystemDark = isSystemDark,
            showThumb = showThumb,
            accentHash = sysTokens.primaryAccent xor sysTokens.secondaryAccent xor
                (if (theme == WidgetTheme.CUSTOM) customColors.hashCode() else 0) xor
                (artPalette?.hashCode() ?: 0)
        )
        val cached = cachedVolumeBitmap
        if (cachedVolumeKey == cacheKey && cached != null && !cached.isRecycled) {
            return cached
        }

        val bitmap = createBitmap(safeW, safeH)
        val canvas = Canvas(bitmap)

        val w = safeW.toFloat()
        val h = safeH.toFloat()
        val centerY = h * 0.5f
        val thumbRadius = h * 0.28f
        val horizontalPad = if (showThumb) thumbRadius + 4f else 4f
        val trackLeft = horizontalPad
        val trackRight = w - horizontalPad
        val trackWidth = (trackRight - trackLeft).coerceAtLeast(10f)
        val trackHalfHeight = if (showThumb) h * 0.12f else h * 0.17f

        val clampedPct = volumePercent.coerceIn(0, 100) / 100f
        val thumbX = trackLeft + trackWidth * clampedPct

        // 1. Inactive Slider Track
        val trackBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (!isSystemDark && theme == WidgetTheme.SYSTEM_DEFAULT) {
                (sysTokens.tertiaryText and 0x00FFFFFF) or (0x40 shl 24)
            } else {
                0x38FFFFFF
            }
            style = Paint.Style.FILL
        }
        val fullTrackRect = RectF(trackLeft, centerY - trackHalfHeight, trackRight, centerY + trackHalfHeight)
        canvas.drawRoundRect(fullTrackRect, trackHalfHeight, trackHalfHeight, trackBgPaint)

        // 2. Active Filled Slider Track up to Thumb
        if (clampedPct > 0.01f) {
            val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = when (theme) {
                    WidgetTheme.DYNAMIC -> LinearGradient(
                        trackLeft, centerY, thumbX, centerY,
                        activeSource.accentColorArgb,
                        activeSource.secondaryColorArgb,
                        Shader.TileMode.CLAMP
                    )
                    WidgetTheme.ALBUM_ART -> {
                        val pal = artPalette ?: extractArtworkPalette(liveArtwork, activeSource)
                        LinearGradient(
                            trackLeft, centerY, thumbX, centerY,
                            pal.primaryAccent,
                            pal.secondaryAccent,
                            Shader.TileMode.CLAMP
                        )
                    }
                    WidgetTheme.GREYSCALE -> LinearGradient(
                        trackLeft, centerY, thumbX, centerY,
                        0xFFA1A1AA.toInt(),
                        0xFFFFFFFF.toInt(),
                        Shader.TileMode.CLAMP
                    )
                    WidgetTheme.LIQUID_GLASS -> LinearGradient(
                        trackLeft, centerY, thumbX, centerY,
                        0xFF38BDF8.toInt(),
                        0xFFE0F2FE.toInt(),
                        Shader.TileMode.CLAMP
                    )
                    WidgetTheme.SYSTEM_DEFAULT -> LinearGradient(
                        trackLeft, centerY, thumbX, centerY,
                        sysTokens.primaryAccent,
                        sysTokens.secondaryAccent,
                        Shader.TileMode.CLAMP
                    )
                    WidgetTheme.CUSTOM -> LinearGradient(
                        trackLeft, centerY, thumbX, centerY,
                        customColors.accentArgb,
                        (customColors.accentArgb and 0x00FFFFFF) or (0xCC shl 24),
                        Shader.TileMode.CLAMP
                    )
                }
            }
            val activeRect = RectF(
                trackLeft,
                centerY - trackHalfHeight,
                thumbX.coerceAtLeast(trackLeft + trackHalfHeight * 2),
                centerY + trackHalfHeight
            )
            canvas.drawRoundRect(activeRect, trackHalfHeight, trackHalfHeight, activePaint)
        }

        if (!showThumb) {
            cachedVolumeKey = cacheKey
            cachedVolumeBitmap = bitmap
            return bitmap
        }

        // 3. Slider Thumb Halo & Knob
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when (theme) {
                WidgetTheme.DYNAMIC -> (activeSource.accentColorArgb and 0x00FFFFFF) or (0x55 shl 24)
                WidgetTheme.SYSTEM_DEFAULT -> (sysTokens.primaryAccent and 0x00FFFFFF) or (0x40 shl 24)
                else -> 0x40FFFFFF
            }
            style = Paint.Style.FILL
        }
        canvas.drawCircle(thumbX, centerY, thumbRadius * 1.28f, haloPaint)

        val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (!isSystemDark && theme == WidgetTheme.SYSTEM_DEFAULT) {
                sysTokens.primaryAccent
            } else {
                Color.WHITE
            }
            style = Paint.Style.FILL
        }
        canvas.drawCircle(thumbX, centerY, thumbRadius, thumbPaint)

        val thumbBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when (theme) {
                WidgetTheme.DYNAMIC -> activeSource.accentColorArgb
                WidgetTheme.ALBUM_ART -> (artPalette ?: extractArtworkPalette(liveArtwork, activeSource)).primaryAccent
                WidgetTheme.GREYSCALE -> 0xFF52525B.toInt()
                WidgetTheme.LIQUID_GLASS -> 0xFF38BDF8.toInt()
                WidgetTheme.SYSTEM_DEFAULT -> sysTokens.primaryAccent
                WidgetTheme.CUSTOM -> customColors.accentArgb
            }
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
        }
        canvas.drawCircle(thumbX, centerY, thumbRadius, thumbBorderPaint)

        cachedVolumeKey = cacheKey
        cachedVolumeBitmap = bitmap
        return bitmap
    }
}
