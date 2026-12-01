package com.droid.mediawidget.widget

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.WidgetTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class WidgetVisualRendererTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    private fun createSolidArtwork(color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(64 * 64) { color }
        bmp.setPixels(pixels, 0, 64, 0, 0, 64, 64)
        return bmp
    }

    @Test
    fun extractArtworkPalette_extractsVibrantHueAndFallsBackWhenNull() {
        val fallback = WidgetVisualRenderer.extractArtworkPalette(null, AudioSource.AUDIBLE)
        assertEquals(AudioSource.AUDIBLE.accentColorArgb, fallback.primaryAccent)

        val magentaArt = createSolidArtwork(Color.rgb(235, 40, 140))
        val extracted = WidgetVisualRenderer.extractArtworkPalette(magentaArt, AudioSource.SPOTIFY)
        assertTrue(
            "Expected magenta accent to have high red channel, got ${Color.red(extracted.primaryAccent)}",
            Color.red(extracted.primaryAccent) > 180
        )
        assertNotEquals(AudioSource.SPOTIFY.accentColorArgb, extracted.primaryAccent)
    }

    @Test
    fun blurBitmap_producesSmoothNonEmptyBitmap() {
        val checker = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(64 * 64) { idx ->
            val x = idx % 64
            if (x < 32) Color.WHITE else Color.BLACK
        }
        checker.setPixels(pixels, 0, 64, 0, 0, 64, 64)

        val blurred = WidgetVisualRenderer.blurBitmap(checker, radius = 5)
        assertEquals(64, blurred.width)
        assertEquals(64, blurred.height)
        // Center seam should be blended gray rather than pure black or white
        val seamRed = Color.red(blurred.getPixel(32, 32))
        assertTrue("Expected blended seam pixel, got red=$seamRed", seamRed in 40..220)
    }

    @Test
    fun renderWidgetBackdrop_supportsAlbumArtBlurCornerRadiusAndOpacity() {
        val artwork = createSolidArtwork(Color.rgb(220, 60, 180))

        val albumArtBmp = WidgetVisualRenderer.renderWidgetBackdrop(
            widthPx = 360,
            heightPx = 200,
            theme = WidgetTheme.ALBUM_ART,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = true,
            context = context,
            liveArtwork = artwork,
            cornerRadiusDp = 8,
            backdropOpacityPercent = 90,
            useBlurredArtworkBackdrop = false
        )
        assertNotNull(albumArtBmp)
        assertEquals(360, albumArtBmp.width)
        assertEquals(200, albumArtBmp.height)

        val blurredBmp = WidgetVisualRenderer.renderWidgetBackdrop(
            widthPx = 360,
            heightPx = 200,
            theme = WidgetTheme.SYSTEM_DEFAULT,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = false,
            context = context,
            liveArtwork = artwork,
            cornerRadiusDp = 28,
            backdropOpacityPercent = 80,
            useBlurredArtworkBackdrop = true
        )
        assertNotNull(blurredBmp)
        assertNotEquals(albumArtBmp, blurredBmp)

        val textColors = WidgetVisualRenderer.resolveTextColors(
            theme = WidgetTheme.SYSTEM_DEFAULT,
            activeSource = AudioSource.SPOTIFY,
            isSystemDark = false,
            context = context,
            liveArtwork = artwork,
            useBlurredArtworkBackdrop = true
        )
        assertEquals(Color.WHITE, textColors.primaryTextColor)
    }

    @Test
    fun renderWidgetBackdrop_rendersCrispEdgesAtZeroTo32DpCornerRadii() {
        val radii = listOf(0, 12, 22, 32)
        val rendered = radii.map { radius ->
            WidgetVisualRenderer.renderWidgetBackdrop(
                widthPx = 360,
                heightPx = 220,
                theme = WidgetTheme.LIQUID_GLASS,
                activeSource = AudioSource.SPOTIFY,
                isSystemDark = true,
                context = context,
                cornerRadiusDp = radius,
                backdropOpacityPercent = 90
            )
        }
        rendered.forEach { bmp ->
            assertNotNull(bmp)
            assertEquals(360, bmp.width)
            assertEquals(220, bmp.height)
        }
        // Distinct cached bitmaps per corner radius
        assertNotEquals(rendered[0], rendered[1])
        assertNotEquals(rendered[1], rendered[2])
        assertNotEquals(rendered[2], rendered[3])

        // Inset rect path cleanly handles both 0dp (square) and 32dp (rounded) without clipping
        val inset = 3.0f / 2f + 1f
        val rect = android.graphics.RectF(inset, inset, 360f - inset, 220f - inset)
        val squareBounds = android.graphics.RectF()
        WidgetVisualRenderer.buildSmoothCornerRectPath(rect, 0f).computeBounds(squareBounds, true)
        assertEquals(rect.left, squareBounds.left, 0.5f)
        assertEquals(rect.right, squareBounds.right, 0.5f)

        val roundBounds = android.graphics.RectF()
        WidgetVisualRenderer.buildSmoothCornerRectPath(rect, 64f).computeBounds(roundBounds, true)
        assertEquals(rect.left, roundBounds.left, 0.5f)
        assertEquals(rect.right, roundBounds.right, 0.5f)
    }

    @Test
    fun renderWidgetBackdrop_drawsVisibleBorderOnAllFourEdges() {
        val themes = listOf(WidgetTheme.SYSTEM_DEFAULT, WidgetTheme.LIQUID_GLASS, WidgetTheme.DYNAMIC)
        val radii = listOf(0, 22, 32)
        val widthPx = 960
        val heightPx = 450
        val densityScale = context.resources.displayMetrics.density

        for (theme in themes) {
            val expectedStroke = if (
                theme == WidgetTheme.LIQUID_GLASS ||
                theme == WidgetTheme.DYNAMIC ||
                theme == WidgetTheme.ALBUM_ART
            ) {
                (1.4f * densityScale).coerceIn(2.5f, 4.5f)
            } else {
                (1.15f * densityScale).coerceIn(2.0f, 3.6f)
            }
            val inset = expectedStroke / 2f + 1f
            val borderRect = android.graphics.RectF(inset, inset, widthPx - inset, heightPx - inset)

            for (radius in radii) {
                val bmp = WidgetVisualRenderer.renderWidgetBackdrop(
                    widthPx = widthPx,
                    heightPx = heightPx,
                    theme = theme,
                    activeSource = AudioSource.SPOTIFY,
                    isSystemDark = true,
                    context = context,
                    cornerRadiusDp = radius,
                    backdropOpacityPercent = 85
                )
                assertEquals(widthPx, bmp.width)
                assertEquals(heightPx, bmp.height)

                val radiusPx = if (radius == 0) 0f else radius * densityScale
                val bounds = android.graphics.RectF()
                WidgetVisualRenderer.buildSmoothCornerRectPath(borderRect, radiusPx).computeBounds(bounds, true)

                // Outer edge of the stroke on all 4 sides stays strictly inside [0, widthPx] x [0, heightPx]
                assertTrue("Top border clipped for $theme r=$radius", bounds.top - expectedStroke / 2f >= 0.5f)
                assertTrue("Bottom border clipped for $theme r=$radius", bounds.bottom + expectedStroke / 2f <= heightPx - 0.5f)
                assertTrue("Left border clipped for $theme r=$radius", bounds.left - expectedStroke / 2f >= 0.5f)
                assertTrue("Right border clipped for $theme r=$radius", bounds.right + expectedStroke / 2f <= widthPx - 0.5f)
            }
        }
    }
}
