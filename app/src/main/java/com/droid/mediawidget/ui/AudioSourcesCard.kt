package com.droid.mediawidget.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.droid.mediawidget.domain.AndroidMediaSystemBridge
import com.droid.mediawidget.domain.InstalledMediaAppScanner
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.DiscoveredMediaApp
import com.droid.mediawidget.model.WidgetSettings
import com.droid.mediawidget.widget.WidgetVisualRenderer

@Composable
internal fun AudioSourcesToggleCard(
    settings: WidgetSettings,
    discoveredApps: List<DiscoveredMediaApp> = emptyList(),
    activeSessionStates: Map<String, Boolean> = emptyMap(),
    palette: AppSurfacePalette,
    onToggleSource: (AudioSource, Boolean) -> Unit,
    onMoveSource: (Int, Int) -> Unit = { _, _ -> },
    onResetSourceOrder: () -> Unit = {},
    onToggleInstalledOnly: (Boolean) -> Unit = {},
    onToggleCustomApp: (String, Boolean) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val sourceOrder = settings.normalizedSourceOrder
    val currentOrder by rememberUpdatedState(sourceOrder)
    val currentOnMoveSource by rememberUpdatedState(onMoveSource)
    var draggedSource by remember { mutableStateOf<AudioSource?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val itemHeights = remember { mutableStateMapOf<AudioSource, Int>() }
    val spacingPx = with(LocalDensity.current) { 12.dp.toPx() }
    val haptic = LocalHapticFeedback.current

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AUDIO SOURCE APP LAUNCHERS",
                        color = palette.accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp
                    )
                    Text(
                        text = "Long-press & drag any service to rearrange its order, or toggle on/off.",
                        color = palette.secondaryText,
                        fontSize = 12.sp
                    )
                }
                if (sourceOrder != AudioSource.DEFAULT_ORDER) {
                    Text(
                        text = "Reset",
                        color = palette.accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onResetSourceOrder() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("reset_source_order")
                    )
                }
            }

            // Installed-only filter switch
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onToggleInstalledOnly(!settings.showInstalledSourcesOnly) },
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
                            text = "Only show installed apps on widget",
                            color = palette.primaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Automatically hides apps that are not installed on this device.",
                            color = palette.secondaryText,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.showInstalledSourcesOnly,
                        onCheckedChange = onToggleInstalledOnly,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = palette.accentColor
                        ),
                        modifier = Modifier.testTag("toggle_installed_sources_only")
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            sourceOrder.forEach { source ->
                key(source) {
                    val isEnabled = settings.isSourceEnabled(source)
                    val sourceColor = Color(source.accentColorArgb)
                    val isDragging = draggedSource == source
                    val isInstalled = remember(context, source) {
                        AndroidMediaSystemBridge.isSourceInstalled(context, source)
                    }
                    val sessionPlaying = activeSessionStates[source.packageName.lowercase()]
                    val iconRes = WidgetVisualRenderer.iconResForSource(source)

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                                scaleX = if (isDragging) 1.02f else 1f
                                scaleY = if (isDragging) 1.02f else 1f
                            }
                            .onSizeChanged { size -> itemHeights[source] = size.height }
                            .pointerInput(source) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggedSource = source
                                        dragOffsetY = 0f
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDragEnd = {
                                        draggedSource = null
                                        dragOffsetY = 0f
                                    },
                                    onDragCancel = {
                                        draggedSource = null
                                        dragOffsetY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetY += dragAmount.y
                                        val orderSnapshot = currentOrder
                                        var curIdx = orderSnapshot.indexOf(source)
                                        while (curIdx >= 0 && dragOffsetY > 0f && curIdx < orderSnapshot.lastIndex) {
                                            val nextSrc = orderSnapshot[curIdx + 1]
                                            val nextHeight = (itemHeights[nextSrc] ?: 72).toFloat()
                                            val threshold = (nextHeight + spacingPx) * 0.55f
                                            if (dragOffsetY > threshold) {
                                                currentOnMoveSource(curIdx, curIdx + 1)
                                                dragOffsetY -= (nextHeight + spacingPx)
                                                curIdx += 1
                                            } else {
                                                break
                                            }
                                        }
                                        while (curIdx > 0 && dragOffsetY < 0f) {
                                            val prevSrc = orderSnapshot[curIdx - 1]
                                            val prevHeight = (itemHeights[prevSrc] ?: 72).toFloat()
                                            val threshold = (prevHeight + spacingPx) * 0.55f
                                            if (dragOffsetY < -threshold) {
                                                currentOnMoveSource(curIdx, curIdx - 1)
                                                dragOffsetY += (prevHeight + spacingPx)
                                                curIdx -= 1
                                            } else {
                                                break
                                            }
                                        }
                                    }
                                )
                            }
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onToggleSource(source, !isEnabled) }
                            .testTag("source_row_${source.id}"),
                        shape = RoundedCornerShape(16.dp),
                        color = palette.pillBackground,
                        border = BorderStroke(
                            if (isDragging) 1.5.dp else 1.dp,
                            when {
                                isDragging -> palette.accentColor
                                isEnabled -> sourceColor.copy(alpha = 0.5f)
                                else -> Color.White.copy(alpha = 0.1f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "⋮⋮",
                                    color = palette.secondaryText.copy(alpha = 0.7f),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(sourceColor.copy(alpha = if (isEnabled) 0.25f else 0.1f))
                                        .border(1.dp, sourceColor.copy(alpha = if (isEnabled) 0.8f else 0.3f), RoundedCornerShape(11.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (iconRes != null) {
                                        Image(
                                            painter = painterResource(id = iconRes),
                                            contentDescription = source.displayName,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else {
                                        Text(
                                            text = source.displayName.take(1),
                                            color = palette.primaryText,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 15.sp
                                        )
                                    }
                                }

                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = source.displayName,
                                            color = palette.primaryText,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (sessionPlaying != null) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (sessionPlaying) Color(0xFF22C55E).copy(alpha = 0.22f) else palette.accentColor.copy(alpha = 0.2f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(5.dp)
                                                            .clip(CircleShape)
                                                            .background(if (sessionPlaying) Color(0xFF22C55E) else palette.accentColor)
                                                    )
                                                    Text(
                                                        text = if (sessionPlaying) "Playing" else "Running",
                                                        color = if (sessionPlaying) Color(0xFF22C55E) else palette.accentColor,
                                                        fontSize = 9.5.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        } else {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isInstalled) {
                                                    Color(0xFF10B981).copy(alpha = 0.2f)
                                                } else {
                                                    Color(0xFF6B7280).copy(alpha = 0.18f)
                                                }
                                            ) {
                                                Text(
                                                    text = if (isInstalled) "Installed" else "Not installed",
                                                    color = if (isInstalled) Color(0xFF10B981) else palette.secondaryText,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (isEnabled) {
                                            "Visible on widget • Evenly spaced (${settings.visibleSourcesOrder.size} active)"
                                        } else {
                                            "Hidden from widget • Remaining buttons re-centered"
                                        },
                                        color = palette.secondaryText,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }

                            Switch(
                                checked = isEnabled,
                                onCheckedChange = { checked -> onToggleSource(source, checked) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = sourceColor
                                ),
                                modifier = Modifier
                                    .testTag("toggle_source_${source.id}")
                                    .semantics {
                                        contentDescription = "Toggle ${source.displayName}"
                                    }
                            )
                        }
                    }
                }
            }

            if (discoveredApps.isNotEmpty()) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
                Text(
                    text = "DISCOVERED INSTALLED MEDIA APPS",
                    color = palette.accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.9.sp
                )
                Text(
                    text = "Other installed media players detected on your device. Pin any of them to the widget.",
                    color = palette.secondaryText,
                    fontSize = 11.5.sp
                )
                discoveredApps.forEach { app ->
                    val isPinned = settings.isCustomAppEnabled(app.packageName)
                    val appBitmap = remember(context, app.packageName) {
                        InstalledMediaAppScanner.loadAppIconBitmap(context, app.packageName, 72)
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onToggleCustomApp(app.packageName, !isPinned) }
                            .testTag("custom_app_row_${app.packageName}"),
                        shape = RoundedCornerShape(14.dp),
                        color = palette.pillBackground,
                        border = BorderStroke(
                            1.dp,
                            if (isPinned) palette.accentColor.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.12f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.accentColor.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (appBitmap != null) {
                                        Image(
                                            bitmap = appBitmap.asImageBitmap(),
                                            contentDescription = app.displayName,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    } else {
                                        Text(
                                            text = app.displayName.take(1).uppercase(),
                                            color = palette.primaryText,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = app.displayName,
                                        color = palette.primaryText,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = app.packageName,
                                        color = palette.secondaryText,
                                        fontSize = 10.5.sp
                                    )
                                }
                            }
                            Switch(
                                checked = isPinned,
                                onCheckedChange = { checked -> onToggleCustomApp(app.packageName, checked) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = palette.accentColor
                                ),
                                modifier = Modifier.testTag("toggle_custom_app_${app.packageName}")
                            )
                        }
                    }
                }
            }
        }
    }
}
