package com.droid.mediawidget.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import com.droid.mediawidget.model.AudioSource
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Caches the real cover art Bitmap extracted from the active Android MediaSession
 * on a per-audio-source basis in memory and in the app's local cache directory so the
 * AppWidget immediately displays the exact artwork or installed app icon for whichever
 * audio source is currently active.
 */
object LiveMediaArtworkCache {
    private val inMemoryArtworks = ConcurrentHashMap<String, Bitmap>()
    private val inMemorySignatures = ConcurrentHashMap<String, String>()

    @Volatile
    private var lastActiveSource: AudioSource = AudioSource.SPOTIFY

    private fun cacheFile(context: Context, sourceId: String): File =
        File(context.cacheDir, "live_cover_${sourceId}.png")

    fun updateArtwork(context: Context, source: AudioSource, signature: String, bitmap: Bitmap?) {
        lastActiveSource = source
        val sourceKey = source.id
        if (bitmap == null) {
            inMemoryArtworks.remove(sourceKey)
            inMemorySignatures.remove(sourceKey)
            try {
                cacheFile(context, sourceKey).delete()
            } catch (_: Exception) {
            }
            return
        }

        val scaled = scaleDownIfNeeded(bitmap, 320)
        inMemoryArtworks[sourceKey] = scaled
        inMemorySignatures[sourceKey] = signature
        try {
            val file = cacheFile(context, sourceKey)
            FileOutputStream(file).use { out ->
                scaled.compress(Bitmap.CompressFormat.PNG, 92, out)
            }
        } catch (_: Exception) {
        }
    }

    fun updateArtwork(context: Context, signature: String, bitmap: Bitmap?) {
        updateArtwork(context, lastActiveSource, signature, bitmap)
    }

    fun getArtwork(context: Context, source: AudioSource): Bitmap? {
        val sourceKey = source.id
        inMemoryArtworks[sourceKey]?.let { if (!it.isRecycled) return it }
        return try {
            val file = cacheFile(context, sourceKey)
            if (file.exists()) {
                BitmapFactory.decodeFile(file.absolutePath)?.also {
                    inMemoryArtworks[sourceKey] = it
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun getArtwork(context: Context): Bitmap? = getArtwork(context, lastActiveSource)

    fun clear(context: Context, source: AudioSource? = null) {
        if (source != null) {
            inMemoryArtworks.remove(source.id)
            inMemorySignatures.remove(source.id)
            try {
                cacheFile(context, source.id).delete()
            } catch (_: Exception) {
            }
        } else {
            inMemoryArtworks.clear()
            inMemorySignatures.clear()
            AudioSource.entries.forEach { s ->
                try {
                    cacheFile(context, s.id).delete()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun scaleDownIfNeeded(source: Bitmap, maxDimension: Int): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        if (w <= maxDimension && h <= maxDimension) {
            return source.copy(Bitmap.Config.ARGB_8888, false) ?: source
        }
        val ratio = minOf(maxDimension.toFloat() / w.toFloat(), maxDimension.toFloat() / h.toFloat())
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        return source.scale(targetW, targetH)
    }
}
