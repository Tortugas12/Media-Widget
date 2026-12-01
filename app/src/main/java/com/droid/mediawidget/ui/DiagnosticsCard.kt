package com.droid.mediawidget.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.media.Rating
import android.support.v4.media.session.PlaybackStateCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droid.mediawidget.service.SessionDiagnosticSnapshot

@Composable
internal fun ActiveSessionInspectorCard(
    diagnostics: SessionDiagnosticSnapshot?,
    isNotificationAccessEnabled: Boolean,
    palette: AppSurfacePalette,
    onRefreshDiagnostics: () -> Unit,
    onOpenNotificationAccessSettings: () -> Unit
) {
    val context = LocalContext.current
    var copiedFeedback by remember(diagnostics) { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.2.dp, palette.cardBorder, RoundedCornerShape(24.dp))
            .testTag("card_session_diagnostics"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = palette.cardBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "ACTIVE SESSION INSPECTOR",
                        color = palette.accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val isLive = diagnostics != null
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isLive) Color(0xFF10B981).copy(alpha = 0.2f) else Color(0xFF6B7280).copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = if (isLive) diagnostics.playbackStateLabel else "Idle",
                            color = if (isLive) Color(0xFF10B981) else palette.secondaryText,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Text(
                text = "Read-only diagnostics for the active MediaSession, resolved adapter, and exposed custom/notification actions.",
                color = palette.secondaryText,
                fontSize = 12.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        copiedFeedback = false
                        onRefreshDiagnostics()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.pillBackground),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("btn_refresh_diagnostics")
                ) {
                    Text(
                        text = "Refresh",
                        color = palette.primaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Button(
                    onClick = {
                        val report = formatDiagnosticsReport(diagnostics, isNotificationAccessEnabled)
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(ClipData.newPlainText("MediaWidget Diagnostics", report))
                        copiedFeedback = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accentColor),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("btn_copy_diagnostics")
                ) {
                    Text(
                        text = if (copiedFeedback) "Copied" else "Copy Debug Info",
                        color = Color.Black,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            if (!isNotificationAccessEnabled) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.pillBackground,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("diagnostics_access_disabled_state")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Notification Access is disabled",
                            color = palette.primaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Enable read-only Notification Access so the widget and inspector can read active MediaSession metadata and actions.",
                            color = palette.secondaryText,
                            fontSize = 11.5.sp
                        )
                        Button(
                            onClick = onOpenNotificationAccessSettings,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accentColor),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Open Notification Access",
                                color = Color.Black,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else if (diagnostics == null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.pillBackground,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("diagnostics_empty_state")
                ) {
                    Text(
                        text = "No active media session detected. Play audio in any supported app and tap Refresh.",
                        color = palette.secondaryText,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.pillBackground,
                    border = BorderStroke(1.dp, palette.accentColor.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("diagnostics_snapshot_details")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiagnosticKeyValueRow("Package", diagnostics.packageName.ifBlank { "(unknown)" }, palette)
                        DiagnosticKeyValueRow("Adapter", "${diagnostics.adapterName} (${diagnostics.source.displayName})", palette)
                        DiagnosticKeyValueRow("State", diagnostics.playbackStateLabel, palette)
                        DiagnosticKeyValueRow(
                            "Shuffle",
                            "can=${diagnostics.canShuffle}, state=${diagnostics.isShuffled}, compat=${shuffleModeLabel(diagnostics.compatShuffleMode)}",
                            palette
                        )
                        DiagnosticKeyValueRow(
                            "Like / Rating",
                            "can=${diagnostics.canLike}, state=${diagnostics.isLiked}, type=${ratingTypeLabel(diagnostics.ratingType)}",
                            palette
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        DiagnosticKeyValueRow(
                            "Custom Actions",
                            diagnostics.customActions.ifEmpty { listOf("None") }.joinToString(", "),
                            palette
                        )
                        DiagnosticKeyValueRow(
                            "Notif Actions",
                            diagnostics.notificationActions.ifEmpty { listOf("None") }.joinToString(", "),
                            palette
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticKeyValueRow(
    label: String,
    value: String,
    palette: AppSurfacePalette
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label.uppercase(),
            color = palette.accentColor,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp
        )
        Text(
            text = value,
            color = palette.primaryText,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

internal fun formatDiagnosticsReport(
    diagnostics: SessionDiagnosticSnapshot?,
    isNotificationAccessEnabled: Boolean
): String {
    if (diagnostics == null) {
        return buildString {
            appendLine("MediaWidget Session Diagnostics")
            appendLine("NotificationAccess: $isNotificationAccessEnabled")
            appendLine("ActiveSession: none")
        }
    }
    return buildString {
        appendLine("MediaWidget Session Diagnostics")
        appendLine("NotificationAccess: $isNotificationAccessEnabled")
        appendLine("Package: ${diagnostics.packageName}")
        appendLine("Source: ${diagnostics.source.id}")
        appendLine("Adapter: ${diagnostics.adapterName}")
        appendLine("PlaybackState: ${diagnostics.playbackStateLabel} (${diagnostics.playbackState})")
        appendLine("Shuffle: can=${diagnostics.canShuffle}, isShuffled=${diagnostics.isShuffled}, compatMode=${shuffleModeLabel(diagnostics.compatShuffleMode)}")
        appendLine("Like: can=${diagnostics.canLike}, isLiked=${diagnostics.isLiked}, ratingType=${ratingTypeLabel(diagnostics.ratingType)}")
        appendLine("CustomActions: ${diagnostics.customActions.ifEmpty { listOf("none") }.joinToString("; ")}")
        appendLine("NotificationActions: ${diagnostics.notificationActions.ifEmpty { listOf("none") }.joinToString("; ")}")
    }
}

private fun ratingTypeLabel(ratingType: Int): String = when (ratingType) {
    Rating.RATING_HEART -> "HEART"
    Rating.RATING_THUMB_UP_DOWN -> "THUMB_UP_DOWN"
    Rating.RATING_3_STARS -> "3_STARS"
    Rating.RATING_4_STARS -> "4_STARS"
    Rating.RATING_5_STARS -> "5_STARS"
    Rating.RATING_PERCENTAGE -> "PERCENTAGE"
    else -> "NONE"
}

private fun shuffleModeLabel(mode: Int): String = when (mode) {
    PlaybackStateCompat.SHUFFLE_MODE_NONE -> "NONE"
    PlaybackStateCompat.SHUFFLE_MODE_ALL -> "ALL"
    PlaybackStateCompat.SHUFFLE_MODE_GROUP -> "GROUP"
    else -> "INVALID"
}
