package com.droid.mediawidget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.droid.mediawidget.data.SharedPreferencesStore
import com.droid.mediawidget.data.WidgetSettingsRepository
import com.droid.mediawidget.domain.AndroidMediaSystemBridge
import com.droid.mediawidget.domain.MediaPlaybackController
import com.droid.mediawidget.service.SystemVolumeObserver
import com.droid.mediawidget.ui.SettingsScreen
import com.droid.mediawidget.ui.SettingsViewModel
import com.droid.mediawidget.widget.MediaControlWidgetProvider
import android.provider.Settings
import com.droid.mediawidget.service.ActiveMediaSessionRegistry

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: SettingsViewModel
    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        runCatching { SystemVolumeObserver.register(applicationContext) }

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        val isWidgetConfigFlow = appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID

        val store = SharedPreferencesStore(applicationContext)
        val settingsRepository = WidgetSettingsRepository(store)
        val playbackController = MediaPlaybackController(
            bridge = AndroidMediaSystemBridge(applicationContext),
            store = store
        )

        viewModel = SettingsViewModel(
            settingsRepository = settingsRepository,
            playbackController = playbackController,
            onWidgetRefreshRequested = {
                MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
            },
            sessionDiagnosticsProvider = {
                ActiveMediaSessionRegistry.inspectActiveSession(applicationContext)
            }
        )

        syncLiveSystemState()

        setContent {
            SettingsScreen(
                viewModel = viewModel,
                isWidgetConfigFlow = isWidgetConfigFlow,
                onRequestPinWidget = ::requestPinMediaWidget,
                onFinishConfig = ::completeWidgetConfiguration,
                onOpenNotificationAccessSettings = ::openNotificationAccessSettings,
                onCycleSleepTimer = ::cycleSleepTimerFromApp,
                onOpenAudioOutput = ::openAudioOutputFromApp
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (::viewModel.isInitialized) {
            syncLiveSystemState()
        }
    }

    private fun cycleSleepTimerFromApp() {
        val store = SharedPreferencesStore(applicationContext)
        com.droid.mediawidget.service.SleepTimerManager.cyclePreset(applicationContext, store)
        val label = com.droid.mediawidget.service.SleepTimerManager.formatRemainingLabel(
            com.droid.mediawidget.service.SleepTimerManager.getRemainingMs(store)
        )
        viewModel.setSleepTimerLabel(label)
        MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
    }

    private fun openAudioOutputFromApp() {
        AndroidMediaSystemBridge.openAudioOutputSwitcher(this)
    }

    private fun syncLiveSystemState() {
        val granted = ActiveMediaSessionRegistry.isNotificationListenerEnabled(this)
        viewModel.setNotificationAccessEnabled(granted)
        if (granted) {
            ActiveMediaSessionRegistry.syncFromActiveSessions(applicationContext)
        }
        viewModel.setActiveSessionStates(ActiveMediaSessionRegistry.getActiveSessionStates())
        viewModel.setDiscoveredApps(
            com.droid.mediawidget.domain.InstalledMediaAppScanner.scan(applicationContext)
        )
        val store = SharedPreferencesStore(applicationContext)
        viewModel.setSleepTimerLabel(
            com.droid.mediawidget.service.SleepTimerManager.formatRemainingLabel(
                com.droid.mediawidget.service.SleepTimerManager.getRemainingMs(store)
            )
        )
        viewModel.refreshFromSystem()
        MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
    }

    private fun openNotificationAccessSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }.onFailure {
            Toast.makeText(
                this,
                "Open System Settings -> Notifications -> Notification Access -> Enable Media Pulse Widget",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun requestPinMediaWidget() {
        val appWidgetManager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, MediaControlWidgetProvider::class.java)
        if (appWidgetManager.isRequestPinAppWidgetSupported) {
            val pinned = appWidgetManager.requestPinAppWidget(provider, null, null)
            if (pinned) {
                Toast.makeText(
                    this,
                    "Pinning Media Pulse Widget to Home Screen...",
                    Toast.LENGTH_SHORT
                ).show()
                return
            }
        }
        MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
        Toast.makeText(
            this,
            "Widget updated! Long-press your Home Screen -> Widgets -> Media Pulse Widget to add.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun completeWidgetConfiguration() {
        MediaControlWidgetProvider.requestWidgetUpdate(applicationContext)
        if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            val resultValue = Intent().apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            setResult(Activity.RESULT_OK, resultValue)
        }
        finish()
    }
}
