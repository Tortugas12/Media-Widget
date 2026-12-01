package com.droid.mediawidget.widget

import com.droid.mediawidget.model.DeviceFormFactorProfile
import com.droid.mediawidget.model.WidgetElement
import com.droid.mediawidget.model.WidgetSizeTier

object FormFactorLayoutResolver {
    const val COMPACT_MAX_HEIGHT_DP = 129
    const val STANDARD_MAX_HEIGHT_DP = 219
    const val SINGLE_SOURCE_ROW_MAX_HEIGHT_DP = 185

    fun resolveProfile(minWidthDp: Int, minHeightDp: Int): DeviceFormFactorProfile {
        return DeviceFormFactorProfile.UNIVERSAL
    }

    /**
     * Resolves the adaptive vertical density tier based on AppWidget dimensions (dp):
     * - [WidgetSizeTier.COMPACT_BAR]: Short 4x1 bar (< 130dp) — shows Track Info + Transport only.
     * - [WidgetSizeTier.STANDARD]: Medium 4x2 widget (130dp..219dp) — shows user-enabled sections,
     *   capping source launchers to 1 row when height is tight.
     * - [WidgetSizeTier.EXPANDED]: Full 4x3+ widget (>= 220dp) — shows all enabled sections + up to 2 source rows.
     */
    fun resolveSizeTier(minWidthDp: Int, minHeightDp: Int): WidgetSizeTier {
        if (minHeightDp <= 0) return WidgetSizeTier.EXPANDED
        return when {
            minHeightDp <= COMPACT_MAX_HEIGHT_DP -> WidgetSizeTier.COMPACT_BAR
            minHeightDp <= STANDARD_MAX_HEIGHT_DP -> WidgetSizeTier.STANDARD
            else -> WidgetSizeTier.EXPANDED
        }
    }

    /**
     * Filters user-enabled widget elements to those that fit cleanly inside [tier] without clipping.
     */
    fun filterElementsForTier(
        elements: List<WidgetElement>,
        tier: WidgetSizeTier
    ): List<WidgetElement> {
        if (tier != WidgetSizeTier.COMPACT_BAR) return elements
        val compactAllowed = setOf(WidgetElement.TRACK_INFO, WidgetElement.TRANSPORT_CONTROLS)
        val filtered = elements.filter { it in compactAllowed }
        return filtered.ifEmpty { elements.take(1) }
    }

    /**
     * Returns the maximum number of source launcher rows to render at [heightDp].
     */
    fun maxVisibleSourceRowsForHeight(heightDp: Int): Int {
        if (heightDp <= 0) return MediaControlWidgetProvider.MAX_VISIBLE_SOURCE_ROWS
        return if (heightDp <= SINGLE_SOURCE_ROW_MAX_HEIGHT_DP) {
            1
        } else {
            MediaControlWidgetProvider.MAX_VISIBLE_SOURCE_ROWS
        }
    }
}
