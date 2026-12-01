package com.droid.mediawidget.domain.adapters

import android.app.Notification
import android.content.Context
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.support.v4.media.session.MediaControllerCompat
import com.droid.mediawidget.model.AudioSource

/**
 * Isolated per-source capability and media session adapter.
 * All app-specific shuffle, like/rating, skip, and wake behavior lives behind this interface
 * so changes for one audio app never leak into or break another.
 */
interface MediaSourceAdapter {
    val source: AudioSource
    val supportsShuffleCapability: Boolean
    val supportsLikeCapability: Boolean
    val preferNativeSkipAction: Boolean
    val wakeTimeoutMs: Long
        get() = DEFAULT_WAKE_TIMEOUT_MS

    val adapterName: String
        get() = this::class.java.simpleName.ifBlank { "MediaSourceAdapter" }

    fun detectShuffleState(
        controller: MediaController,
        compat: MediaControllerCompat?,
        notifActions: List<Notification.Action>,
        context: Context?
    ): Boolean?

    fun detectCanShuffle(
        controller: MediaController,
        compat: MediaControllerCompat?,
        notifActions: List<Notification.Action>,
        detectedState: Boolean?
    ): Boolean

    fun findShuffleCustomAction(state: PlaybackState?): PlaybackState.CustomAction?

    fun findShuffleNotificationAction(notifActions: List<Notification.Action>): Notification.Action?

    fun detectLikeState(
        controller: MediaController,
        notifActions: List<Notification.Action>,
        context: Context?
    ): Boolean?

    fun detectCanLike(
        controller: MediaController,
        notifActions: List<Notification.Action>,
        detectedState: Boolean?
    ): Boolean

    fun findLikeCustomAction(state: PlaybackState?): PlaybackState.CustomAction?

    fun findLikeNotificationAction(notifActions: List<Notification.Action>): Notification.Action?

    fun preferredRatingType(controller: MediaController): Int

    companion object {
        const val DEFAULT_WAKE_TIMEOUT_MS = 2_500L
    }
}
