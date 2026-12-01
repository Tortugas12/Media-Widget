package com.droid.mediawidget.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.CustomThemeColors
import com.droid.mediawidget.model.WidgetElement
import com.droid.mediawidget.model.WidgetSettings
import com.droid.mediawidget.model.WidgetTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface PreferencesStore {
    fun getString(key: String, defaultValue: String): String
    fun putString(key: String, value: String)
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun getLong(key: String, defaultValue: Long): Long
    fun putLong(key: String, value: Long)
    fun getInt(key: String, defaultValue: Int): Int
    fun putInt(key: String, value: Int)
}

class InMemoryPreferencesStore : PreferencesStore {
    private val map = mutableMapOf<String, Any>()

    override fun getString(key: String, defaultValue: String): String =
        map[key] as? String ?: defaultValue

    override fun putString(key: String, value: String) {
        map[key] = value
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        map[key] as? Boolean ?: defaultValue

    override fun putBoolean(key: String, value: Boolean) {
        map[key] = value
    }

    override fun getLong(key: String, defaultValue: Long): Long =
        map[key] as? Long ?: defaultValue

    override fun putLong(key: String, value: Long) {
        map[key] = value
    }

    override fun getInt(key: String, defaultValue: Int): Int =
        map[key] as? Int ?: defaultValue

    override fun putInt(key: String, value: Int) {
        map[key] = value
    }
}

class SharedPreferencesStore(context: Context) : PreferencesStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getString(key: String, defaultValue: String): String =
        prefs.getString(key, defaultValue) ?: defaultValue

    override fun putString(key: String, value: String) {
        prefs.edit { putString(key, value) }
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit { putBoolean(key, value) }
    }

    override fun getLong(key: String, defaultValue: Long): Long =
        prefs.getLong(key, defaultValue)

    override fun putLong(key: String, value: Long) {
        prefs.edit { putLong(key, value) }
    }

    override fun getInt(key: String, defaultValue: Int): Int =
        prefs.getInt(key, defaultValue)

    override fun putInt(key: String, value: Int) {
        prefs.edit { putInt(key, value) }
    }

    companion object {
        const val PREFS_NAME = "media_pulse_widget_prefs"
    }
}

class WidgetSettingsRepository(
    private val store: PreferencesStore
) {
    private val _settingsState = MutableStateFlow(loadSettings())
    val settingsState: StateFlow<WidgetSettings> = _settingsState.asStateFlow()

    private fun loadSettings(): WidgetSettings {
        val themeId = store.getString(KEY_THEME, WidgetTheme.SYSTEM_DEFAULT.id)
        val theme = WidgetTheme.fromId(themeId)
        val enabledMap = AudioSource.entries.associateWith { source ->
            store.getBoolean(sourceKey(source), true)
        }
        val rawOrder = store.getString(KEY_ELEMENT_ORDER, "")
        val parsedOrder = if (rawOrder.isBlank()) {
            WidgetElement.DEFAULT_ORDER
        } else {
            WidgetElement.normalizeOrder(
                rawOrder.split(",").mapNotNull { WidgetElement.fromId(it.trim()) }
            )
        }
        val rawSourceOrder = store.getString(KEY_SOURCE_ORDER, "")
        val parsedSourceOrder = if (rawSourceOrder.isBlank()) {
            AudioSource.DEFAULT_ORDER
        } else {
            AudioSource.normalizeOrder(
                rawSourceOrder.split(",").mapNotNull { id ->
                    AudioSource.entries.firstOrNull { it.id == id.trim() && it != AudioSource.OTHER }
                }
            )
        }
        val defaults = CustomThemeColors()
        val customColors = CustomThemeColors(
            backgroundArgb = store.getInt(KEY_CUSTOM_BG_COLOR, defaults.backgroundArgb),
            accentArgb = store.getInt(KEY_CUSTOM_ACCENT_COLOR, defaults.accentArgb),
            buttonArgb = store.getInt(KEY_CUSTOM_BUTTON_COLOR, defaults.buttonArgb),
            textArgb = store.getInt(KEY_CUSTOM_TEXT_COLOR, defaults.textArgb)
        )
        val rawHidden = store.getString(KEY_HIDDEN_ELEMENTS, "")
        val parsedHidden = if (rawHidden.isBlank()) {
            emptySet()
        } else {
            rawHidden.split(",").mapNotNull { WidgetElement.fromId(it.trim()) }.toSet()
        }
        val rawCustomApps = store.getString(KEY_CUSTOM_APP_PACKAGES, "")
        val parsedCustomApps = if (rawCustomApps.isBlank()) {
            emptyList()
        } else {
            rawCustomApps.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        }
        return WidgetSettings(
            theme = theme,
            enabledSources = enabledMap,
            elementOrder = parsedOrder,
            sourceOrder = parsedSourceOrder,
            customColors = customColors,
            isVolumeSliderExpanded = store.getBoolean(KEY_VOLUME_SLIDER_EXPANDED, false),
            sourceRowPage = store.getInt(KEY_SOURCE_ROW_PAGE, 0).coerceAtLeast(0),
            hiddenElements = parsedHidden,
            showSettingsButton = store.getBoolean(KEY_SHOW_SETTINGS_BUTTON, true),
            cornerRadiusDp = store.getInt(KEY_CORNER_RADIUS_DP, WidgetSettings.DEFAULT_CORNER_RADIUS_DP)
                .coerceIn(WidgetSettings.MIN_CORNER_RADIUS_DP, WidgetSettings.MAX_CORNER_RADIUS_DP),
            backdropOpacityPercent = store.getInt(KEY_BACKDROP_OPACITY_PERCENT, WidgetSettings.DEFAULT_BACKDROP_OPACITY_PERCENT)
                .coerceIn(0, 100),
            useBlurredArtworkBackdrop = store.getBoolean(KEY_USE_BLURRED_ARTWORK_BACKDROP, false),
            customAppPackages = parsedCustomApps,
            showInstalledSourcesOnly = store.getBoolean(KEY_SHOW_INSTALLED_SOURCES_ONLY, false),
            enableShuffleButton = store.getBoolean(KEY_ENABLE_SHUFFLE_BUTTON, false),
            enableLikeButton = store.getBoolean(KEY_ENABLE_LIKE_BUTTON, false),
            skipIntervalOverrideSeconds = store.getInt(KEY_SKIP_INTERVAL_OVERRIDE, 0)
                .takeIf { it in WidgetSettings.SKIP_INTERVAL_OPTIONS }
        )
    }

    fun setTheme(theme: WidgetTheme) {
        store.putString(KEY_THEME, theme.id)
        _settingsState.value = _settingsState.value.copy(theme = theme)
    }

    fun setSourceEnabled(source: AudioSource, enabled: Boolean) {
        store.putBoolean(sourceKey(source), enabled)
        val updatedMap = _settingsState.value.enabledSources.toMutableMap().apply {
            this[source] = enabled
        }
        _settingsState.value = _settingsState.value.copy(enabledSources = updatedMap)
    }

    fun setElementOrder(order: List<WidgetElement>) {
        val normalized = WidgetElement.normalizeOrder(order)
        store.putString(KEY_ELEMENT_ORDER, normalized.joinToString(",") { it.id })
        _settingsState.value = _settingsState.value.copy(elementOrder = normalized)
    }

    fun moveElement(fromIndex: Int, toIndex: Int) {
        val current = _settingsState.value.normalizedElementOrder.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val item = current.removeAt(fromIndex)
        current.add(toIndex, item)
        setElementOrder(current)
    }

    fun resetElementOrder() {
        setElementOrder(WidgetElement.DEFAULT_ORDER)
    }

    fun setSourceOrder(order: List<AudioSource>) {
        val normalized = AudioSource.normalizeOrder(order)
        store.putString(KEY_SOURCE_ORDER, normalized.joinToString(",") { it.id })
        _settingsState.value = _settingsState.value.copy(sourceOrder = normalized)
    }

    fun moveSource(fromIndex: Int, toIndex: Int) {
        val current = _settingsState.value.normalizedSourceOrder.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val item = current.removeAt(fromIndex)
        current.add(toIndex, item)
        setSourceOrder(current)
    }

    fun resetSourceOrder() {
        setSourceOrder(AudioSource.DEFAULT_ORDER)
    }

    fun setCustomColors(colors: CustomThemeColors) {
        store.putInt(KEY_CUSTOM_BG_COLOR, colors.backgroundArgb)
        store.putInt(KEY_CUSTOM_ACCENT_COLOR, colors.accentArgb)
        store.putInt(KEY_CUSTOM_BUTTON_COLOR, colors.buttonArgb)
        store.putInt(KEY_CUSTOM_TEXT_COLOR, colors.textArgb)
        _settingsState.value = _settingsState.value.copy(customColors = colors)
    }

    fun resetCustomColors() {
        setCustomColors(CustomThemeColors())
    }

    fun setElementVisible(element: WidgetElement, visible: Boolean) {
        val updated = _settingsState.value.hiddenElements.toMutableSet()
        if (visible) {
            updated.remove(element)
        } else {
            val remainingAlwaysVisible = WidgetElement.entries.count {
                it != WidgetElement.VOLUME_SLIDER && it != element && it !in updated
            }
            if (remainingAlwaysVisible == 0) return
            updated.add(element)
        }
        store.putString(KEY_HIDDEN_ELEMENTS, updated.joinToString(",") { it.id })
        _settingsState.value = _settingsState.value.copy(hiddenElements = updated)
    }

    fun setShowSettingsButton(show: Boolean) {
        store.putBoolean(KEY_SHOW_SETTINGS_BUTTON, show)
        _settingsState.value = _settingsState.value.copy(showSettingsButton = show)
    }

    fun setCornerRadiusDp(radiusDp: Int) {
        val clamped = radiusDp.coerceIn(WidgetSettings.MIN_CORNER_RADIUS_DP, WidgetSettings.MAX_CORNER_RADIUS_DP)
        store.putInt(KEY_CORNER_RADIUS_DP, clamped)
        _settingsState.value = _settingsState.value.copy(cornerRadiusDp = clamped)
    }

    fun setBackdropOpacityPercent(opacityPercent: Int) {
        val clamped = opacityPercent.coerceIn(0, 100)
        store.putInt(KEY_BACKDROP_OPACITY_PERCENT, clamped)
        _settingsState.value = _settingsState.value.copy(backdropOpacityPercent = clamped)
    }

    fun setUseBlurredArtworkBackdrop(enabled: Boolean) {
        store.putBoolean(KEY_USE_BLURRED_ARTWORK_BACKDROP, enabled)
        _settingsState.value = _settingsState.value.copy(useBlurredArtworkBackdrop = enabled)
    }

    fun setCustomAppEnabled(packageName: String, enabled: Boolean) {
        val trimmed = packageName.trim()
        if (trimmed.isEmpty()) return
        val updated = _settingsState.value.customAppPackages.toMutableList()
        updated.removeAll { it.equals(trimmed, ignoreCase = true) }
        if (enabled) {
            updated.add(trimmed)
        }
        store.putString(KEY_CUSTOM_APP_PACKAGES, updated.joinToString(","))
        _settingsState.value = _settingsState.value.copy(customAppPackages = updated)
    }

    fun setShowInstalledSourcesOnly(installedOnly: Boolean) {
        store.putBoolean(KEY_SHOW_INSTALLED_SOURCES_ONLY, installedOnly)
        _settingsState.value = _settingsState.value.copy(showInstalledSourcesOnly = installedOnly)
    }

    fun setEnableShuffleButton(enabled: Boolean) {
        store.putBoolean(KEY_ENABLE_SHUFFLE_BUTTON, enabled)
        _settingsState.value = _settingsState.value.copy(enableShuffleButton = enabled)
    }

    fun setEnableLikeButton(enabled: Boolean) {
        store.putBoolean(KEY_ENABLE_LIKE_BUTTON, enabled)
        _settingsState.value = _settingsState.value.copy(enableLikeButton = enabled)
    }

    /** Pass `null` to use each source's default skip interval. */
    fun setSkipIntervalOverrideSeconds(seconds: Int?) {
        val valid = seconds?.takeIf { it in WidgetSettings.SKIP_INTERVAL_OPTIONS }
        store.putInt(KEY_SKIP_INTERVAL_OVERRIDE, valid ?: 0)
        _settingsState.value = _settingsState.value.copy(skipIntervalOverrideSeconds = valid)
    }

    fun setVolumeSliderExpanded(expanded: Boolean) {
        store.putBoolean(KEY_VOLUME_SLIDER_EXPANDED, expanded)
        _settingsState.value = _settingsState.value.copy(isVolumeSliderExpanded = expanded)
    }

    fun toggleVolumeSliderExpanded() {
        setVolumeSliderExpanded(!_settingsState.value.isVolumeSliderExpanded)
    }

    fun setSourceRowPage(page: Int) {
        val safePage = page.coerceAtLeast(0)
        store.putInt(KEY_SOURCE_ROW_PAGE, safePage)
        _settingsState.value = _settingsState.value.copy(sourceRowPage = safePage)
    }

    fun stepSourceRowPage(delta: Int, totalRows: Int, visibleRows: Int = 2) {
        val maxPage = (totalRows - visibleRows).coerceAtLeast(0)
        if (maxPage == 0) {
            setSourceRowPage(0)
            return
        }
        val current = _settingsState.value.sourceRowPage.coerceIn(0, maxPage)
        setSourceRowPage((current + delta).coerceIn(0, maxPage))
    }

    fun reloadFromStorage(): WidgetSettings {
        val loaded = loadSettings()
        _settingsState.value = loaded
        return loaded
    }

    private fun sourceKey(source: AudioSource): String = "source_enabled_${source.id}"

    companion object {
        private const val KEY_THEME = "widget_theme_id"
        private const val KEY_ELEMENT_ORDER = "widget_element_order"
        private const val KEY_SOURCE_ORDER = "widget_source_order"
        private const val KEY_CUSTOM_BG_COLOR = "custom_theme_bg_color"
        private const val KEY_CUSTOM_ACCENT_COLOR = "custom_theme_accent_color"
        private const val KEY_CUSTOM_BUTTON_COLOR = "custom_theme_button_color"
        private const val KEY_CUSTOM_TEXT_COLOR = "custom_theme_text_color"
        private const val KEY_VOLUME_SLIDER_EXPANDED = "volume_slider_expanded"
        private const val KEY_SOURCE_ROW_PAGE = "source_row_page"
        private const val KEY_HIDDEN_ELEMENTS = "widget_hidden_elements"
        private const val KEY_SHOW_SETTINGS_BUTTON = "widget_show_settings_button"
        private const val KEY_CORNER_RADIUS_DP = "widget_corner_radius_dp"
        private const val KEY_BACKDROP_OPACITY_PERCENT = "widget_backdrop_opacity_percent"
        private const val KEY_USE_BLURRED_ARTWORK_BACKDROP = "widget_use_blurred_artwork_backdrop"
        private const val KEY_CUSTOM_APP_PACKAGES = "widget_custom_app_packages"
        private const val KEY_SHOW_INSTALLED_SOURCES_ONLY = "widget_show_installed_sources_only"
        private const val KEY_ENABLE_SHUFFLE_BUTTON = "widget_enable_shuffle_button"
        private const val KEY_ENABLE_LIKE_BUTTON = "widget_enable_like_button"
        /** Shared with [com.droid.mediawidget.domain.MediaPlaybackController]; 0 = source default. */
        const val KEY_SKIP_INTERVAL_OVERRIDE = "widget_skip_interval_override_seconds"
    }
}
