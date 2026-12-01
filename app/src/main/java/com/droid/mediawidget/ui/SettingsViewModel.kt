package com.droid.mediawidget.ui

import com.droid.mediawidget.data.WidgetSettingsRepository
import com.droid.mediawidget.domain.MediaPlaybackController
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.CustomThemeColors
import com.droid.mediawidget.model.DeviceFormFactorProfile
import com.droid.mediawidget.model.DiscoveredMediaApp
import com.droid.mediawidget.model.MediaTrackState
import com.droid.mediawidget.model.WidgetElement
import com.droid.mediawidget.model.WidgetSettings
import com.droid.mediawidget.model.WidgetTheme
import com.droid.mediawidget.service.SessionDiagnosticSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SettingsUiState(
    val settings: WidgetSettings = WidgetSettings(),
    val mediaState: MediaTrackState = MediaTrackState(),
    val selectedPreviewProfile: DeviceFormFactorProfile = DeviceFormFactorProfile.PHONE_STANDARD,
    val isNotificationAccessEnabled: Boolean = false,
    val discoveredApps: List<DiscoveredMediaApp> = emptyList(),
    val activeSessionStates: Map<String, Boolean> = emptyMap(),
    val sleepTimerLabel: String? = null,
    val sessionDiagnostics: SessionDiagnosticSnapshot? = null
)

class SettingsViewModel(
    private val settingsRepository: WidgetSettingsRepository,
    private val playbackController: MediaPlaybackController,
    private val onWidgetRefreshRequested: () -> Unit = {},
    private val sessionDiagnosticsProvider: () -> SessionDiagnosticSnapshot? = { null }
) {
    private val _uiState = MutableStateFlow(
        SettingsUiState(
            settings = settingsRepository.settingsState.value,
            mediaState = playbackController.mediaState.value,
            selectedPreviewProfile = DeviceFormFactorProfile.PHONE_STANDARD
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    fun selectTheme(theme: WidgetTheme) {
        settingsRepository.setTheme(theme)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setSourceEnabled(source: AudioSource, enabled: Boolean) {
        settingsRepository.setSourceEnabled(source, enabled)
        syncState()
        onWidgetRefreshRequested()
    }

    fun moveWidgetElement(fromIndex: Int, toIndex: Int) {
        settingsRepository.moveElement(fromIndex, toIndex)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setWidgetElementOrder(order: List<WidgetElement>) {
        settingsRepository.setElementOrder(order)
        syncState()
        onWidgetRefreshRequested()
    }

    fun resetWidgetElementOrder() {
        settingsRepository.resetElementOrder()
        syncState()
        onWidgetRefreshRequested()
    }

    fun moveAudioSource(fromIndex: Int, toIndex: Int) {
        settingsRepository.moveSource(fromIndex, toIndex)
        syncState()
        onWidgetRefreshRequested()
    }

    fun resetAudioSourceOrder() {
        settingsRepository.resetSourceOrder()
        syncState()
        onWidgetRefreshRequested()
    }

    fun updateCustomColors(colors: CustomThemeColors) {
        settingsRepository.setCustomColors(colors)
        syncState()
        onWidgetRefreshRequested()
    }

    fun resetCustomColors() {
        settingsRepository.resetCustomColors()
        syncState()
        onWidgetRefreshRequested()
    }

    fun setWidgetElementVisible(element: WidgetElement, visible: Boolean) {
        settingsRepository.setElementVisible(element, visible)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setShowSettingsButton(show: Boolean) {
        settingsRepository.setShowSettingsButton(show)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setCornerRadiusDp(radiusDp: Int) {
        settingsRepository.setCornerRadiusDp(radiusDp)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setBackdropOpacityPercent(opacityPercent: Int) {
        settingsRepository.setBackdropOpacityPercent(opacityPercent)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setUseBlurredArtworkBackdrop(enabled: Boolean) {
        settingsRepository.setUseBlurredArtworkBackdrop(enabled)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setCustomAppEnabled(packageName: String, enabled: Boolean) {
        settingsRepository.setCustomAppEnabled(packageName, enabled)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setShowInstalledSourcesOnly(installedOnly: Boolean) {
        settingsRepository.setShowInstalledSourcesOnly(installedOnly)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setEnableShuffleButton(enabled: Boolean) {
        settingsRepository.setEnableShuffleButton(enabled)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setEnableLikeButton(enabled: Boolean) {
        settingsRepository.setEnableLikeButton(enabled)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setSkipIntervalOverrideSeconds(seconds: Int?) {
        settingsRepository.setSkipIntervalOverrideSeconds(seconds)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setSleepTimerLabel(label: String?) {
        _uiState.value = _uiState.value.copy(sleepTimerLabel = label)
    }

    fun setDiscoveredApps(apps: List<DiscoveredMediaApp>) {
        _uiState.value = _uiState.value.copy(discoveredApps = apps)
    }

    fun setActiveSessionStates(states: Map<String, Boolean>) {
        _uiState.value = _uiState.value.copy(activeSessionStates = states)
    }

    fun launchOrSwitchCustomApp(packageName: String, displayName: String) {
        playbackController.setActiveCustomApp(packageName, displayName)
        syncState()
        onWidgetRefreshRequested()
    }

    fun toggleVolumeSliderExpanded() {
        settingsRepository.toggleVolumeSliderExpanded()
        syncState()
        onWidgetRefreshRequested()
    }

    fun pageSourceRow(delta: Int) {
        val visibleCount = settingsRepository.settingsState.value.visibleSourcesOrder.size
        val maxPerRow = com.droid.mediawidget.widget.MediaControlWidgetProvider.MAX_SOURCES_PER_ROW
        val totalRows = (visibleCount + maxPerRow - 1) / maxPerRow
        settingsRepository.stepSourceRowPage(
            delta = delta,
            totalRows = totalRows,
            visibleRows = com.droid.mediawidget.widget.MediaControlWidgetProvider.MAX_VISIBLE_SOURCE_ROWS
        )
        syncState()
        onWidgetRefreshRequested()
    }

    fun selectPreviewFormFactor(profile: DeviceFormFactorProfile) {
        _uiState.value = _uiState.value.copy(selectedPreviewProfile = profile)
    }

    fun setNotificationAccessEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(isNotificationAccessEnabled = enabled)
    }

    fun togglePlayPause() {
        playbackController.togglePlayPause()
        syncState()
        onWidgetRefreshRequested()
    }

    fun skipNext() {
        playbackController.skipNext()
        syncState()
        onWidgetRefreshRequested()
    }

    fun skipPrevious() {
        playbackController.skipPrevious()
        syncState()
        onWidgetRefreshRequested()
    }

    fun rewind30Seconds() {
        playbackController.rewind30Seconds()
        syncState()
        onWidgetRefreshRequested()
    }

    fun fastForward30Seconds() {
        playbackController.fastForward30Seconds()
        syncState()
        onWidgetRefreshRequested()
    }

    fun toggleShuffle() {
        playbackController.toggleShuffle()
        syncState()
        onWidgetRefreshRequested()
    }

    fun toggleLike() {
        playbackController.toggleLike()
        syncState()
        onWidgetRefreshRequested()
    }

    fun adjustVolume(delta: Int) {
        playbackController.adjustVolume(delta)
        syncState()
        onWidgetRefreshRequested()
    }

    fun adjustVolumeSteps(deltaSteps: Int) {
        playbackController.adjustVolume(deltaSteps)
        syncState()
        onWidgetRefreshRequested()
    }

    fun toggleMute() {
        playbackController.toggleMute()
        syncState()
        onWidgetRefreshRequested()
    }

    fun launchOrSwitchSource(source: AudioSource) {
        playbackController.setActiveSource(source)
        syncState()
        onWidgetRefreshRequested()
    }

    fun setSessionDiagnostics(snapshot: SessionDiagnosticSnapshot?) {
        _uiState.value = _uiState.value.copy(sessionDiagnostics = snapshot)
    }

    fun refreshSessionDiagnostics() {
        _uiState.value = _uiState.value.copy(sessionDiagnostics = sessionDiagnosticsProvider())
    }

    fun refreshFromSystem() {
        settingsRepository.reloadFromStorage()
        playbackController.syncSystemAudioState()
        playbackController.reloadFromStorage()
        syncState()
        refreshSessionDiagnostics()
    }

    private fun syncState() {
        _uiState.value = _uiState.value.copy(
            settings = settingsRepository.settingsState.value,
            mediaState = playbackController.mediaState.value
        )
    }
}
