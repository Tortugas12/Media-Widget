package com.droid.mediawidget.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droid.mediawidget.model.WidgetElement
import com.droid.mediawidget.model.WidgetSettings

@Composable
internal fun LayoutAndControlsCard(
    settings: WidgetSettings,
    palette: AppSurfacePalette,
    onToggleElementVisible: (WidgetElement, Boolean) -> Unit,
    onToggleShowSettingsButton: (Boolean) -> Unit,
    onSelectSkipIntervalOverride: (Int?) -> Unit = {},
    onToggleEnableShuffleButton: (Boolean) -> Unit = {},
    onToggleEnableLikeButton: (Boolean) -> Unit = {}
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "WIDGET SECTIONS & PLAYBACK CONTROLS",
                color = palette.accentColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp
            )
            Text(
                text = "Show or hide sections, customize skip intervals, and enable optional smart buttons. Resizing to 4×1 also adapts automatically.",
                color = palette.secondaryText,
                fontSize = 12.sp
            )

            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            WidgetElement.entries.filter { it != WidgetElement.VOLUME_SLIDER }.forEach { element ->
                val isVisible = settings.isElementVisible(element)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onToggleElementVisible(element, !isVisible) }
                        .testTag("section_row_${element.id}"),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.pillBackground,
                    border = BorderStroke(
                        1.dp,
                        if (isVisible) palette.accentColor.copy(alpha = 0.4f) else Color.White.copy(alpha = 0.1f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = element.label,
                            color = palette.primaryText,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = isVisible,
                            onCheckedChange = { onToggleElementVisible(element, it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = palette.accentColor
                            ),
                            modifier = Modifier.testTag("toggle_element_${element.id}")
                        )
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            // Skip Interval Override
            Text(
                text = "SKIP INTERVAL OVERRIDE",
                color = palette.accentColor,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
            val skipOptions: List<Pair<Int?, String>> = listOf(null to "Auto") +
                WidgetSettings.SKIP_INTERVAL_OPTIONS.map { it to "${it}s" }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                skipOptions.forEach { (seconds, label) ->
                    val isSelected = settings.skipIntervalOverrideSeconds == seconds
                    val tagSuffix = seconds?.toString() ?: "auto"
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectSkipIntervalOverride(seconds) }
                            .testTag("skip_interval_$tagSuffix"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) palette.accentColor.copy(alpha = 0.25f) else palette.pillBackground,
                        border = BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) palette.accentColor else Color.White.copy(alpha = 0.16f)
                        )
                    ) {
                        Text(
                            text = label,
                            color = palette.primaryText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            // Opt-in Capability-Gated Shuffle & Like + Settings Gear Toggle
            ToggleControlRow(
                title = "Show Shuffle when supported",
                subtitle = "Appears only when the active media app exposes a shuffle action.",
                checked = settings.enableShuffleButton,
                testTag = "toggle_enable_shuffle_button",
                palette = palette,
                onCheckedChange = onToggleEnableShuffleButton
            )
            ToggleControlRow(
                title = "Show Like / Heart when supported",
                subtitle = "Appears only when the active media app exposes a like or rating action.",
                checked = settings.enableLikeButton,
                testTag = "toggle_enable_like_button",
                palette = palette,
                onCheckedChange = onToggleEnableLikeButton
            )
            ToggleControlRow(
                title = "Show Settings Gear Button",
                subtitle = "When hidden, open settings from the app launcher or widget edit menu.",
                checked = settings.showSettingsButton,
                testTag = "toggle_show_settings_button",
                palette = palette,
                onCheckedChange = onToggleShowSettingsButton
            )
        }
    }
}

@Composable
private fun ToggleControlRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    palette: AppSurfacePalette,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) },
        shape = RoundedCornerShape(14.dp),
        color = palette.pillBackground,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = palette.primaryText,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    color = palette.secondaryText,
                    fontSize = 11.sp
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = palette.accentColor
                ),
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}
