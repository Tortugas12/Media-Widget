package com.droid.mediawidget.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droid.mediawidget.model.CustomThemeColors
import com.droid.mediawidget.model.CustomThemePreset
import com.droid.mediawidget.model.WidgetSettings
import com.droid.mediawidget.model.WidgetTheme
import kotlin.math.roundToInt

@Composable
internal fun ThemeSelectionCard(
    selectedTheme: WidgetTheme,
    customColors: CustomThemeColors = CustomThemeColors(),
    cornerRadiusDp: Int = WidgetSettings.DEFAULT_CORNER_RADIUS_DP,
    backdropOpacityPercent: Int = WidgetSettings.DEFAULT_BACKDROP_OPACITY_PERCENT,
    useBlurredArtworkBackdrop: Boolean = false,
    palette: AppSurfacePalette,
    onSelectTheme: (WidgetTheme) -> Unit,
    onUpdateCustomColors: (CustomThemeColors) -> Unit = {},
    onResetCustomColors: () -> Unit = {},
    onCornerRadiusChange: (Int) -> Unit = {},
    onBackdropOpacityChange: (Int) -> Unit = {},
    onBlurredArtworkBackdropChange: (Boolean) -> Unit = {}
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.2.dp, palette.cardBorder, RoundedCornerShape(24.dp)),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = palette.cardBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "WIDGET VISUAL THEME",
                color = palette.accentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp
            )
            Text(
                text = "Select the material finish, backdrop style, and corner geometry for your Home Screen Media Widget.",
                color = palette.secondaryText,
                fontSize = 12.5.sp
            )

            WidgetTheme.entries.forEach { theme ->
                val isSelected = theme == selectedTheme
                val swatchBrush = when (theme) {
                    WidgetTheme.SYSTEM_DEFAULT -> Brush.linearGradient(
                        listOf(palette.accentColor, palette.secondaryText, palette.primaryText)
                    )
                    WidgetTheme.DYNAMIC -> Brush.linearGradient(
                        listOf(Color(0xFF1DB954), Color(0xFFC2185B), Color(0xFFFF9100), Color(0xFF3B82F6))
                    )
                    WidgetTheme.ALBUM_ART -> Brush.linearGradient(
                        listOf(Color(0xFFEC4899), Color(0xFF8B5CF6), Color(0xFF06B6D4))
                    )
                    WidgetTheme.GREYSCALE -> Brush.linearGradient(
                        listOf(Color(0xFF141416), Color(0xFF52525B), Color(0xFFE4E4E7))
                    )
                    WidgetTheme.LIQUID_GLASS -> Brush.linearGradient(
                        listOf(Color(0xCC38BDF8), Color(0x99818CF8), Color(0xCCF472B6))
                    )
                    WidgetTheme.CUSTOM -> Brush.linearGradient(
                        listOf(
                            Color(customColors.backgroundArgb),
                            Color(customColors.accentArgb),
                            Color(customColors.buttonArgb),
                            Color(customColors.textArgb)
                        )
                    )
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSelectTheme(theme) }
                        .testTag("theme_option_${theme.id}"),
                    shape = RoundedCornerShape(18.dp),
                    color = if (isSelected) palette.accentColor.copy(alpha = 0.16f) else palette.pillBackground,
                    border = BorderStroke(
                        width = if (isSelected) 1.8.dp else 1.dp,
                        color = if (isSelected) palette.accentColor else Color.White.copy(alpha = 0.16f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(swatchBrush)
                                .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        )

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = theme.title,
                                    color = palette.primaryText,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (isSelected) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = palette.accentColor.copy(alpha = 0.25f)
                                    ) {
                                        Text(
                                            text = "ACTIVE",
                                            color = palette.primaryText,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = theme.subtitle,
                                color = palette.secondaryText,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = selectedTheme == WidgetTheme.CUSTOM,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                CustomColorStudio(
                    customColors = customColors,
                    palette = palette,
                    onUpdateCustomColors = onUpdateCustomColors,
                    onResetCustomColors = onResetCustomColors
                )
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            // Global Backdrop & Shape Controls
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Blurred Album Art Backdrop",
                            color = palette.primaryText,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Uses a softly blurred, darkened cover art background when artwork is available.",
                            color = palette.secondaryText,
                            fontSize = 11.5.sp
                        )
                    }
                    Switch(
                        checked = useBlurredArtworkBackdrop,
                        onCheckedChange = onBlurredArtworkBackdropChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = palette.accentColor
                        ),
                        modifier = Modifier.testTag("toggle_blurred_artwork_backdrop")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Corners: ${cornerRadiusDp}dp",
                        color = palette.primaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(106.dp)
                    )
                    Slider(
                        value = cornerRadiusDp.toFloat(),
                        onValueChange = { onCornerRadiusChange(it.roundToInt()) },
                        valueRange = WidgetSettings.MIN_CORNER_RADIUS_DP.toFloat()..WidgetSettings.MAX_CORNER_RADIUS_DP.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accentColor,
                            activeTrackColor = palette.accentColor
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("slider_corner_radius")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Opacity: $backdropOpacityPercent%",
                        color = palette.primaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(106.dp)
                    )
                    Slider(
                        value = backdropOpacityPercent.toFloat(),
                        onValueChange = { onBackdropOpacityChange(it.roundToInt()) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accentColor,
                            activeTrackColor = palette.accentColor
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("slider_backdrop_opacity")
                    )
                }
            }
        }
    }
}

private enum class CustomColorRole(val label: String) {
    BACKGROUND("Background"),
    ACCENT("Accents"),
    BUTTON("Buttons"),
    TEXT("Text")
}

private val CURATED_COLOR_SWATCHES = listOf(
    0xFF0F172A.toInt(),
    0xFF131C31.toInt(),
    0xFF1E293B.toInt(),
    0xFF311042.toInt(),
    0xFF064E3B.toInt(),
    0xFF38BDF8.toInt(),
    0xFF1DB954.toInt(),
    0xFFF43F5E.toInt(),
    0xFFF59E0B.toInt(),
    0xFFA855F7.toInt(),
    0xFFFFFFFF.toInt(),
    0xFF090D16.toInt()
)

@Composable
private fun CustomColorStudio(
    customColors: CustomThemeColors,
    palette: AppSurfacePalette,
    onUpdateCustomColors: (CustomThemeColors) -> Unit,
    onResetCustomColors: () -> Unit
) {
    var selectedRole by remember { mutableStateOf(CustomColorRole.BACKGROUND) }
    val activeArgb = when (selectedRole) {
        CustomColorRole.BACKGROUND -> customColors.backgroundArgb
        CustomColorRole.ACCENT -> customColors.accentArgb
        CustomColorRole.BUTTON -> customColors.buttonArgb
        CustomColorRole.TEXT -> customColors.textArgb
    }
    fun applyColor(newArgb: Int) {
        val updated = when (selectedRole) {
            CustomColorRole.BACKGROUND -> customColors.copy(backgroundArgb = newArgb)
            CustomColorRole.ACCENT -> customColors.copy(accentArgb = newArgb)
            CustomColorRole.BUTTON -> customColors.copy(buttonArgb = newArgb)
            CustomColorRole.TEXT -> customColors.copy(textArgb = newArgb)
        }
        onUpdateCustomColors(updated)
    }

    val alphaByte = (activeArgb ushr 24) and 0xFF
    val transparencyPercent = (((255 - alphaByte) * 100f) / 255f).let { kotlin.math.round(it).toInt() }.coerceIn(0, 100)
    fun withAlpha(rgb: Int, alpha: Int = alphaByte): Int = ((alpha.coerceIn(0, 255)) shl 24) or (rgb and 0xFFFFFF)

    val red = (activeArgb shr 16) and 0xFF
    val green = (activeArgb shr 8) and 0xFF
    val blue = activeArgb and 0xFF
    val hexString = remember(activeArgb) {
        String.format("#%06X", activeArgb and 0xFFFFFF)
    }
    var hexInput by remember(selectedRole, hexString) { mutableStateOf(hexString) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.pillBackground)
            .border(1.dp, palette.accentColor.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
            .padding(14.dp)
            .testTag("custom_color_studio"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CUSTOM COLOR STUDIO",
                color = palette.accentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp
            )
            Text(
                text = "Reset",
                color = palette.accentColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onResetCustomColors() }
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .testTag("btn_reset_custom_colors")
            )
        }

        // Curated Preset Palettes (2x3 grid so all presets are visible without nested scrolling)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CustomThemePreset.entries.chunked(3).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowPresets.forEach { preset ->
                        val isMatch = customColors == preset.colors
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onUpdateCustomColors(preset.colors) }
                                .testTag("custom_preset_${preset.id}"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isMatch) palette.accentColor.copy(alpha = 0.25f) else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (isMatch) palette.accentColor else Color.White.copy(alpha = 0.22f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    Color(preset.colors.backgroundArgb),
                                                    Color(preset.colors.accentArgb)
                                                )
                                            )
                                        )
                                        .border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = preset.label,
                                    color = palette.primaryText,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CustomColorRole.entries.forEach { role ->
                val isRoleSelected = role == selectedRole
                val roleColor = when (role) {
                    CustomColorRole.BACKGROUND -> Color(customColors.backgroundArgb)
                    CustomColorRole.ACCENT -> Color(customColors.accentArgb)
                    CustomColorRole.BUTTON -> Color(customColors.buttonArgb)
                    CustomColorRole.TEXT -> Color(customColors.textArgb)
                }
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { selectedRole = role }
                        .testTag("custom_role_${role.name.lowercase()}"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isRoleSelected) palette.accentColor.copy(alpha = 0.22f) else Color.Transparent,
                    border = BorderStroke(
                        1.dp,
                        if (isRoleSelected) palette.accentColor else Color.White.copy(alpha = 0.18f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(roleColor)
                                .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                        )
                        Text(
                            text = role.label,
                            color = palette.primaryText,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CURATED_COLOR_SWATCHES.chunked(6).forEachIndexed { rowIdx, rowColors ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowColors.forEachIndexed { colIdx, swatchArgb ->
                        val swatchIndex = rowIdx * 6 + colIdx
                        val isSwatchSelected = (swatchArgb and 0xFFFFFF) == (activeArgb and 0xFFFFFF)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(swatchArgb))
                                .border(
                                    width = if (isSwatchSelected) 2.2.dp else 1.dp,
                                    color = if (isSwatchSelected) palette.accentColor else Color.White.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { applyColor(withAlpha(swatchArgb)) }
                                .testTag("custom_color_swatch_${selectedRole.name.lowercase()}_$swatchIndex")
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            RgbChannelSlider("R", red, Color(0xFFEF4444), palette.primaryText) { newR ->
                applyColor(withAlpha((newR shl 16) or (green shl 8) or blue))
            }
            RgbChannelSlider("G", green, Color(0xFF22C55E), palette.primaryText) { newG ->
                applyColor(withAlpha((red shl 16) or (newG shl 8) or blue))
            }
            RgbChannelSlider("B", blue, Color(0xFF3B82F6), palette.primaryText) { newB ->
                applyColor(withAlpha((red shl 16) or (green shl 8) or newB))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Transparency: $transparencyPercent%",
                    color = palette.primaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(116.dp)
                )
                Slider(
                    value = transparencyPercent.toFloat(),
                    onValueChange = { pct ->
                        val clampedPct = kotlin.math.round(pct).toInt().coerceIn(0, 100)
                        val newAlpha = kotlin.math.round(((100 - clampedPct) * 255f) / 100f).toInt().coerceIn(0, 255)
                        applyColor(withAlpha(activeArgb, newAlpha))
                    },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accentColor,
                        activeTrackColor = palette.accentColor
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("custom_transparency_slider")
                )
            }
        }

        OutlinedTextField(
            value = hexInput,
            onValueChange = { raw ->
                hexInput = raw
                val cleaned = raw.trim().removePrefix("#")
                if (cleaned.length == 6) {
                    cleaned.toIntOrNull(16)?.let { rgb ->
                        applyColor(withAlpha(rgb))
                    }
                }
            },
            label = { Text("${selectedRole.label} Hex Color") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("custom_color_hex_input")
        )
    }
}

@Composable
private fun RgbChannelSlider(
    channel: String,
    value: Int,
    thumbColor: Color,
    labelColor: Color,
    onValueChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$channel: $value",
            color = labelColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(44.dp)
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = thumbColor,
                activeTrackColor = thumbColor
            ),
            modifier = Modifier.weight(1f)
        )
    }
}
