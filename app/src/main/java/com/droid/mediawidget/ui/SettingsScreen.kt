package com.droid.mediawidget.ui

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.CustomThemeColors
import com.droid.mediawidget.model.DeviceFormFactorProfile
import com.droid.mediawidget.model.MediaTrackState
import com.droid.mediawidget.model.WidgetSettings
import com.droid.mediawidget.model.WidgetTheme
import com.droid.mediawidget.service.SystemVolumeObserver

enum class SettingsCategory(val id: String, val label: String) {
    APPEARANCE("appearance", "Appearance"),
    SOURCES("sources", "Sources"),
    LAYOUT("layout", "Layout"),
    DIAGNOSTICS("diagnostics", "Diagnostics")
}

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    isWidgetConfigFlow: Boolean = false,
    onRequestPinWidget: () -> Unit = {},
    onOpenNotificationAccessSettings: () -> Unit = {},
    onFinishConfig: () -> Unit = {},
    onCycleSleepTimer: () -> Unit = {},
    onOpenAudioOutput: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val liveSystemVolume by SystemVolumeObserver.liveVolumeState.collectAsState()

    // Whenever system volume changes externally (via physical buttons or System UI), sync immediately
    LaunchedEffect(liveSystemVolume) {
        if (liveSystemVolume >= 0) {
            viewModel.refreshFromSystem()
        }
    }

    SettingsContent(
        uiState = uiState,
        isWidgetConfigFlow = isWidgetConfigFlow,
        onRequestPinWidget = onRequestPinWidget,
        onOpenNotificationAccessSettings = onOpenNotificationAccessSettings,
        onFinishConfig = onFinishConfig,
        onSelectProfile = viewModel::selectPreviewFormFactor,
        onPlayPause = viewModel::togglePlayPause,
        onPrevious = viewModel::skipPrevious,
        onNext = viewModel::skipNext,
        onRewind30 = viewModel::rewind30Seconds,
        onFastForward30 = viewModel::fastForward30Seconds,
        onToggleShuffle = viewModel::toggleShuffle,
        onToggleLike = viewModel::toggleLike,
        onVolumeChangeSteps = viewModel::adjustVolumeSteps,
        onToggleMute = viewModel::toggleMute,
        onToggleVolumeSliderExpanded = viewModel::toggleVolumeSliderExpanded,
        onCycleSleepTimer = onCycleSleepTimer,
        onOpenAudioOutput = onOpenAudioOutput,
        onPageSourceRow = viewModel::pageSourceRow,
        onLaunchSource = viewModel::launchOrSwitchSource,
        onLaunchCustomApp = viewModel::launchOrSwitchCustomApp,
        onSelectTheme = viewModel::selectTheme,
        onToggleSource = viewModel::setSourceEnabled,
        onToggleInstalledOnly = viewModel::setShowInstalledSourcesOnly,
        onToggleCustomApp = viewModel::setCustomAppEnabled,
        onMoveElement = viewModel::moveWidgetElement,
        onResetElementOrder = viewModel::resetWidgetElementOrder,
        onMoveSource = viewModel::moveAudioSource,
        onResetSourceOrder = viewModel::resetAudioSourceOrder,
        onUpdateCustomColors = viewModel::updateCustomColors,
        onResetCustomColors = viewModel::resetCustomColors,
        onToggleElementVisible = viewModel::setWidgetElementVisible,
        onToggleShowSettingsButton = viewModel::setShowSettingsButton,
        onSelectSkipIntervalOverride = viewModel::setSkipIntervalOverrideSeconds,
        onToggleEnableShuffleButton = viewModel::setEnableShuffleButton,
        onToggleEnableLikeButton = viewModel::setEnableLikeButton,
        onCornerRadiusChange = viewModel::setCornerRadiusDp,
        onBackdropOpacityChange = viewModel::setBackdropOpacityPercent,
        onBlurredArtworkBackdropChange = viewModel::setUseBlurredArtworkBackdrop,
        onRefreshDiagnostics = viewModel::refreshSessionDiagnostics
    )
}

@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    isWidgetConfigFlow: Boolean = false,
    onRequestPinWidget: () -> Unit = {},
    onOpenNotificationAccessSettings: () -> Unit = {},
    onFinishConfig: () -> Unit = {},
    onSelectProfile: (DeviceFormFactorProfile) -> Unit = {},
    onPlayPause: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onRewind30: () -> Unit = {},
    onFastForward30: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onToggleLike: () -> Unit = {},
    onVolumeChangeSteps: (Int) -> Unit = {},
    onToggleMute: () -> Unit = {},
    onToggleVolumeSliderExpanded: () -> Unit = {},
    onCycleSleepTimer: () -> Unit = {},
    onOpenAudioOutput: () -> Unit = {},
    onPageSourceRow: (Int) -> Unit = {},
    onLaunchSource: (AudioSource) -> Unit = {},
    onLaunchCustomApp: (String, String) -> Unit = { _, _ -> },
    onSelectTheme: (WidgetTheme) -> Unit = {},
    onToggleSource: (AudioSource, Boolean) -> Unit = { _, _ -> },
    onToggleInstalledOnly: (Boolean) -> Unit = {},
    onToggleCustomApp: (String, Boolean) -> Unit = { _, _ -> },
    onMoveElement: (Int, Int) -> Unit = { _, _ -> },
    onResetElementOrder: () -> Unit = {},
    onMoveSource: (Int, Int) -> Unit = { _, _ -> },
    onResetSourceOrder: () -> Unit = {},
    onUpdateCustomColors: (CustomThemeColors) -> Unit = {},
    onResetCustomColors: () -> Unit = {},
    onToggleElementVisible: (com.droid.mediawidget.model.WidgetElement, Boolean) -> Unit = { _, _ -> },
    onToggleShowSettingsButton: (Boolean) -> Unit = {},
    onSelectSkipIntervalOverride: (Int?) -> Unit = {},
    onToggleEnableShuffleButton: (Boolean) -> Unit = {},
    onToggleEnableLikeButton: (Boolean) -> Unit = {},
    onCornerRadiusChange: (Int) -> Unit = {},
    onBackdropOpacityChange: (Int) -> Unit = {},
    onBlurredArtworkBackdropChange: (Boolean) -> Unit = {},
    onRefreshDiagnostics: () -> Unit = {}
) {
    val settings = uiState.settings
    val mediaState = uiState.mediaState
    val palette = resolveAppPalette(settings.theme, settings.customColors)
    val isSystemDark = isSystemInDarkTheme()
    var selectedCategory by rememberSaveable { mutableStateOf(SettingsCategory.APPEARANCE) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.backgroundBrush)
    ) {
        if (settings.theme == WidgetTheme.LIQUID_GLASS) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x4838BDF8), Color.Transparent),
                        center = Offset(size.width * 0.2f, size.height * 0.15f),
                        radius = size.minDimension * 0.55f
                    ),
                    center = Offset(size.width * 0.2f, size.height * 0.15f),
                    radius = size.minDimension * 0.55f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x40F472B6), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.75f),
                        radius = size.minDimension * 0.6f
                    ),
                    center = Offset(size.width * 0.85f, size.height * 0.75f),
                    radius = size.minDimension * 0.6f
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            val isWideScreen = maxWidth >= 680.dp

            if (isWideScreen) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        SettingsHeaderBar(
                            palette = palette,
                            isWideScreen = true,
                            isWidgetConfigFlow = isWidgetConfigFlow,
                            onRequestPinWidget = onRequestPinWidget,
                            onFinishConfig = onFinishConfig
                        )
                        ReadOnlyNotificationAccessCard(
                            isEnabled = uiState.isNotificationAccessEnabled,
                            palette = palette,
                            onOpenSettings = onOpenNotificationAccessSettings
                        )
                        LiveWidgetPreviewSection(
                            settings = settings,
                            mediaState = mediaState,
                            selectedProfile = uiState.selectedPreviewProfile,
                            isSystemDark = isSystemDark,
                            palette = palette,
                            activeSessionStates = uiState.activeSessionStates,
                            sleepTimerLabel = uiState.sleepTimerLabel,
                            onSelectProfile = onSelectProfile,
                            onPlayPause = onPlayPause,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            onRewind30 = onRewind30,
                            onFastForward30 = onFastForward30,
                            onToggleShuffle = onToggleShuffle,
                            onToggleLike = onToggleLike,
                            onVolumeChangeSteps = onVolumeChangeSteps,
                            onToggleMute = onToggleMute,
                            onToggleVolumeSliderExpanded = onToggleVolumeSliderExpanded,
                            onCycleSleepTimer = onCycleSleepTimer,
                            onOpenAudioOutput = onOpenAudioOutput,
                            onPageSourceRow = onPageSourceRow,
                            onLaunchSource = onLaunchSource,
                            onLaunchCustomApp = onLaunchCustomApp,
                            onMoveElement = onMoveElement,
                            onResetElementOrder = onResetElementOrder
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SettingsCategoryPanel(
                            selectedCategory = selectedCategory,
                            onSelectCategory = { selectedCategory = it },
                            uiState = uiState,
                            palette = palette,
                            onSelectTheme = onSelectTheme,
                            onUpdateCustomColors = onUpdateCustomColors,
                            onResetCustomColors = onResetCustomColors,
                            onCornerRadiusChange = onCornerRadiusChange,
                            onBackdropOpacityChange = onBackdropOpacityChange,
                            onBlurredArtworkBackdropChange = onBlurredArtworkBackdropChange,
                            onToggleElementVisible = onToggleElementVisible,
                            onToggleShowSettingsButton = onToggleShowSettingsButton,
                            onSelectSkipIntervalOverride = onSelectSkipIntervalOverride,
                            onToggleEnableShuffleButton = onToggleEnableShuffleButton,
                            onToggleEnableLikeButton = onToggleEnableLikeButton,
                            onToggleSource = onToggleSource,
                            onMoveSource = onMoveSource,
                            onResetSourceOrder = onResetSourceOrder,
                            onToggleInstalledOnly = onToggleInstalledOnly,
                            onToggleCustomApp = onToggleCustomApp,
                            onRefreshDiagnostics = onRefreshDiagnostics,
                            onOpenNotificationAccessSettings = onOpenNotificationAccessSettings
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    SettingsHeaderBar(
                        palette = palette,
                        isWideScreen = false,
                        isWidgetConfigFlow = isWidgetConfigFlow,
                        onRequestPinWidget = onRequestPinWidget,
                        onFinishConfig = onFinishConfig
                    )
                    ReadOnlyNotificationAccessCard(
                        isEnabled = uiState.isNotificationAccessEnabled,
                        palette = palette,
                        onOpenSettings = onOpenNotificationAccessSettings
                    )
                    LiveWidgetPreviewSection(
                        settings = settings,
                        mediaState = mediaState,
                        selectedProfile = uiState.selectedPreviewProfile,
                        isSystemDark = isSystemDark,
                        palette = palette,
                        activeSessionStates = uiState.activeSessionStates,
                        sleepTimerLabel = uiState.sleepTimerLabel,
                        onSelectProfile = onSelectProfile,
                        onPlayPause = onPlayPause,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onRewind30 = onRewind30,
                        onFastForward30 = onFastForward30,
                        onToggleShuffle = onToggleShuffle,
                        onToggleLike = onToggleLike,
                        onVolumeChangeSteps = onVolumeChangeSteps,
                        onToggleMute = onToggleMute,
                        onToggleVolumeSliderExpanded = onToggleVolumeSliderExpanded,
                        onCycleSleepTimer = onCycleSleepTimer,
                        onOpenAudioOutput = onOpenAudioOutput,
                        onPageSourceRow = onPageSourceRow,
                        onLaunchSource = onLaunchSource,
                        onLaunchCustomApp = onLaunchCustomApp,
                        onMoveElement = onMoveElement,
                        onResetElementOrder = onResetElementOrder
                    )
                    SettingsCategoryPanel(
                        selectedCategory = selectedCategory,
                        onSelectCategory = { selectedCategory = it },
                        uiState = uiState,
                        palette = palette,
                        onSelectTheme = onSelectTheme,
                        onUpdateCustomColors = onUpdateCustomColors,
                        onResetCustomColors = onResetCustomColors,
                        onCornerRadiusChange = onCornerRadiusChange,
                        onBackdropOpacityChange = onBackdropOpacityChange,
                        onBlurredArtworkBackdropChange = onBlurredArtworkBackdropChange,
                        onToggleElementVisible = onToggleElementVisible,
                        onToggleShowSettingsButton = onToggleShowSettingsButton,
                        onSelectSkipIntervalOverride = onSelectSkipIntervalOverride,
                        onToggleEnableShuffleButton = onToggleEnableShuffleButton,
                        onToggleEnableLikeButton = onToggleEnableLikeButton,
                        onToggleSource = onToggleSource,
                        onMoveSource = onMoveSource,
                        onResetSourceOrder = onResetSourceOrder,
                        onToggleInstalledOnly = onToggleInstalledOnly,
                        onToggleCustomApp = onToggleCustomApp,
                        onRefreshDiagnostics = onRefreshDiagnostics,
                        onOpenNotificationAccessSettings = onOpenNotificationAccessSettings
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryPanel(
    selectedCategory: SettingsCategory,
    onSelectCategory: (SettingsCategory) -> Unit,
    uiState: SettingsUiState,
    palette: AppSurfacePalette,
    onSelectTheme: (WidgetTheme) -> Unit,
    onUpdateCustomColors: (CustomThemeColors) -> Unit,
    onResetCustomColors: () -> Unit,
    onCornerRadiusChange: (Int) -> Unit,
    onBackdropOpacityChange: (Int) -> Unit,
    onBlurredArtworkBackdropChange: (Boolean) -> Unit,
    onToggleElementVisible: (com.droid.mediawidget.model.WidgetElement, Boolean) -> Unit,
    onToggleShowSettingsButton: (Boolean) -> Unit,
    onSelectSkipIntervalOverride: (Int?) -> Unit,
    onToggleEnableShuffleButton: (Boolean) -> Unit,
    onToggleEnableLikeButton: (Boolean) -> Unit,
    onToggleSource: (AudioSource, Boolean) -> Unit,
    onMoveSource: (Int, Int) -> Unit,
    onResetSourceOrder: () -> Unit,
    onToggleInstalledOnly: (Boolean) -> Unit,
    onToggleCustomApp: (String, Boolean) -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onOpenNotificationAccessSettings: () -> Unit
) {
    val settings = uiState.settings
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, palette.cardBorder, RoundedCornerShape(18.dp))
            .testTag("settings_category_bar"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = palette.cardBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SettingsCategory.entries.forEach { category ->
                val isSelected = category == selectedCategory
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectCategory(category) }
                        .testTag("settings_tab_${category.id}"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) palette.accentColor.copy(alpha = 0.24f) else Color.Transparent,
                    border = if (isSelected) {
                        BorderStroke(1.2.dp, palette.accentColor)
                    } else {
                        BorderStroke(1.dp, Color.Transparent)
                    }
                ) {
                    Text(
                        text = category.label,
                        color = if (isSelected) palette.primaryText else palette.secondaryText,
                        fontSize = 11.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }

    when (selectedCategory) {
        SettingsCategory.APPEARANCE -> {
            ThemeSelectionCard(
                selectedTheme = settings.theme,
                customColors = settings.customColors,
                cornerRadiusDp = settings.cornerRadiusDp,
                backdropOpacityPercent = settings.backdropOpacityPercent,
                useBlurredArtworkBackdrop = settings.useBlurredArtworkBackdrop,
                palette = palette,
                onSelectTheme = onSelectTheme,
                onUpdateCustomColors = onUpdateCustomColors,
                onResetCustomColors = onResetCustomColors,
                onCornerRadiusChange = onCornerRadiusChange,
                onBackdropOpacityChange = onBackdropOpacityChange,
                onBlurredArtworkBackdropChange = onBlurredArtworkBackdropChange
            )
        }
        SettingsCategory.SOURCES -> {
            AudioSourcesToggleCard(
                settings = settings,
                discoveredApps = uiState.discoveredApps,
                activeSessionStates = uiState.activeSessionStates,
                palette = palette,
                onToggleSource = onToggleSource,
                onMoveSource = onMoveSource,
                onResetSourceOrder = onResetSourceOrder,
                onToggleInstalledOnly = onToggleInstalledOnly,
                onToggleCustomApp = onToggleCustomApp
            )
        }
        SettingsCategory.LAYOUT -> {
            LayoutAndControlsCard(
                settings = settings,
                palette = palette,
                onToggleElementVisible = onToggleElementVisible,
                onToggleShowSettingsButton = onToggleShowSettingsButton,
                onSelectSkipIntervalOverride = onSelectSkipIntervalOverride,
                onToggleEnableShuffleButton = onToggleEnableShuffleButton,
                onToggleEnableLikeButton = onToggleEnableLikeButton
            )
        }
        SettingsCategory.DIAGNOSTICS -> {
            ActiveSessionInspectorCard(
                diagnostics = uiState.sessionDiagnostics,
                isNotificationAccessEnabled = uiState.isNotificationAccessEnabled,
                palette = palette,
                onRefreshDiagnostics = onRefreshDiagnostics,
                onOpenNotificationAccessSettings = onOpenNotificationAccessSettings
            )
        }
    }
}

@Composable
private fun ReadOnlyNotificationAccessCard(
    isEnabled: Boolean,
    palette: AppSurfacePalette,
    onOpenSettings: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.2.dp, palette.cardBorder, RoundedCornerShape(20.dp))
            .testTag("card_read_only_notification_access"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = palette.cardBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "READ-ONLY LIVE METADATA ACCESS",
                        color = palette.accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isEnabled) Color(0xFF10B981).copy(alpha = 0.2f) else Color(0xFF6B7280).copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = if (isEnabled) "Active" else "Optional",
                            color = if (isEnabled) Color(0xFF10B981) else palette.secondaryText,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (isEnabled) {
                        "Reading live track titles, artists, albums, and cover art directly from active media sessions (Spotify, Libby, Audible, and other active audio apps). Controls remain safe read-only standard keys."
                    } else {
                        "Optional read-only access to display real-time title, artist, album, and artwork from active apps. No controls or notifications are modified."
                    },
                    color = palette.secondaryText,
                    fontSize = 12.sp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(
                onClick = onOpenSettings,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isEnabled) palette.pillBackground else palette.accentColor
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("btn_toggle_notification_access")
            ) {
                Text(
                    text = if (isEnabled) "Configure" else "Enable",
                    color = if (isEnabled) palette.primaryText else Color.Black,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun SettingsHeaderBar(
    palette: AppSurfacePalette,
    isWideScreen: Boolean,
    isWidgetConfigFlow: Boolean,
    onRequestPinWidget: () -> Unit,
    onFinishConfig: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.2.dp, palette.cardBorder, RoundedCornerShape(22.dp)),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = palette.cardBackground)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "MEDIA PULSE • WIDGET SETTINGS",
                    color = palette.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Widget Appearance & Audio Sources",
                    color = palette.primaryText,
                    fontSize = if (isWideScreen) 20.sp else 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            if (isWidgetConfigFlow) {
                Button(
                    onClick = onFinishConfig,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accentColor),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("btn_save_widget_config")
                ) {
                    Text(
                        text = "Apply to Widget",
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            } else {
                Button(
                    onClick = onRequestPinWidget,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.pillBackground),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("btn_pin_widget")
                ) {
                    Text(
                        text = "Pin Widget",
                        color = palette.primaryText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Preview(name = "Light Mode - Default Theme", showBackground = true)
@Preview(name = "Dark Mode", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun SettingsScreenPreview() {
    SettingsContent(
        uiState = SettingsUiState(
            settings = WidgetSettings(theme = WidgetTheme.SYSTEM_DEFAULT),
            mediaState = MediaTrackState(
                title = "Starboy (feat. Daft Punk)",
                artist = "The Weeknd",
                album = "Starboy",
                isPlaying = true,
                positionMs = 74000L,
                durationMs = 230000L,
                activeSource = AudioSource.SPOTIFY
            ),
            isNotificationAccessEnabled = true
        )
    )
}

@Preview(name = "Frosted Glass Theme", showBackground = true)
@Composable
fun SettingsScreenFrostedGlassPreview() {
    SettingsContent(
        uiState = SettingsUiState(
            settings = WidgetSettings(theme = WidgetTheme.LIQUID_GLASS),
            mediaState = MediaTrackState(
                title = "Atomic Habits",
                artist = "James Clear",
                album = "Audiobook",
                isPlaying = true,
                positionMs = 124000L,
                durationMs = 900000L,
                activeSource = AudioSource.AUDIBLE
            ),
            isNotificationAccessEnabled = true
        )
    )
}
