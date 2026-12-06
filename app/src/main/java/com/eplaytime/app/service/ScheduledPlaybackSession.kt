package com.eplaytime.app.service

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.eplaytime.app.data.dao.ScheduledTaskDao
import com.eplaytime.app.data.model.ScheduledTask
import com.eplaytime.app.util.ScheduledPlaybackPolicy as Policy
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.core.net.toUri
import java.util.UUID

data class SchedulePlaybackStatus(
    val taskId: Long = -1,
    val isPreview: Boolean = false,
    val effectivePercent: Int = -1,
    val message: String = "",
    val gain: Float = 1f
)

object SchedulePlaybackState {
    internal val mutableStatus = MutableStateFlow(SchedulePlaybackStatus())
    val status = mutableStatus.asStateFlow()
    val isActive get() = status.value.taskId >= 0
}

/** Owns the single service player's scheduled envelope, deadline and volume restoration. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ScheduledPlaybackSession(
    private val context: Context,
    private val player: ExoPlayer,
    private val dao: ScheduledTaskDao,
    private val scope: CoroutineScope,
    private val onFinished: () -> Unit
) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mutex = Mutex()
    private var task: ScheduledTask? = null
    private var loop: Job? = null
    val isActive get() = task != null

    fun start(taskId: Long) = scope.launch {
        mutex.withLock {
            val saved = dao.getTaskById(taskId) ?: run { onFinished(); return@withLock }
            if (task?.id == taskId) return@withLock
            finishLocked("REPLACED", stopPlayer = true, notify = false)
            try { begin(saved, recovery = false) }
            catch (error: Exception) {
                if (error is CancellationException) throw error
                android.util.Log.e("ScheduledPlayback", "Unable to start scheduled session", error)
                if (isActive) finishLocked("FAILED", true) else {
                    player.volume = 1f
                    SchedulePlaybackState.mutableStatus.value = SchedulePlaybackStatus(message = "Playback could not start.")
                    onFinished()
                }
            }
        }
    }

    fun recover() = scope.launch {
        mutex.withLock {
            if (isActive) return@withLock
            val saved = dao.getRecoverableTask()
            if (saved == null) { onFinished(); return@withLock }
            if (saved.isPreview || saved.volumeRouteKey.isBlank() || !Policy.canRecover(
                    saved.lastRunAt, saved.stopAtEpochMs, saved.recoveryAttempts, System.currentTimeMillis()
                )) {
                task = saved
                finishLocked("INTERRUPTED", stopPlayer = true)
            } else begin(saved, recovery = true)
        }
    }

    fun stop(result: String = "STOPPED", stopPlayer: Boolean = true, expectedTaskId: Long = -1) = scope.launch {
        mutex.withLock {
            if (task == null) task = if (expectedTaskId >= 0) dao.getTaskById(expectedTaskId) else dao.getRecoverableTask()
            if (expectedTaskId >= 0 && task?.id != expectedTaskId) return@withLock
            if (task == null) onFinished() else finishLocked(result, stopPlayer)
        }
    }

    fun onQueueChanged() {
        val current = task ?: return
        if (player.currentMediaItem?.mediaId?.startsWith("schedule:${current.activeCycleId}:") != true) {
            stop("REPLACED", stopPlayer = false)
        }
    }

    private suspend fun begin(saved: ScheduledTask, recovery: Boolean) {
        val uris = saved.contentUris.lineSequence().filter(String::isNotBlank).toList()
            .ifEmpty { listOf(saved.songUri) }
        if (!saved.targetVolume.isFinite() || saved.targetVolume !in 0f..1f ||
            saved.fadeInSeconds !in 0..60 || saved.fadeOutSeconds !in 0..60 ||
            saved.stopAfterMinutes !in 0..1440 || uris.isEmpty() || uris.size > 10_000 ||
            uris.any { !Policy.isLocalContent(it) }) {
            task = saved
            finishLocked("FAILED", true)
            return
        }
        val readable = withContext(Dispatchers.IO) {
            uris.mapIndexedNotNull { index, uri ->
                runCatching { context.contentResolver.openAssetFileDescriptor(uri.toUri(), "r")
                    ?.use { index to uri } }.getOrNull()
            }
        }
        if (readable.isEmpty()) { task = saved; finishLocked("MISSING_CONTENT", true); return }

        // Silence the old queue before touching the shared media volume.
        SchedulePlaybackState.mutableStatus.value = SchedulePlaybackStatus(saved.id, saved.isPreview, gain = 0f)
        player.volume = 0f
        player.stop()
        player.clearMediaItems()
        val original = if (recovery) saved.originalSystemVolume else audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val target = Policy.targetIndex(saved.targetVolume, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        val cycle = if (recovery) saved.activeCycleId else UUID.randomUUID().toString()
        var current = saved.copy(
            activeCycleId = cycle,
            lastRunAt = if (recovery) saved.lastRunAt else System.currentTimeMillis(),
            lastResult = "STARTING",
            originalSystemVolume = original,
            appliedSystemVolume = if (recovery && (saved.appliedSystemVolume < 0 ||
                audio.getStreamVolume(AudioManager.STREAM_MUSIC) != saved.appliedSystemVolume ||
                outputKey() != saved.volumeRouteKey)) -1 else target,
            volumeRouteKey = if (recovery) saved.volumeRouteKey else outputKey(),
            activeTrackIndex = if (recovery) saved.activeTrackIndex else 0,
            activePositionMs = if (recovery) saved.activePositionMs else 0,
            fadePlayedMs = if (recovery) saved.fadePlayedMs else 0,
            sessionStartedAtMs = if (recovery) saved.sessionStartedAtMs else 0,
            stopAtEpochMs = if (recovery) saved.stopAtEpochMs else 0,
            recoveryAttempts = if (recovery) saved.recoveryAttempts + 1 else 0
        )
        // The original and intended override are durable before any system volume change.
        dao.beginSession(current.id, cycle, current.lastRunAt, original, current.appliedSystemVolume,
            current.volumeRouteKey, current.activeTrackIndex, current.activePositionMs,
            current.fadePlayedMs, current.sessionStartedAtMs, current.stopAtEpochMs, current.recoveryAttempts)
        task = current
        if (!saved.isPreview && saved.repeatDays.isBlank()) dao.toggleTask(saved.id, false)
        try {
            if (current.appliedSystemVolume >= 0 && !audio.isVolumeFixed) {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            }
            val effective = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            current = current.copy(appliedSystemVolume = if (current.appliedSystemVolume < 0) -1 else effective)
            task = current
            dao.checkpointSession(current.id, cycle, current.activeTrackIndex, current.activePositionMs,
                current.fadePlayedMs, current.sessionStartedAtMs, current.stopAtEpochMs, current.appliedSystemVolume)
            SchedulePlaybackState.mutableStatus.value = SchedulePlaybackStatus(
                current.id, current.isPreview,
                (effective * 100f / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).toInt(),
                if (effective != target || audio.isVolumeFixed) "Your device has limited the playback volume." else "",
                gain = 0f
            )
            val items = readable.map { (index, uri) -> MediaItem.Builder()
                .setMediaId("schedule:$cycle:$index").setUri(uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(saved.songTitle)
                    .setArtist(if (saved.isPreview) "Playback preview" else "Scheduled playback").build()).build() }
            val restoredIndex = readable.indexOfFirst { it.first >= current.activeTrackIndex }.coerceAtLeast(0)
            player.repeatMode = Player.REPEAT_MODE_OFF
            player.shuffleModeEnabled = false
            val position = if (readable[restoredIndex].first == current.activeTrackIndex)
                current.activePositionMs.coerceIn(0, 24 * 60 * 60_000L) else 0
            player.setMediaItems(items, restoredIndex, position)
            player.volume = Policy.gain(current.fadePlayedMs, current.fadeInSeconds * 1000L, null, 0)
            player.prepare()
            player.play()
            runEnvelope(cycle)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            android.util.Log.e("ScheduledPlayback", "Unable to prepare scheduled session", error)
            SchedulePlaybackState.mutableStatus.value = SchedulePlaybackStatus(message = "Playback could not start. Check your audio settings and selected music.")
            finishLocked("FAILED", true)
        }
    }

    private fun runEnvelope(cycle: String) {
        loop = scope.launch {
            var lastTick = SystemClock.elapsedRealtime()
            var wasPlaying = false
            var lastCheckpoint = 0L
            val prepareAt = lastTick
            try {
                while (isActive && task?.activeCycleId == cycle) {
                    val current = task ?: break
                    val now = System.currentTimeMillis()
                    val tick = SystemClock.elapsedRealtime()
                    val playing = player.isPlaying
                    var updated = current
                    if (playing && current.sessionStartedAtMs == 0L) {
                        val duration = if (current.isPreview) 30_000L else current.stopAfterMinutes * 60_000L
                        updated = updated.copy(sessionStartedAtMs = now,
                            stopAtEpochMs = if (duration > 0) now + duration else 0)
                        lastCheckpoint = 0
                    }
                    if (playing && wasPlaying) updated = updated.copy(
                        fadePlayedMs = updated.fadePlayedMs + (tick - lastTick).coerceIn(0, 500))
                    val sameOutputs = outputKey() == updated.volumeRouteKey
                    if (updated.appliedSystemVolume >= 0 &&
                        (!sameOutputs || audio.getStreamVolume(AudioManager.STREAM_MUSIC) != updated.appliedSystemVolume)) {
                        updated = updated.copy(appliedSystemVolume = -1)
                    }
                    val finalRemaining = if (player.currentMediaItemIndex == player.mediaItemCount - 1 &&
                        player.duration != C.TIME_UNSET && player.duration > 0) {
                        ((player.duration - player.currentPosition).coerceAtLeast(0) /
                            player.playbackParameters.speed).toLong()
                    } else null
                    val remaining = Policy.remainingMs(updated.stopAtEpochMs, now, finalRemaining)
                    val gain = Policy.gain(updated.fadePlayedMs, updated.fadeInSeconds * 1000L,
                        remaining, updated.fadeOutSeconds * 1000L)
                    player.volume = gain
                    SchedulePlaybackState.mutableStatus.value = SchedulePlaybackState.status.value.copy(gain = gain)
                    val originalIndex = player.currentMediaItem?.mediaId?.substringAfterLast(':')?.toIntOrNull() ?: 0
                    updated = updated.copy(activeTrackIndex = originalIndex,
                        activePositionMs = player.currentPosition.coerceAtLeast(0))
                    task = updated
                    if (tick - lastCheckpoint >= 2000) {
                        dao.checkpointSession(updated.id, cycle, updated.activeTrackIndex, updated.activePositionMs,
                            updated.fadePlayedMs, updated.sessionStartedAtMs, updated.stopAtEpochMs, updated.appliedSystemVolume)
                        lastCheckpoint = tick
                    }
                    if (updated.stopAtEpochMs > 0 && now >= updated.stopAtEpochMs) {
                        mutex.withLock { finishLocked("COMPLETED", true) }
                        break
                    }
                    if (updated.sessionStartedAtMs == 0L && tick - prepareAt > 30_000) {
                        mutex.withLock { finishLocked("FAILED", true) }
                        break
                    }
                    wasPlaying = playing
                    lastTick = tick
                    delay(50)
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                android.util.Log.e("ScheduledPlayback", "Scheduled session interrupted", error)
                mutex.withLock { finishLocked("FAILED", true) }
            }
        }
    }

    private suspend fun finishLocked(result: String, stopPlayer: Boolean, notify: Boolean = true) {
        val current = task ?: return
        task = null
        loop?.cancel()
        loop = null
        withContext(NonCancellable) {
            if (stopPlayer) { player.volume = 0f; player.stop(); player.clearMediaItems() }
            val restored = restoreVolume(current)
            player.volume = 1f
            dao.finishSession(current.id, current.activeCycleId, if (restored) result else "RESTORE_PENDING",
                clearOriginal = restored)
            if (current.isPreview && restored) dao.deleteTaskById(current.id)
            SchedulePlaybackState.mutableStatus.value = SchedulePlaybackStatus(
                message = if (!restored) "Playback stopped. Your previous volume could not be restored." else "")
            if (notify) onFinished()
        }
    }

    private fun restoreVolume(current: ScheduledTask): Boolean {
        return runCatching {
            if (Policy.shouldRestore(current.originalSystemVolume, current.appliedSystemVolume,
                    audio.getStreamVolume(AudioManager.STREAM_MUSIC), outputKey() == current.volumeRouteKey)) {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, current.originalSystemVolume, 0)
                check(audio.getStreamVolume(AudioManager.STREAM_MUSIC) == current.originalSystemVolume)
            }
            true
        }.getOrDefault(false)
    }

    // Conservative ownership check: a connected-output change must never overwrite a new route.
    private fun outputKey(): String = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .map { "${it.type}:${it.id}" }.sorted().joinToString(",")

    fun close() {
        loop?.cancel()
        task?.let { restoreVolume(it) }
        task = null
        SchedulePlaybackState.mutableStatus.value = SchedulePlaybackStatus()
    }
}
