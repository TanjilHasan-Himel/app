package com.eplaytime.app.util

import kotlin.math.roundToInt

/** Pure timing/volume rules shared by scheduled playback and its preview. */
object ScheduledPlaybackPolicy {
    fun targetIndex(volume: Float, maxIndex: Int): Int {
        require(volume.isFinite() && volume in 0f..1f)
        require(maxIndex > 0)
        return (volume * maxIndex).roundToInt().coerceIn(0, maxIndex)
    }

    fun gain(playedMs: Long, fadeInMs: Long, remainingMs: Long?, fadeOutMs: Long): Float {
        val fadeIn = if (fadeInMs <= 0) 1f else (playedMs.toFloat() / fadeInMs).coerceIn(0f, 1f)
        val fadeOut = if (fadeOutMs <= 0 || remainingMs == null) 1f
            else (remainingMs.toFloat() / fadeOutMs).coerceIn(0f, 1f)
        return minOf(fadeIn, fadeOut)
    }

    fun remainingMs(deadlineMs: Long, nowMs: Long, finalItemRemainingMs: Long?): Long? =
        listOfNotNull((deadlineMs - nowMs).takeIf { deadlineMs > 0 }, finalItemRemainingMs)
            .minOrNull()?.coerceAtLeast(0)

    fun canRecover(lastRunMs: Long, deadlineMs: Long, attempts: Int, nowMs: Long): Boolean =
        attempts < 2 && lastRunMs > 0 && nowMs >= lastRunMs &&
            nowMs - lastRunMs < 2 * 60 * 60_000L && (deadlineMs == 0L || nowMs < deadlineMs)

    fun shouldRestore(original: Int, applied: Int, current: Int, sameOutputs: Boolean): Boolean =
        original >= 0 && applied >= 0 && current == applied && sameOutputs

    fun isLocalContent(uri: String): Boolean =
        uri.startsWith("content://") && uri.length <= 4096 && uri.none { it == '\n' || it == '\r' }
}
