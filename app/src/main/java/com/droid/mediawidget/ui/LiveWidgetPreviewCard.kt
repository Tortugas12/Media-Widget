package com.droid.mediawidget.ui

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.droid.mediawidget.R
import com.droid.mediawidget.data.LiveMediaArtworkCache
import com.droid.mediawidget.domain.AndroidMediaSystemBridge
import com.droid.mediawidget.model.AudioSource
import com.droid.mediawidget.model.DeviceFormFactorProfile
import com.droid.mediawidget.model.MediaTrackState
import com.droid.mediawidget.model.WidgetElement
import com.droid.mediawidget.model.WidgetSettings
import com.droid.mediawidget.model.WidgetTheme
import com.droid.mediawidget.widget.WidgetVisualRenderer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Volume buttons move one real system step per tap; holding repeats one step per second. */
const val VOLUME_STEP_PER_PRESS = 1
const val VOLUME_HOLD_INTERVAL_MS = 1_000L

@Composable
internal fun LiveWidgetPreviewSection(
    settings: WidgetSettings,
    mediaState: MediaTrackState,
    selectedProfile: DeviceFormFactorProfile,
    isSystemDark: Boolean,
    palette: AppSurfacePalette,
    activeSessionStates: Map<String, Boolean> = emptyMap(),
    sleepTimerLabel: String? = null,
    onSelectProfile: (DeviceFormFactorProfile) -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRewind30: () -> Unit,
    onFastForward30: () -> Unit,
    onToggleShuffle: () -> Unit = {},
    onToggleLike: () -> Unit = {},
    onVolumeChangeSteps: (Int) -> Unit,
    onToggleMute: () -> Unit = {},
    onToggleVolumeSliderExpanded: () -> Unit = {},
    onCycleSleepTimer: () -> Unit = {},
    onOpenAudioOutput: () -> Unit = {},
    onPageSourceRow: (Int) -> Unit = {},
    onLaunchSource: (AudioSource) -> Unit,
    onLaunchCustomApp: (String, String) -> Unit = { _, _ -> },
    onMoveElement: (Int, Int) -> Unit = { _, _ -> },
    onResetElementOrder: () -> Unit = {}
) {
    val context = LocalContext.current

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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LIVE INTERACTIVE WIDGET PREVIEW",
                        color = palette.accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp
                    )
                    val totalSupportedSources = AudioSource.entries.count { it != AudioSource.OTHER }
                    Text(
                        text = "Theme: ${settings.theme.title} • ${settings.visibleSourcesOrder.size}/$totalSupportedSources Sources Active",
                        color = palette.secondaryText,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Long-press & drag any element below to rearrange",
                        color = palette.secondaryText.copy(alpha = 0.85f),
                        fontSize = 11.sp
                    )
                }
                if (settings.normalizedElementOrder != WidgetElement.DEFAULT_ORDER) {
                    Text(
                        text = "Reset",
                        color = palette.accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onResetElementOrder() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("preview_reset_element_order")
                    )
                }
            }

            val liveArtwork = remember(mediaState.title, mediaState.artist, mediaState.activeSource) {
                LiveMediaArtworkCache.getArtwork(context, mediaState.activeSource)
            }
            val backdropBitmap: Bitmap = remember(
                settings.theme,
                settings.customColors,
                settings.cornerRadiusDp,
                settings.backdropOpacityPercent,
                settings.useBlurredArtworkBackdrop,
                mediaState.activeSource,
                isSystemDark,
                liveArtwork
            ) {
                WidgetVisualRenderer.renderWidgetBackdrop(
                    widthPx = 720,
                    heightPx = 400,
                    theme = settings.theme,
                    activeSource = mediaState.activeSource,
                    isSystemDark = isSystemDark,
                    context = context,
                    customColors = settings.customColors,
                    liveArtwork = liveArtwork,
                    cornerRadiusDp = settings.cornerRadiusDp,
                    backdropOpacityPercent = settings.backdropOpacityPercent,
                    useBlurredArtworkBackdrop = settings.useBlurredArtworkBackdrop
                )
            }
            val coverArtBitmap: Bitmap = remember(
                mediaState.title,
                mediaState.activeSource,
                settings.theme,
                liveArtwork
            ) {
                WidgetVisualRenderer.renderCoverArt(
                    sizePx = 192,
                    trackState = mediaState,
                    theme = settings.theme,
                    liveArtwork = liveArtwork,
                    context = context
                )
            }
            val widgetTextColors = remember(
                settings.theme,
                settings.customColors,
                settings.useBlurredArtworkBackdrop,
                mediaState.activeSource,
                isSystemDark,
                liveArtwork
            ) {
                WidgetVisualRenderer.resolveTextColors(
                    theme = settings.theme,
                    activeSource = mediaState.activeSource,
                    isSystemDark = isSystemDark,
                    context = context,
                    customColors = settings.customColors,
                    liveArtwork = liveArtwork,
                    useBlurredArtworkBackdrop = settings.useBlurredArtworkBackdrop
                )
            }
            val isSourceInstalled = remember(context, mediaState.activeSource, mediaState.customPackageName) {
                AndroidMediaSystemBridge.isSourceInstalled(
                    context = context,
                    source = mediaState.activeSource,
                    targetPackage = mediaState.customPackageName
                )
            }
            val isCustomTheme = settings.theme == WidgetTheme.CUSTOM
            val customButtonColor = Color(settings.customColors.buttonArgb)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(settings.cornerRadiusDp.dp))
                    .testTag("live_widget_preview_card")
            ) {
                Image(
                    bitmap = backdropBitmap.asImageBitmap(),
                    contentDescription = "Rendered widget backdrop",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.matchParentSize()
                )

                val elementOrder = settings.normalizedElementOrder
                val currentOrder by rememberUpdatedState(elementOrder)
                val currentOnMoveElement by rememberUpdatedState(onMoveElement)
                var draggedElement by remember { mutableStateOf<WidgetElement?>(null) }
                var dragOffsetY by remember { mutableFloatStateOf(0f) }
                val itemHeights = remember { mutableStateMapOf<WidgetElement, Int>() }
                val spacingPx = with(LocalDensity.current) { 10.dp.toPx() }
                val haptic = LocalHapticFeedback.current

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    elementOrder.forEach { element ->
                        if (!settings.isElementVisible(element)) {
                            return@forEach
                        }
                        if (element == WidgetElement.VOLUME_SLIDER && !settings.isVolumeSliderExpanded) {
                            return@forEach
                        }
                        key(element) {
                            val isDragging = draggedElement == element
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .zIndex(if (isDragging) 1f else 0f)
                                    .graphicsLayer {
                                        translationY = if (isDragging) dragOffsetY else 0f
                                        scaleX = if (isDragging) 1.02f else 1f
                                        scaleY = if (isDragging) 1.02f else 1f
                                    }
                                    .then(
                                        if (isDragging) {
                                            Modifier.border(
                                                1.5.dp,
                                                Color(widgetTextColors.accentColor),
                                                RoundedCornerShape(14.dp)
                                            )
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .onSizeChanged { size -> itemHeights[element] = size.height }
                                    .pointerInput(element) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                draggedElement = element
                                                dragOffsetY = 0f
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            onDragEnd = {
                                                draggedElement = null
                                                dragOffsetY = 0f
                                            },
                                            onDragCancel = {
                                                draggedElement = null
                                                dragOffsetY = 0f
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                dragOffsetY += dragAmount.y
                                                val orderSnapshot = currentOrder
                                                var curIdx = orderSnapshot.indexOf(element)
                                                while (curIdx >= 0 && dragOffsetY > 0f && curIdx < orderSnapshot.lastIndex) {
                                                    val nextElem = orderSnapshot[curIdx + 1]
                                                    val nextHeight = (itemHeights[nextElem] ?: 60).toFloat()
                                                    val threshold = (nextHeight + spacingPx) * 0.55f
                                                    if (dragOffsetY > threshold) {
                                                        currentOnMoveElement(curIdx, curIdx + 1)
                                                        dragOffsetY -= (nextHeight + spacingPx)
                                                        curIdx += 1
                                                    } else {
                                                        break
                                                    }
                                                }
                                                while (curIdx > 0 && dragOffsetY < 0f) {
                                                    val prevElem = orderSnapshot[curIdx - 1]
                                                    val prevHeight = (itemHeights[prevElem] ?: 60).toFloat()
                                                    val threshold = (prevHeight + spacingPx) * 0.55f
                                                    if (dragOffsetY < -threshold) {
                                                        currentOnMoveElement(curIdx, curIdx - 1)
                                                        dragOffsetY += (prevHeight + spacingPx)
                                                        curIdx -= 1
                                                    } else {
                                                        break
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    .testTag("preview_element_${element.id}")
                            ) {
                                when (element) {
                                    WidgetElement.TRACK_INFO -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Image(
                                                bitmap = coverArtBitmap.asImageBitmap(),
                                                contentDescription = "Track cover art",
                                                modifier = Modifier
                                                    .size(66.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { onLaunchSource(mediaState.activeSource) }
                                                    .testTag("preview_cover_art")
                                            )

                                            Spacer(modifier = Modifier.width(12.dp))

                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = "${(mediaState.customDisplayName ?: mediaState.activeSource.displayName).uppercase()} • ${if (mediaState.isPlaying) "NOW PLAYING" else "PAUSED"}",
                                                        color = Color(widgetTextColors.badgeColor),
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (sleepTimerLabel != null) {
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = Color(widgetTextColors.accentColor).copy(alpha = 0.24f),
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(8.dp))
                                                                .clickable { onCycleSleepTimer() }
                                                                .testTag("preview_sleep_timer_badge")
                                                        ) {
                                                            Text(
                                                                text = "⏱ $sleepTimerLabel",
                                                                color = Color(widgetTextColors.accentColor),
                                                                fontSize = 9.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                                Text(
                                                    text = mediaState.displayTitle(isSourceInstalled),
                                                    color = Color(widgetTextColors.primaryTextColor),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.testTag("preview_track_title")
                                                )
                                                Text(
                                                    text = mediaState.artist,
                                                    color = Color(widgetTextColors.secondaryTextColor),
                                                    fontSize = 12.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.testTag("preview_track_artist")
                                                )
                                                if (mediaState.activeSource != AudioSource.YOUTUBE && mediaState.activeSource != AudioSource.OTHER) {
                                                    Text(
                                                        text = mediaState.album,
                                                        color = Color(widgetTextColors.tertiaryTextColor),
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.testTag("preview_track_album")
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    WidgetElement.PROGRESS_BAR -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = mediaState.formattedPosition,
                                                color = Color(widgetTextColors.secondaryTextColor),
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.testTag("preview_time_elapsed")
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(7.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(Color(widgetTextColors.primaryTextColor).copy(alpha = 0.2f))
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxHeight()
                                                        .fillMaxWidth(fraction = (mediaState.progressPercent / 100f).coerceIn(0.02f, 1f))
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(widgetTextColors.accentColor))
                                                )
                                            }
                                            Text(
                                                text = mediaState.formattedDuration,
                                                color = Color(widgetTextColors.secondaryTextColor),
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    WidgetElement.TRANSPORT_CONTROLS -> {
                                        val skipSeconds = settings.effectiveSkipSeconds(mediaState.activeSource)
                                        val (rewindIconRes, forwardIconRes) = when (skipSeconds) {
                                            10 -> R.drawable.ic_replay_10 to R.drawable.ic_forward_10
                                            15 -> R.drawable.ic_replay_15 to R.drawable.ic_forward_15
                                            60 -> R.drawable.ic_replay_60 to R.drawable.ic_forward_60
                                            else -> R.drawable.ic_replay_30 to R.drawable.ic_forward_30
                                        }
                                        val showShuffle = (settings.enableShuffleButton && mediaState.canShuffle) ||
                                            mediaState.activeSource.supportsShuffle
                                        val showLike = (settings.enableLikeButton && mediaState.canLike) ||
                                            mediaState.activeSource.supportsLike
                                        val pillContainerColor = if (isCustomTheme) {
                                            customButtonColor
                                        } else {
                                            Color(widgetTextColors.primaryTextColor).copy(alpha = 0.14f)
                                        }
                                        val primaryTint = Color(widgetTextColors.primaryTextColor)
                                        val accentTint = Color(widgetTextColors.accentColor)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center
                                        ) {
                                            if (showShuffle) {
                                                WidgetIconControlPill(
                                                    iconRes = R.drawable.ic_shuffle,
                                                    contentDescription = "Shuffle",
                                                    iconTint = if (mediaState.isShuffled) accentTint else primaryTint,
                                                    containerColor = pillContainerColor,
                                                    borderColor = primaryTint.copy(alpha = 0.30f),
                                                    testTag = "preview_btn_shuffle",
                                                    onClick = onToggleShuffle
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                            }
                                            WidgetIconControlPill(
                                                iconRes = rewindIconRes,
                                                contentDescription = "Rewind $skipSeconds seconds",
                                                iconTint = primaryTint,
                                                containerColor = pillContainerColor,
                                                borderColor = primaryTint.copy(alpha = 0.30f),
                                                testTag = "preview_btn_rewind_30",
                                                onClick = onRewind30
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            WidgetIconControlPill(
                                                iconRes = R.drawable.ic_skip_previous,
                                                contentDescription = "Previous track",
                                                iconTint = primaryTint,
                                                containerColor = pillContainerColor,
                                                borderColor = primaryTint.copy(alpha = 0.30f),
                                                testTag = "preview_btn_previous",
                                                onClick = onPrevious
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Surface(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(CircleShape)
                                                    .clickable { onPlayPause() }
                                                    .testTag("preview_btn_play_pause"),
                                                shape = CircleShape,
                                                color = if (isCustomTheme) {
                                                    customButtonColor
                                                } else {
                                                    accentTint.copy(alpha = 0.28f)
                                                },
                                                border = BorderStroke(1.5.dp, accentTint)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        painter = painterResource(
                                                            id = if (mediaState.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
                                                        ),
                                                        contentDescription = if (mediaState.isPlaying) "Pause" else "Play",
                                                        tint = primaryTint,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(5.dp))
                                            WidgetIconControlPill(
                                                iconRes = R.drawable.ic_skip_next,
                                                contentDescription = "Next track",
                                                iconTint = primaryTint,
                                                containerColor = pillContainerColor,
                                                borderColor = primaryTint.copy(alpha = 0.30f),
                                                testTag = "preview_btn_next",
                                                onClick = onNext
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            WidgetIconControlPill(
                                                iconRes = forwardIconRes,
                                                contentDescription = "Fast forward $skipSeconds seconds",
                                                iconTint = primaryTint,
                                                containerColor = pillContainerColor,
                                                borderColor = primaryTint.copy(alpha = 0.30f),
                                                testTag = "preview_btn_fast_forward_30",
                                                onClick = onFastForward30
                                            )
                                            if (showLike) {
                                                Spacer(modifier = Modifier.width(4.dp))
                                                WidgetIconControlPill(
                                                    iconRes = if (mediaState.isLiked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline,
                                                    contentDescription = "Like track",
                                                    iconTint = if (mediaState.isLiked) accentTint else primaryTint,
                                                    containerColor = pillContainerColor,
                                                    borderColor = primaryTint.copy(alpha = 0.30f),
                                                    testTag = "preview_btn_like",
                                                    onClick = onToggleLike
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = pillContainerColor,
                                                border = BorderStroke(1.dp, primaryTint.copy(alpha = 0.30f)),
                                                modifier = Modifier
                                                    .height(36.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable { onToggleVolumeSliderExpanded() }
                                                    .testTag("preview_btn_volume_slider_toggle")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 7.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Icon(
                                                        painter = painterResource(
                                                            id = if (mediaState.isMuted || mediaState.volumePercent == 0) {
                                                                R.drawable.ic_volume_mute
                                                            } else {
                                                                R.drawable.ic_volume_up
                                                            }
                                                        ),
                                                        contentDescription = "Volume",
                                                        tint = primaryTint,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "${mediaState.volumePercent}%",
                                                        color = primaryTint,
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.testTag("preview_volume_toggle_percent")
                                                    )
                                                    Icon(
                                                        painter = painterResource(
                                                            id = if (settings.isVolumeSliderExpanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down
                                                        ),
                                                        contentDescription = null,
                                                        tint = primaryTint,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    WidgetElement.VOLUME_SLIDER -> {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (isCustomTheme) {
                                                customButtonColor
                                            } else {
                                                Color(widgetTextColors.primaryTextColor).copy(alpha = 0.12f)
                                            },
                                            border = BorderStroke(1.dp, Color(widgetTextColors.primaryTextColor).copy(alpha = 0.24f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(CircleShape)
                                                        .clickable { onToggleMute() }
                                                        .testTag("preview_btn_volume_mute"),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        painter = painterResource(id = R.drawable.ic_volume_mute),
                                                        contentDescription = "Mute or unmute",
                                                        tint = Color(widgetTextColors.primaryTextColor).copy(
                                                            alpha = if (mediaState.isMuted || mediaState.volumePercent == 0) 1.0f else 0.72f
                                                        ),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                VolumeStepButton(
                                                    iconRes = R.drawable.ic_volume_down,
                                                    contentDescription = "Volume down",
                                                    color = Color(widgetTextColors.primaryTextColor),
                                                    testTag = "preview_btn_volume_down",
                                                    direction = -1,
                                                    onChangeSteps = onVolumeChangeSteps
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(8.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color(widgetTextColors.primaryTextColor).copy(alpha = 0.22f))
                                                        .testTag("preview_volume_bar")
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxHeight()
                                                            .fillMaxWidth(fraction = (mediaState.volumePercent / 100f).coerceIn(0f, 1f))
                                                            .clip(RoundedCornerShape(4.dp))
                                                            .background(Color(widgetTextColors.accentColor))
                                                    )
                                                }
                                                VolumeStepButton(
                                                    iconRes = R.drawable.ic_volume_up,
                                                    contentDescription = "Volume up",
                                                    color = Color(widgetTextColors.primaryTextColor),
                                                    testTag = "preview_btn_volume_up",
                                                    direction = 1,
                                                    onChangeSteps = onVolumeChangeSteps
                                                )
                                                Text(
                                                    text = "${mediaState.volumePercent}%",
                                                    color = Color(widgetTextColors.primaryTextColor),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .width(34.dp)
                                                        .testTag("preview_volume_text")
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .clickable { onCycleSleepTimer() }
                                                        .testTag("preview_btn_sleep_timer"),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        painter = painterResource(id = R.drawable.ic_sleep_timer),
                                                        contentDescription = "Cycle sleep timer",
                                                        tint = if (sleepTimerLabel != null) {
                                                            Color(widgetTextColors.accentColor)
                                                        } else {
                                                            Color(widgetTextColors.primaryTextColor)
                                                        },
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .clickable { onOpenAudioOutput() }
                                                        .testTag("preview_btn_audio_output"),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        painter = painterResource(id = R.drawable.ic_audio_output),
                                                        contentDescription = "Switch audio output",
                                                        tint = Color(widgetTextColors.primaryTextColor),
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    WidgetElement.SOURCE_LAUNCHERS -> {
                                        val visibleItems = remember(context, settings.visibleSourcesOrder, settings.customAppPackages, settings.showInstalledSourcesOnly) {
                                            com.droid.mediawidget.widget.MediaControlWidgetProvider.resolveVisibleLauncherItems(context, settings)
                                        }
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = visibleItems.isNotEmpty(),
                                            enter = fadeIn(),
                                            exit = fadeOut()
                                        ) {
                                            val rows = visibleItems.chunked(4)
                                            val maxPage = (rows.size - 2).coerceAtLeast(0)
                                            val safePage = settings.sourceRowPage.coerceIn(0, maxPage)
                                            val visibleRows = rows.drop(safePage).take(2)
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("preview_sources_row"),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                visibleRows.forEach { rowItems ->
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        rowItems.forEach { item ->
                                                            val isCurrent = if (item.builtIn != null) {
                                                                mediaState.activeSource == item.builtIn
                                                            } else {
                                                                mediaState.activeSource == AudioSource.OTHER &&
                                                                    mediaState.customPackageName.equals(item.customPackageName, ignoreCase = true)
                                                            }
                                                            val pkgKey = (item.customPackageName ?: item.builtIn?.packageName)?.lowercase()
                                                            val sessionPlaying = pkgKey?.let { activeSessionStates[it] }
                                                            val iconRes = item.builtIn?.let { WidgetVisualRenderer.iconResForSource(it) }
                                                            val customBitmap = remember(context, item.customPackageName) {
                                                                item.customPackageName?.let {
                                                                    com.droid.mediawidget.domain.InstalledMediaAppScanner.loadAppIconBitmap(context, it, 48)
                                                                }
                                                            }
                                                            val tag = if (item.builtIn != null) {
                                                                "preview_source_btn_${item.builtIn.id}"
                                                            } else {
                                                                "preview_source_btn_${item.id}"
                                                            }
                                                            Surface(
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .height(42.dp)
                                                                    .clip(RoundedCornerShape(12.dp))
                                                                    .clickable {
                                                                        if (item.builtIn != null) {
                                                                            onLaunchSource(item.builtIn)
                                                                        } else if (item.customPackageName != null) {
                                                                            onLaunchCustomApp(item.customPackageName, item.displayName)
                                                                        }
                                                                    }
                                                                    .testTag(tag),
                                                                shape = RoundedCornerShape(12.dp),
                                                                color = if (isCustomTheme) {
                                                                    if (isCurrent) customButtonColor else customButtonColor.copy(alpha = customButtonColor.alpha * 0.65f)
                                                                } else if (isCurrent) {
                                                                    Color(widgetTextColors.accentColor).copy(alpha = 0.34f)
                                                                } else {
                                                                    Color(widgetTextColors.primaryTextColor).copy(alpha = 0.10f)
                                                                },
                                                                border = BorderStroke(
                                                                    if (isCurrent) 2.dp else 1.dp,
                                                                    if (isCurrent) {
                                                                        Color(widgetTextColors.accentColor)
                                                                    } else {
                                                                        Color(widgetTextColors.primaryTextColor).copy(alpha = 0.22f)
                                                                    }
                                                                )
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier
                                                                        .fillMaxSize()
                                                                        .padding(horizontal = 6.dp),
                                                                    horizontalArrangement = Arrangement.Center,
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    if (sessionPlaying != null) {
                                                                        Box(
                                                                            modifier = Modifier
                                                                                .size(6.dp)
                                                                                .clip(CircleShape)
                                                                                .background(
                                                                                    if (sessionPlaying) Color(0xFF22C55E) else Color.White.copy(alpha = 0.7f)
                                                                                )
                                                                        )
                                                                        Spacer(modifier = Modifier.width(3.dp))
                                                                    }
                                                                    if (iconRes != null) {
                                                                        Image(
                                                                            painter = painterResource(id = iconRes),
                                                                            contentDescription = item.displayName,
                                                                            modifier = Modifier.size(16.dp)
                                                                        )
                                                                    } else if (customBitmap != null) {
                                                                        Image(
                                                                            bitmap = customBitmap.asImageBitmap(),
                                                                            contentDescription = item.displayName,
                                                                            modifier = Modifier.size(16.dp)
                                                                        )
                                                                    } else {
                                                                        Box(
                                                                            modifier = Modifier
                                                                                .size(8.dp)
                                                                                .clip(CircleShape)
                                                                                .background(Color(item.accentColorArgb))
                                                                        )
                                                                    }
                                                                    Spacer(modifier = Modifier.width(5.dp))
                                                                    Text(
                                                                        text = item.shortLabel,
                                                                        color = Color(widgetTextColors.primaryTextColor),
                                                                        fontSize = 11.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                if (rows.size > 2) {
                                                    val canPageUp = safePage > 0
                                                    val canPageDown = safePage < maxPage
                                                    val pagerBgColor = if (isCustomTheme) {
                                                        customButtonColor
                                                    } else {
                                                        Color(widgetTextColors.primaryTextColor).copy(alpha = 0.14f)
                                                    }
                                                    val pagerBorderColor = Color(widgetTextColors.primaryTextColor).copy(alpha = 0.22f)
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Surface(
                                                            modifier = Modifier
                                                                .size(width = 36.dp, height = 28.dp)
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .clickable(enabled = canPageUp) { onPageSourceRow(-1) }
                                                                .testTag("preview_btn_sources_page_up"),
                                                            shape = RoundedCornerShape(10.dp),
                                                            color = pagerBgColor.copy(alpha = pagerBgColor.alpha * if (canPageUp) 1f else 0.45f),
                                                            border = BorderStroke(1.dp, pagerBorderColor)
                                                        ) {
                                                            Box(
                                                                modifier = Modifier.fillMaxSize(),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Icon(
                                                                    painter = painterResource(id = R.drawable.ic_arrow_up),
                                                                    contentDescription = "Previous app row",
                                                                    tint = Color(widgetTextColors.primaryTextColor).copy(alpha = if (canPageUp) 1f else 0.35f),
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                            }
                                                        }
                                                        Surface(
                                                            modifier = Modifier
                                                                .size(width = 36.dp, height = 28.dp)
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .clickable(enabled = canPageDown) { onPageSourceRow(1) }
                                                                .testTag("preview_btn_sources_page_down"),
                                                            shape = RoundedCornerShape(10.dp),
                                                            color = pagerBgColor.copy(alpha = pagerBgColor.alpha * if (canPageDown) 1f else 0.45f),
                                                            border = BorderStroke(1.dp, pagerBorderColor)
                                                        ) {
                                                            Box(
                                                                modifier = Modifier.fillMaxSize(),
                                                                contentAlignment = Alignment.Center
                                                            ) {
                                                                Icon(
                                                                    painter = painterResource(id = R.drawable.ic_arrow_down),
                                                                    contentDescription = "Next app row",
                                                                    tint = Color(widgetTextColors.primaryTextColor).copy(alpha = if (canPageDown) 1f else 0.35f),
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VolumeStepButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    color: Color,
    testTag: String,
    direction: Int,
    onChangeSteps: (Int) -> Unit
) {
    val scope = rememberCoroutineScope()
    val latestOnChange by rememberUpdatedState(onChangeSteps)
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .pointerInput(direction) {
                detectTapGestures(
                    onPress = {
                        latestOnChange(direction * VOLUME_STEP_PER_PRESS)
                        val repeater = scope.launch {
                            delay(VOLUME_HOLD_INTERVAL_MS)
                            while (true) {
                                latestOnChange(direction * VOLUME_STEP_PER_PRESS)
                                delay(VOLUME_HOLD_INTERVAL_MS)
                            }
                        }
                        tryAwaitRelease()
                        repeater.cancel()
                    }
                )
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = color,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun WidgetIconControlPill(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    iconTint: Color,
    containerColor: Color,
    borderColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}
