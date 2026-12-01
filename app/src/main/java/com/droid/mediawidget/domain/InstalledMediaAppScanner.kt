package com.droid.mediawidget.domain

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.DiscoveredMediaApp
import com.droid.mediawidget.service.ActiveMediaSessionRegistry
import java.util.concurrent.ConcurrentHashMap

/**
 * Discovers installed media player apps on the device using Play Store-compliant intent queries
 * (`ACTION_MEDIA_BUTTON`, `MediaBrowserService`, `MediaSessionService`) plus any currently active
 * system `MediaController` sessions — requiring no `QUERY_ALL_PACKAGES` permission.
 */
object InstalledMediaAppScanner {

    private val iconCache = ConcurrentHashMap<String, Bitmap>()

    fun scan(context: Context): List<DiscoveredMediaApp> {
        val pm = context.packageManager
        val discoveredPackages = LinkedHashSet<String>()

        val receiverIntents = listOf(
            Intent(Intent.ACTION_MEDIA_BUTTON)
        )
        for (intent in receiverIntents) {
            runCatching {
                pm.queryBroadcastReceivers(intent, 0).forEach { info ->
                    val pkg = info.activityInfo?.packageName
                    if (!pkg.isNullOrBlank()) discoveredPackages.add(pkg)
                }
            }
        }

        val serviceIntents = listOf(
            Intent("android.media.browse.MediaBrowserService"),
            Intent("androidx.media3.session.MediaSessionService")
        )
        for (intent in serviceIntents) {
            runCatching {
                pm.queryIntentServices(intent, 0).forEach { info ->
                    val pkg = info.serviceInfo?.packageName
                    if (!pkg.isNullOrBlank()) discoveredPackages.add(pkg)
                }
            }
        }

        runCatching {
            ActiveMediaSessionRegistry.allControllers.forEach { ctrl ->
                if (!ctrl.packageName.isNullOrBlank()) discoveredPackages.add(ctrl.packageName)
            }
        }

        return discoveredPackages
            .filter { pkg -> isEligibleCustomMediaPackage(context, pkg) }
            .map { pkg ->
                DiscoveredMediaApp(
                    packageName = pkg,
                    displayName = resolveAppLabel(context, pkg)
                )
            }
            .sortedBy { it.displayName.lowercase() }
    }

    fun isEligibleCustomMediaPackage(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        if (packageName.equals(context.packageName, ignoreCase = true)) return false
        val builtIn = AudioSource.fromPackageName(packageName)
        if (builtIn != null && builtIn != AudioSource.OTHER) return false
        return try {
            context.packageManager.getLaunchIntentForPackage(packageName) != null
        } catch (_: Exception) {
            false
        }
    }

    fun resolveAppLabel(context: Context, packageName: String): String {
        return try {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(appInfo).toString().ifBlank { fallbackLabelFromPackage(packageName) }
        } catch (_: Exception) {
            fallbackLabelFromPackage(packageName)
        }
    }

    fun loadAppIconBitmap(context: Context, packageName: String, sizePx: Int = 64): Bitmap? {
        if (packageName.isBlank()) return null
        val key = "${packageName}_$sizePx"
        iconCache[key]?.let { if (!it.isRecycled) return it }
        return try {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            val safeSize = sizePx.coerceIn(24, 192)
            val bitmap = createBitmap(safeSize, safeSize)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, safeSize, safeSize)
            drawable.draw(canvas)
            iconCache[key] = bitmap
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    fun clearCache() {
        iconCache.clear()
    }

    private fun fallbackLabelFromPackage(packageName: String): String {
        val tail = packageName.substringAfterLast('.')
        return tail.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}
