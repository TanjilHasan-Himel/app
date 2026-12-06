package com.eplaytime.app.data.dao

import androidx.room.*
import com.eplaytime.app.data.model.ScheduledTask
import kotlinx.coroutines.flow.Flow

/**
 * DAO for scheduled tasks
 */
@Dao
interface ScheduledTaskDao {

    @Query("SELECT * FROM scheduled_tasks WHERE isPreview = 0 ORDER BY hour, minute")
    fun getAllTasks(): Flow<List<ScheduledTask>>

    @Query("SELECT * FROM scheduled_tasks WHERE isEnabled = 1 AND isPreview = 0 ORDER BY hour, minute")
    fun getEnabledTasks(): Flow<List<ScheduledTask>>

    @Query("SELECT * FROM scheduled_tasks WHERE id = :taskId")
    suspend fun getTaskById(taskId: Long): ScheduledTask?

    @Query(
        """SELECT * FROM scheduled_tasks
           WHERE activeCycleId != '' AND lastResult IN ('STARTING', 'PLAYING', 'INTERRUPTED')
           ORDER BY lastRunAt DESC LIMIT 1"""
    )
    suspend fun getRecoverableTask(): ScheduledTask?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: ScheduledTask): Long

    suspend fun updateTask(task: ScheduledTask) = updateDefinition(task.id, task.songUri, task.songTitle,
        task.hour, task.minute, task.isEnabled, task.targetVolume, task.repeatDays, task.contentType,
        task.contentUris, task.stopAfterMinutes, task.fadeInSeconds, task.fadeOutSeconds)

    @Query("""UPDATE scheduled_tasks SET songUri = :uri, songTitle = :title, hour = :hour,
        minute = :minute, isEnabled = :enabled, targetVolume = :volume, repeatDays = :days,
        contentType = :type, contentUris = :uris, stopAfterMinutes = :stop,
        fadeInSeconds = :fadeIn, fadeOutSeconds = :fadeOut WHERE id = :id AND activeCycleId = ''""")
    suspend fun updateDefinition(id: Long, uri: String, title: String, hour: Int, minute: Int,
        enabled: Boolean, volume: Float, days: String, type: String, uris: String,
        stop: Int, fadeIn: Int, fadeOut: Int): Int

    @Delete
    suspend fun deleteTask(task: ScheduledTask)

    @Query("DELETE FROM scheduled_tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: Long)

    @Query("UPDATE scheduled_tasks SET isEnabled = :enabled WHERE id = :taskId")
    suspend fun toggleTask(taskId: Long, enabled: Boolean)

    @Query(
        """UPDATE scheduled_tasks SET lastRunAt = :runAt, lastResult = :result,
           activeCycleId = :cycleId, activeTrackIndex = :trackIndex,
           recoveryAttempts = :recoveryAttempts WHERE id = :taskId"""
    )
    suspend fun updateRunState(
        taskId: Long,
        runAt: Long,
        result: String,
        cycleId: String,
        trackIndex: Int,
        recoveryAttempts: Int
    )

    @Query("UPDATE scheduled_tasks SET originalSystemVolume = :volume WHERE id = :taskId")
    suspend fun updateOriginalSystemVolume(taskId: Long, volume: Int)

    @Query("""UPDATE scheduled_tasks SET nextRunAt = :nextRunAt,
        lastResult = CASE WHEN activeCycleId = '' THEN :result ELSE lastResult END WHERE id = :taskId""")
    suspend fun updateSchedulingState(taskId: Long, nextRunAt: Long, result: String)

    @Query("""UPDATE scheduled_tasks SET activeCycleId = :cycle, lastRunAt = :runAt,
        lastResult = 'STARTING', originalSystemVolume = :original, appliedSystemVolume = :applied,
        volumeRouteKey = :route, activeTrackIndex = :track, activePositionMs = :position,
        fadePlayedMs = :played, sessionStartedAtMs = :started, stopAtEpochMs = :deadline,
        recoveryAttempts = :attempts WHERE id = :id""")
    suspend fun beginSession(id: Long, cycle: String, runAt: Long, original: Int, applied: Int,
        route: String, track: Int, position: Long, played: Long, started: Long, deadline: Long, attempts: Int)

    @Query("""UPDATE scheduled_tasks SET activeTrackIndex = :track, activePositionMs = :position,
        fadePlayedMs = :played, sessionStartedAtMs = :started, stopAtEpochMs = :deadline,
        appliedSystemVolume = :applied, lastResult = CASE WHEN :started > 0 THEN 'PLAYING' ELSE 'STARTING' END
        WHERE id = :id AND activeCycleId = :cycle""")
    suspend fun checkpointSession(id: Long, cycle: String, track: Int, position: Long, played: Long,
        started: Long, deadline: Long, applied: Int)

    @Query("""UPDATE scheduled_tasks SET lastResult = :result, activeCycleId = '',
        originalSystemVolume = CASE WHEN :clearOriginal THEN -1 ELSE originalSystemVolume END,
        activePositionMs = 0, fadePlayedMs = 0, sessionStartedAtMs = 0, stopAtEpochMs = 0,
        recoveryAttempts = 0 WHERE id = :id AND activeCycleId = :cycle""")
    suspend fun finishSession(id: Long, cycle: String, result: String, clearOriginal: Boolean)
}
