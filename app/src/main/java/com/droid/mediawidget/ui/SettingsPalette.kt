package com.droid.mediawidget.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.droid.mediawidget.model.CustomThemeColors
import com.droid.mediawidget.model.WidgetTheme

internal data class AppSurfacePalette(
    val backgroundBrush: Brush,
    val cardBackground: Color,
    val cardBorder: Brush,
    val primaryText: Color,
    val secondaryText: Color,
    val accentColor: Color,
    val pillBackground: Color
)

@Composable
internal fun resolveAppPalette(
    theme: WidgetTheme,
    customColors: CustomThemeColors = CustomThemeColors()
): AppSurfacePalette {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    return when (theme) {
        WidgetTheme.SYSTEM_DEFAULT -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val dynScheme = if (systemDark) {
                    dynamicDarkColorScheme(context)
                } else {
                    dynamicLightColorScheme(context)
                }
                AppSurfacePalette(
                    backgroundBrush = Brush.verticalGradient(
                        listOf(
                            dynScheme.background,
                            dynScheme.surfaceVariant.copy(alpha = 0.85f),
                            dynScheme.surface
                        )
                    ),
                    cardBackground = dynScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                    cardBorder = Brush.linearGradient(
                        listOf(
                            dynScheme.primary.copy(alpha = 0.55f),
                            dynScheme.outlineVariant.copy(alpha = 0.45f)
                        )
                    ),
                    primaryText = dynScheme.onSurface,
                    secondaryText = dynScheme.onSurfaceVariant,
                    accentColor = dynScheme.primary,
                    pillBackground = dynScheme.secondaryContainer.copy(alpha = 0.65f)
                )
            } else if (systemDark) {
                AppSurfacePalette(
                    backgroundBrush = Brush.verticalGradient(
                        listOf(Color(0xFF0B101E), Color(0xFF131C31), Color(0xFF090D18))
                    ),
                    cardBackground = Color(0xCC19233C),
                    cardBorder = Brush.linearGradient(
                        listOf(Color(0x5594A3B8), Color(0x22475569))
                    ),
                    primaryText = Color(0xFFF8FAFC),
                    secondaryText = Color(0xFF94A3B8),
                    accentColor = Color(0xFF93C5FD),
                    pillBackground = Color(0x28FFFFFF)
                )
            } else {
                AppSurfacePalette(
                    backgroundBrush = Brush.verticalGradient(
                        listOf(Color(0xFFF1F5F9), Color(0xFFE2E8F0), Color(0xFFD8E2F0))
                    ),
                    cardBackground = Color(0xF2FFFFFF),
                    cardBorder = Brush.linearGradient(
                        listOf(Color(0xFFCBD5E1), Color(0xFF94A3B8))
                    ),
                    primaryText = Color(0xFF0F172A),
                    secondaryText = Color(0xFF475569),
                    accentColor = Color(0xFF2563EB),
                    pillBackground = Color(0x140F172A)
                )
            }
        }
        WidgetTheme.DYNAMIC -> AppSurfacePalette(
            backgroundBrush = Brush.verticalGradient(
                listOf(Color(0xFF0B101E), Color(0xFF131C31), Color(0xFF090D18))
            ),
            cardBackground = Color(0xCC19233C),
            cardBorder = Brush.linearGradient(
                listOf(Color(0x8838BDF8), Color(0x4460A5FA))
            ),
            primaryText = Color(0xFFF8FAFC),
            secondaryText = Color(0xFF94A3B8),
            accentColor = Color(0xFF38BDF8),
            pillBackground = Color(0x28FFFFFF)
        )
        WidgetTheme.ALBUM_ART -> AppSurfacePalette(
            backgroundBrush = Brush.verticalGradient(
                listOf(Color(0xFF140F24), Color(0xFF1F1635), Color(0xFF0E0B1A))
            ),
            cardBackground = Color(0xCC231B38),
            cardBorder = Brush.linearGradient(
                listOf(Color(0x88F472B6), Color(0x55818CF8))
            ),
            primaryText = Color(0xFFFAF5FF),
            secondaryText = Color(0xFFD8B4FE),
            accentColor = Color(0xFFF472B6),
            pillBackground = Color(0x2AFFFFFF)
        )
        WidgetTheme.GREYSCALE -> AppSurfacePalette(
            backgroundBrush = Brush.verticalGradient(
                listOf(Color(0xFF0C0C0E), Color(0xFF161618), Color(0xFF0E0E10))
            ),
            cardBackground = Color(0xE61F1F23),
            cardBorder = Brush.linearGradient(
                listOf(Color(0xFF71717A), Color(0xFF3F3F46))
            ),
            primaryText = Color(0xFFFAFAFA),
            secondaryText = Color(0xFFA1A1AA),
            accentColor = Color(0xFFE4E4E7),
            pillBackground = Color(0x26FFFFFF)
        )
        WidgetTheme.LIQUID_GLASS -> AppSurfacePalette(
            backgroundBrush = Brush.linearGradient(
                listOf(
                    Color(0xFF0B1528),
                    Color(0xFF172554),
                    Color(0xFF1E1B4B),
                    Color(0xFF0F172A)
                )
            ),
            cardBackground = Color(0x33FFFFFF),
            cardBorder = Brush.linearGradient(
                listOf(
                    Color(0xE6FFFFFF),
                    Color(0x557DD3FC),
                    Color(0x28FFFFFF),
                    Color(0x99C084FC)
                )
            ),
            primaryText = Color(0xFFFFFFFF),
            secondaryText = Color(0xFFD8F3FF),
            accentColor = Color(0xFF38BDF8),
            pillBackground = Color(0x30FFFFFF)
        )
        WidgetTheme.CUSTOM -> {
            val bg = Color(customColors.backgroundArgb)
            val accent = Color(customColors.accentArgb)
            val btn = Color(customColors.buttonArgb)
            val txt = Color(customColors.textArgb)
            AppSurfacePalette(
                backgroundBrush = Brush.verticalGradient(
                    listOf(bg, bg.copy(alpha = 0.88f), bg)
                ),
                cardBackground = btn.copy(alpha = 0.72f),
                cardBorder = Brush.linearGradient(
                    listOf(accent.copy(alpha = 0.75f), txt.copy(alpha = 0.25f))
                ),
                primaryText = txt,
                secondaryText = txt.copy(alpha = 0.78f),
                accentColor = accent,
                pillBackground = btn.copy(alpha = 0.55f)
            )
        }
    }
}
