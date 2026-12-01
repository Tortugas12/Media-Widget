package com.droid.mediawidget.domain.adapters

import android.app.Notification
import android.content.Context
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.Rating
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat
import com.droid.mediawidget.model.AudioSource
import java.util.Locale

/**
 * Clean baseline [MediaSourceAdapter] used by Tidal, Qobuz, YouTube Music, Musicolet, and custom
 * apps, and extended by dedicated priority adapters. Applies strict, non-colliding keyword matching
 * so non-like actions such as bookmarks, queues, playlists, chapters, or dislikes are excluded.
 */
open class GenericMediaSourceAdapter(
    override val source: AudioSource = AudioSource.OTHER,
    override val supportsShuffleCapability: Boolean = true,
    override val supportsLikeCapability: Boolean = true,
    override val preferNativeSkipAction: Boolean = false,
    override val wakeTimeoutMs: Long = MediaSourceAdapter.DEFAULT_WAKE_TIMEOUT_MS
) : MediaSourceAdapter {

    override fun detectShuffleState(
        controller: MediaController,
        compat: MediaControllerCompat?,
        notifActions: List<Notification.Action>,
        context: Context?
    ): Boolean? {
        if (!supportsShuffleCapability) return null

        extractShuffleFromExtras(controller.playbackState?.extras)?.let { return it }
        extractShuffleFromExtras(controller.extras)?.let { return it }

        val shuffleAction = findShuffleCustomAction(controller.playbackState)
        if (shuffleAction != null) {
            interpretShuffleText("${shuffleAction.action} ${shuffleAction.name}", shuffleAction.extras)
                ?.let { return it }
            val iconName = resolveIconEntryName(context, controller.packageName, shuffleAction.icon)
            interpretShuffleIconName(iconName)?.let { return it }
        }

        val notifAction = findShuffleNotificationAction(notifActions)
        if (notifAction != null) {
            interpretShuffleText(notifAction.title?.toString().orEmpty(), notifAction.extras)
                ?.let { return it }
            val iconName = resolveIconEntryName(
                context,
                controller.packageName,
                getNotificationActionIconResId(notifAction)
            )
            interpretShuffleIconName(iconName)?.let { return it }
        }

        if (compat != null) {
            try {
                val compatMode = compat.shuffleMode
                if (compatMode != PlaybackStateCompat.SHUFFLE_MODE_INVALID) {
                    return compatMode != PlaybackStateCompat.SHUFFLE_MODE_NONE
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    override fun detectCanShuffle(
        controller: MediaController,
        compat: MediaControllerCompat?,
        notifActions: List<Notification.Action>,
        detectedState: Boolean?
    ): Boolean {
        if (!supportsShuffleCapability) return false
        if (detectedState != null) return true
        if (findShuffleCustomAction(controller.playbackState) != null) return true
        if (findShuffleNotificationAction(notifActions) != null) return true
        if (compat != null) {
            try {
                if (compat.shuffleMode != PlaybackStateCompat.SHUFFLE_MODE_INVALID) {
                    return true
                }
            } catch (_: Exception) {
            }
        }
        return false
    }

    override fun findShuffleCustomAction(state: PlaybackState?): PlaybackState.CustomAction? {
        if (!supportsShuffleCapability) return null
        val actions = state?.customActions ?: return null
        return actions.firstOrNull { custom ->
            isShuffleLabel("${custom.action} ${custom.name}")
        }
    }

    override fun findShuffleNotificationAction(
        notifActions: List<Notification.Action>
    ): Notification.Action? {
        if (!supportsShuffleCapability) return null
        return notifActions.firstOrNull { action ->
            isShuffleLabel(action.title?.toString().orEmpty())
        }
    }

    override fun detectLikeState(
        controller: MediaController,
        notifActions: List<Notification.Action>,
        context: Context?
    ): Boolean? {
        if (!supportsLikeCapability) return null

        val rating = controller.metadata?.getRating(MediaMetadata.METADATA_KEY_USER_RATING)
            ?: controller.metadata?.getRating(MediaMetadata.METADATA_KEY_RATING)
        if (rating != null) {
            if (!rating.isRated) return false
            return rating.hasHeart() || rating.isThumbUp || rating.starRating > 0f
        }

        val likeAction = findLikeCustomAction(controller.playbackState)
        if (likeAction != null) {
            interpretLikeText("${likeAction.action} ${likeAction.name}", likeAction.extras)
                ?.let { return it }
            val iconName = resolveIconEntryName(context, controller.packageName, likeAction.icon)
            interpretLikeIconName(iconName)?.let { return it }
        }

        val notifAction = findLikeNotificationAction(notifActions)
        if (notifAction != null) {
            interpretLikeText(notifAction.title?.toString().orEmpty(), notifAction.extras)
                ?.let { return it }
            val iconName = resolveIconEntryName(
                context,
                controller.packageName,
                getNotificationActionIconResId(notifAction)
            )
            interpretLikeIconName(iconName)?.let { return it }
        }
        return null
    }

    override fun detectCanLike(
        controller: MediaController,
        notifActions: List<Notification.Action>,
        detectedState: Boolean?
    ): Boolean {
        if (!supportsLikeCapability) return false
        if (detectedState != null) return true
        if (findLikeCustomAction(controller.playbackState) != null) return true
        if (findLikeNotificationAction(notifActions) != null) return true
        if (controller.ratingType != Rating.RATING_NONE) return true
        return false
    }

    override fun findLikeCustomAction(state: PlaybackState?): PlaybackState.CustomAction? {
        if (!supportsLikeCapability) return null
        val actions = state?.customActions ?: return null
        return actions.firstOrNull { custom ->
            isLikeLabel("${custom.action} ${custom.name}")
        }
    }

    override fun findLikeNotificationAction(
        notifActions: List<Notification.Action>
    ): Notification.Action? {
        if (!supportsLikeCapability) return null
        return notifActions.firstOrNull { action ->
            isLikeLabel(action.title?.toString().orEmpty())
        }
    }

    override fun preferredRatingType(controller: MediaController): Int {
        val advertised = controller.ratingType
        return if (advertised != Rating.RATING_NONE) advertised else Rating.RATING_HEART
    }

    protected open fun isShuffleLabel(raw: String): Boolean {
        return raw.lowercase(Locale.ROOT).contains("shuffle")
    }

    protected open fun isLikeLabel(raw: String): Boolean {
        val combined = raw.lowercase(Locale.ROOT)
        if (LIKE_EXCLUDE_KEYWORDS.any { combined.contains(it) }) return false
        return LIKE_INCLUDE_KEYWORDS.any { combined.contains(it) }
    }

    protected open fun interpretShuffleText(combined: String, extras: Bundle?): Boolean? {
        if (extras != null) {
            for (key in SHUFFLE_BOOL_EXTRAS) {
                if (extras.containsKey(key)) return extras.getBoolean(key)
            }
            for (key in SHUFFLE_INT_EXTRAS) {
                if (extras.containsKey(key)) return extras.getInt(key, 0) != 0
            }
        }
        val lower = combined.lowercase(Locale.ROOT)
        if (lower.contains("shuffle is on") || lower.contains("shuffle_enabled") || lower.contains("shuffle enabled")) {
            return true
        }
        if (lower.contains("shuffle is off") || lower.contains("shuffle_disabled") || lower.contains("shuffle disabled")) {
            return false
        }
        // Standard action labels ("Turn shuffle off", "Disable shuffle", "Shuffle Off") indicate shuffle is currently ON
        if (SHUFFLE_ACTION_TURN_OFF_KEYWORDS.any { lower.contains(it) }) {
            return true
        }
        // Standard action labels ("Turn shuffle on", "Enable shuffle", "Shuffle On") indicate shuffle is currently OFF
        if (SHUFFLE_ACTION_TURN_ON_KEYWORDS.any { lower.contains(it) }) {
            return false
        }
        return null
    }

    protected open fun interpretShuffleIconName(iconName: String?): Boolean? {
        val lower = iconName?.lowercase(Locale.ROOT) ?: return null
        if (lower.contains("_off") || lower.contains("inactive") || lower.contains("disabled") || lower.contains("unselected")) {
            return false
        }
        if (lower.contains("_on") || lower.contains("active") || lower.contains("enabled") || lower.contains("selected")) {
            return true
        }
        return null
    }

    protected open fun interpretLikeText(combined: String, extras: Bundle?): Boolean? {
        if (extras != null) {
            for (key in LIKE_BOOL_EXTRAS) {
                if (extras.containsKey(key)) return extras.getBoolean(key)
            }
        }
        val lower = combined.lowercase(Locale.ROOT)
        if (LIKED_INDICATORS.any { lower.contains(it) }) return true
        if (UNLIKED_INDICATORS.any { lower.contains(it) }) return false
        return null
    }

    protected open fun interpretLikeIconName(iconName: String?): Boolean? {
        val lower = iconName?.lowercase(Locale.ROOT) ?: return null
        if (LIKE_ICON_UNLIKED_KEYWORDS.any { lower.contains(it) }) return false
        if (LIKE_ICON_LIKED_KEYWORDS.any { lower.contains(it) }) return true
        return null
    }

    protected fun extractShuffleFromExtras(extras: Bundle?): Boolean? {
        if (extras == null) return null
        for (key in SESSION_SHUFFLE_INT_EXTRAS) {
            if (extras.containsKey(key)) return extras.getInt(key, 0) != 0
        }
        for (key in SESSION_SHUFFLE_BOOL_EXTRAS) {
            if (extras.containsKey(key)) return extras.getBoolean(key)
        }
        return null
    }

    protected fun resolveIconEntryName(context: Context?, packageName: String?, iconResId: Int): String? {
        if (context == null || packageName.isNullOrBlank() || iconResId == 0) return null
        return try {
            context.packageManager.getResourcesForApplication(packageName).getResourceEntryName(iconResId)
        } catch (_: Exception) {
            null
        }
    }

    protected fun getNotificationActionIconResId(action: Notification.Action): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val icon = action.getIcon()
                if (icon?.type == Icon.TYPE_RESOURCE) icon.resId else 0
            } else {
                @Suppress("DEPRECATION")
                action.icon
            }
        } catch (_: Exception) {
            0
        }
    }

    companion object {
        private val SESSION_SHUFFLE_INT_EXTRAS = listOf(
            "android.support.v4.media.session.SHUFFLE_MODE",
            "androidx.media3.session.SHUFFLE_MODE",
            "shuffle_mode",
            "shuffleMode"
        )
        private val SESSION_SHUFFLE_BOOL_EXTRAS = listOf("shuffle", "is_shuffled", "shuffled")
        private val SHUFFLE_BOOL_EXTRAS = listOf("is_shuffled", "shuffled", "shuffle", "selected", "checked", "enabled")
        private val SHUFFLE_INT_EXTRAS = listOf(
            "shuffle_mode",
            "shuffleMode",
            "android.support.v4.media.session.SHUFFLE_MODE"
        )
        private val SHUFFLE_ACTION_TURN_OFF_KEYWORDS = listOf(
            "turn_shuffle_off",
            "turn shuffle off",
            "disable_shuffle",
            "disable shuffle",
            "shuffle_off",
            "shuffle off",
            "shuffle_mode_off",
            "shuffle mode off",
            "shuffle_none",
            "shuffle none",
            "unshuffle"
        )
        private val SHUFFLE_ACTION_TURN_ON_KEYWORDS = listOf(
            "turn_shuffle_on",
            "turn shuffle on",
            "enable_shuffle",
            "enable shuffle",
            "shuffle_on",
            "shuffle on",
            "shuffle_mode_on",
            "shuffle mode on",
            "shuffle_all",
            "shuffle all"
        )
        private val LIKE_EXCLUDE_KEYWORDS = listOf(
            "bookmark",
            "queue",
            "playlist",
            "chapter",
            "dislike",
            "thumb_down",
            "thumbs_down",
            "thumb down",
            "thumbs down",
            "thumbdown",
            "thumbsdown"
        )
        private val LIKE_INCLUDE_KEYWORDS = listOf(
            "add_to_collection",
            "remove_from_collection",
            "add_to_your_library",
            "remove_from_your_library",
            "add_to_my_music",
            "remove_from_my_music",
            "collection",
            "your_library",
            "library",
            "my_music",
            "save",
            "unsave",
            "like",
            "unlike",
            "heart",
            "unheart",
            "favorite",
            "favourite",
            "thumb_up",
            "thumbs_up",
            "thumb up",
            "thumbs up",
            "thumbup",
            "thumbsup",
            "star",
            "love"
        )
        private val LIKE_BOOL_EXTRAS = listOf(
            "is_liked",
            "liked",
            "is_favorite",
            "favorite",
            "saved",
            "selected",
            "checked"
        )
        private val LIKED_INDICATORS = listOf(
            "remove_from_collection",
            "remove from collection",
            "remove_from_your_library",
            "remove from your library",
            "remove_from_library",
            "remove from library",
            "remove_from_my_music",
            "remove from my music",
            "remove from liked",
            "remove_favorite",
            "remove_like",
            "in_library",
            "in library",
            "added_to_library",
            "added to library",
            "library_check",
            "library_added",
            "thumb_up_on",
            "thumbs_up_on",
            "thumb_up_selected",
            "thumbs_up_selected",
            "favorite_on",
            "favourite_on",
            "heart_on",
            "like_on",
            "unsave",
            "unlike",
            "unheart",
            "unfavorite",
            "unfavourite",
            "in_collection",
            "in_my_music",
            "already_liked",
            "liked",
            "hearted",
            "favorited",
            "favourited",
            "loved",
            "saved"
        )
        private val UNLIKED_INDICATORS = listOf(
            "add_to_collection",
            "add to collection",
            "add_to_your_library",
            "add to your library",
            "add_to_library",
            "add to library",
            "library_add",
            "add_to_my_music",
            "add to my music",
            "add to liked",
            "add_favorite",
            "add_like",
            "thumb_up_off",
            "thumbs_up_off",
            "favorite_off",
            "favourite_off",
            "heart_off",
            "like_off"
        )
        private val LIKE_ICON_UNLIKED_KEYWORDS = listOf(
            "outline",
            "border",
            "unfilled",
            "unselected",
            "inactive",
            "_off",
            "empty",
            "hollow",
            "unliked",
            "unhearted",
            "unsaved",
            "_no",
            "_false",
            "_add",
            "add_",
            "plus"
        )
        private val LIKE_ICON_LIKED_KEYWORDS = listOf(
            "filled",
            "solid",
            "selected",
            "active",
            "_on",
            "liked",
            "hearted",
            "favorited",
            "favourited",
            "saved",
            "full",
            "check",
            "added",
            "in_library",
            "starred",
            "_yes",
            "_true"
        )
    }
}
