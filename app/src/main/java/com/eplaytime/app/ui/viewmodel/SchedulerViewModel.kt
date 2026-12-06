package com.eplaytime.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.eplaytime.app.data.dao.PlaylistDao
import com.eplaytime.app.data.dao.ScheduledTaskDao
import com.eplaytime.app.data.model.ScheduledTask
import com.eplaytime.app.data.model.Song
import com.eplaytime.app.util.AlarmScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import androidx.core.content.ContextCompat
import com.eplaytime.app.service.MusicService
import com.eplaytime.app.service.SchedulePlaybackState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

data class ScheduledPlaylistOption(
    val id: Long,
    val name: String,
    val songs: List<Song>
)

/**
 * SchedulerViewModel - Manages scheduled playback tasks
 */
@HiltViewModel
class SchedulerViewModel @Inject constructor(
    private val taskDao: ScheduledTaskDao,
    private val playlistDao: PlaylistDao,
    @ApplicationContext context: Context
) : ViewModel() {

    private val appContext = context.applicationContext
    val playbackStatus = SchedulePlaybackState.status
    private var previewRequest = 0
    private var previewTaskId: Long? = null
    private val _previewRequested = MutableStateFlow(false)
    val previewRequested = _previewRequested.asStateFlow()
    private val _message = MutableStateFlow("")
    val message = _message.asStateFlow()

    private val alarmScheduler = AlarmScheduler(context)

    private val _tasks = MutableStateFlow<List<ScheduledTask>>(emptyList())
    val tasks: StateFlow<List<ScheduledTask>> = _tasks.asStateFlow()

    private val _playlists = MutableStateFlow<List<ScheduledPlaylistOption>>(emptyList())
    val playlists: StateFlow<List<ScheduledPlaylistOption>> = _playlists.asStateFlow()

    private val _selectedHour = MutableStateFlow(8)
    val selectedHour: StateFlow<Int> = _selectedHour.asStateFlow()

    private val _selectedMinute = MutableStateFlow(0)
    val selectedMinute: StateFlow<Int> = _selectedMinute.asStateFlow()

    init {
        loadTasks()
        loadPlaylists()
        viewModelScope.launch {
            var sawPreview = false
            playbackStatus.collect { status ->
                if (status.isPreview) sawPreview = true
                else if (sawPreview) { _previewRequested.value = false; previewTaskId = null; sawPreview = false }
            }
        }
    }

    /**
     * Load all scheduled tasks
     */
    private fun loadTasks() {
        viewModelScope.launch {
            taskDao.getAllTasks().collect { taskList ->
                _tasks.value = taskList
            }
        }
    }

    private fun loadPlaylists() {
        viewModelScope.launch {
            playlistDao.getAllPlaylists().collect { list ->
                _playlists.value = list.mapNotNull { playlist ->
                    val songs = playlistDao.getPlaylistItemsDirect(playlist.id).map { item ->
                        Song(
                            id = item.songId,
                            title = item.title,
                            artist = item.artist,
                            album = item.album,
                            uri = item.songUri,
                            duration = item.duration,
                            albumArtUri = item.albumArtUri
                        )
                    }
                    if (songs.isEmpty()) null else ScheduledPlaylistOption(playlist.id, playlist.name, songs)
                }
            }
        }
    }

    /**
     * Create a new scheduled task
     */
    fun createTask(
        contentType: String,
        contentUris: List<String>,
        contentTitle: String,
        hour: Int,
        minute: Int,
        targetVolume: Float,
        repeatDays: String,
        stopAfterMinutes: Int,
        fadeInSeconds: Int,
        fadeOutSeconds: Int
    ) {
        viewModelScope.launch {
            val firstUri = contentUris.firstOrNull().orEmpty()
            val task = ScheduledTask(
                songUri = firstUri,
                songTitle = contentTitle,
                hour = hour,
                minute = minute,
                isEnabled = true,
                targetVolume = targetVolume,
                repeatDays = repeatDays,
                contentType = contentType,
                contentUris = contentUris.joinToString("\n"),
                stopAfterMinutes = stopAfterMinutes,
                fadeInSeconds = fadeInSeconds,
                fadeOutSeconds = fadeOutSeconds
            )

            val taskId = taskDao.insertTask(task)
            val insertedTask = task.copy(id = taskId)

            // Schedule the alarm
            persistScheduleResult(insertedTask, alarmScheduler.scheduleAlarm(insertedTask))
        }
    }

    /**
     * Delete a task
     */
    fun deleteTask(task: ScheduledTask) {
        viewModelScope.launch {
            // Cancel alarm first
            alarmScheduler.cancelAlarm(task)
            if (playbackStatus.value.taskId == task.id) {
                appContext.startService(MusicService.stopScheduleIntent(appContext, task.id))
                val stopped = runCatching { withTimeout(5000) { playbackStatus.first { it.taskId != task.id } } }.isSuccess
                if (!stopped) { _message.value = "Stop playback before deleting this schedule."; return@launch }
            }
            // Then delete from database
            taskDao.deleteTask(task)
        }
    }

    /**
     * Toggle task enabled/disabled
     */
    fun toggleTask(task: ScheduledTask) {
        viewModelScope.launch {
            val updatedTask = task.copy(isEnabled = !task.isEnabled)
            taskDao.toggleTask(updatedTask.id, updatedTask.isEnabled)

            if (updatedTask.isEnabled) {
                persistScheduleResult(updatedTask, alarmScheduler.scheduleAlarm(updatedTask))
            } else {
                alarmScheduler.cancelAlarm(updatedTask)
            }
        }
    }

    /**
     * Update an existing task
     */
    fun updateTask(
        task: ScheduledTask,
        contentType: String,
        contentUris: List<String>,
        contentTitle: String,
        hour: Int,
        minute: Int,
        targetVolume: Float,
        repeatDays: String,
        stopAfterMinutes: Int,
        fadeInSeconds: Int,
        fadeOutSeconds: Int
    ) {
        viewModelScope.launch {
            if (playbackStatus.value.taskId == task.id) {
                _message.value = "Stop this session before editing its schedule."
                return@launch
            }
            // Create updated task object
            val firstUri = contentUris.firstOrNull().orEmpty()
            val updatedTask = task.copy(
                songUri = firstUri,
                songTitle = contentTitle,
                hour = hour,
                minute = minute,
                isEnabled = true, // Re-enable on edit? Usually yes.
                targetVolume = targetVolume,
                repeatDays = repeatDays,
                contentType = contentType,
                contentUris = contentUris.joinToString("\n"),
                stopAfterMinutes = stopAfterMinutes,
                fadeInSeconds = fadeInSeconds,
                fadeOutSeconds = fadeOutSeconds
            )

            // Update DB
            if (taskDao.updateTask(updatedTask) == 0) {
                _message.value = "This session has started. Stop playback before editing."
                return@launch
            }
            alarmScheduler.cancelAlarm(task)

            // Schedule new alarm
            persistScheduleResult(updatedTask, alarmScheduler.scheduleAlarm(updatedTask))
        }
    }

    private suspend fun persistScheduleResult(task: ScheduledTask, nextRunAt: Long?) {
        if (nextRunAt == null) {
            taskDao.updateSchedulingState(task.id, 0, "NEEDS_PERMISSION")
        } else {
            taskDao.updateSchedulingState(task.id, nextRunAt, "READY")
        }
    }

    /**
     * Update selected time
     */
    fun updateTime(hour: Int, minute: Int) {
        _selectedHour.value = hour
        _selectedMinute.value = minute
    }

    fun preview(songs: List<com.eplaytime.app.data.model.Song>, volume: Float, fadeIn: Int, fadeOut: Int) {
        if (songs.isEmpty()) return
        _previewRequested.value = true
        _message.value = ""
        val request = ++previewRequest
        viewModelScope.launch {
            val task = ScheduledTask(songUri = songs.first().uri, songTitle = songs.first().title,
                hour = 0, minute = 0, isEnabled = false, targetVolume = volume,
                contentUris = songs.joinToString("\n") { it.uri }, fadeInSeconds = fadeIn,
                fadeOutSeconds = fadeOut, isPreview = true)
            val id = taskDao.insertTask(task)
            if (request != previewRequest) { taskDao.deleteTaskById(id); return@launch }
            previewTaskId = id
            runCatching { ContextCompat.startForegroundService(appContext, MusicService.scheduleIntent(appContext, id)) }
                .onFailure {
                    taskDao.deleteTaskById(id)
                    _message.value = "Preview could not start. Please try again."
                    _previewRequested.value = false
                }
        }
    }

    fun stopPreview() {
        ++previewRequest
        _previewRequested.value = false
        val id = previewTaskId ?: playbackStatus.value.takeIf { it.isPreview }?.taskId
        if (id != null) {
            ContextCompat.startForegroundService(appContext, MusicService.stopScheduleIntent(appContext, id))
        }
        previewTaskId = null
    }

    fun stopActiveSession(taskId: Long) {
        if (taskId < 0) return
        ContextCompat.startForegroundService(appContext, MusicService.stopScheduleIntent(appContext, taskId))
    }
}
