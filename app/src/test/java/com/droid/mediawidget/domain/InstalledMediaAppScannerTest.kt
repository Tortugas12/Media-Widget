package com.droid.mediawidget.domain

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droid.mediawidget.data.InMemoryPreferencesStore
import com.droid.mediawidget.model.AudioSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class InstalledMediaAppScannerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        InstalledMediaAppScanner.clearCache()
    }

    private fun registerFakeInstalledMediaApp(packageName: String, label: String) {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val appInfo = ApplicationInfo().apply {
            this.packageName = packageName
            nonLocalizedLabel = label
        }
        val pkgInfo = PackageInfo().apply {
            this.packageName = packageName
            applicationInfo = appInfo
        }
        shadowPm.installPackage(pkgInfo)

        val launchActivity = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                this.packageName = packageName
                name = "$packageName.MainActivity"
                applicationInfo = appInfo
            }
        }
        val launchIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(packageName)
        }
        shadowPm.addResolveInfoForIntent(launchIntent, launchActivity)

        val mediaButtonReceiver = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                this.packageName = packageName
                name = "$packageName.MediaReceiver"
                applicationInfo = appInfo
            }
        }
        shadowPm.addResolveInfoForIntent(Intent(Intent.ACTION_MEDIA_BUTTON), mediaButtonReceiver)
    }

    @Test
    fun scan_discoversCustomMediaAppsAndExcludesBuiltInsAndSelf() {
        registerFakeInstalledMediaApp("au.com.shiftyjelly.pocketcasts", "Pocket Casts")
        registerFakeInstalledMediaApp(AudioSource.SPOTIFY.packageName, "Spotify")

        val discovered = InstalledMediaAppScanner.scan(context)

        assertTrue(discovered.any { it.packageName == "au.com.shiftyjelly.pocketcasts" && it.displayName == "Pocket Casts" })
        assertFalse(discovered.any { it.packageName == AudioSource.SPOTIFY.packageName })
        assertFalse(discovered.any { it.packageName == context.packageName })
    }

    @Test
    fun setActiveCustomApp_switchesAndRestoresPerPackageState() {
        val store = InMemoryPreferencesStore()
        val bridge = FakeMediaSystemBridge()
        val controller = MediaPlaybackController(bridge, store)

        controller.setActiveCustomApp("au.com.shiftyjelly.pocketcasts", "Pocket Casts")
        assertEquals(AudioSource.OTHER, controller.mediaState.value.activeSource)
        assertEquals("au.com.shiftyjelly.pocketcasts", controller.mediaState.value.customPackageName)
        assertEquals("Pocket Casts", controller.mediaState.value.customDisplayName)

        controller.onExternalMediaBroadcast(
            title = "Episode 42",
            artist = "Tech Podcast",
            album = "Season 3",
            durationMs = 1_800_000L,
            positionMs = 300_000L,
            isPlaying = true,
            source = AudioSource.OTHER,
            sourcePackageName = "au.com.shiftyjelly.pocketcasts",
            customDisplayName = "Pocket Casts"
        )

        // Switch away to Spotify, then back to Pocket Casts -> restores episode metadata
        controller.setActiveSource(AudioSource.SPOTIFY)
        assertEquals(AudioSource.SPOTIFY, controller.mediaState.value.activeSource)

        controller.setActiveCustomApp("au.com.shiftyjelly.pocketcasts", "Pocket Casts")
        assertEquals("Episode 42", controller.mediaState.value.title)
        assertEquals("Tech Podcast", controller.mediaState.value.artist)
    }
}
