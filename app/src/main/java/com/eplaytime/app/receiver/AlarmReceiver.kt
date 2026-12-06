package com.eplaytime.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.eplaytime.app.data.database.PlayTimeDatabase
import com.eplaytime.app.service.MusicService
import com.eplaytime.app.util.AlarmScheduler
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.util.Calendar

/** Private AlarmManager/notification entry point; playback settings are always loaded from Room. */
class AlarmReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_SCHEDULED_PLAYBACK = "com.eplaytime.app.ACTION_SCHEDULED_PLAYBACK"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == MusicService.ACTION_STOP_ALARM) {
            ContextCompat.startForegroundService(context, MusicService.stopScheduleIntent(context))
            return
        }
        if (intent.action != ACTION_SCHEDULED_PLAYBACK) return
        val pending = goAsync()
        val wake = (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Audia:ScheduledPlayback")
        wake.acquire(10_000)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = PlayTimeDatabase.getDatabase(context).scheduledTaskDao()
                val task = dao.getTaskById(intent.getLongExtra(EXTRA_ALARM_ID, -1)) ?: return@launch
                if (!task.isEnabled || task.isPreview) return@launch
                val days = listOf("SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT")
                val today = days[Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1]
                if (task.repeatDays.isNotBlank() && today !in task.repeatDays.split(',')) return@launch
                if (task.repeatDays.isNotBlank()) {
                    AlarmScheduler(context).scheduleAlarm(task)?.let {
                        dao.updateSchedulingState(task.id, it, task.lastResult)
                    }
                }
                ContextCompat.startForegroundService(context, MusicService.scheduleIntent(context, task.id))
            } catch (error: Exception) {
                Log.e("AlarmReceiver", "Scheduled playback could not start", error)
            } finally {
                if (wake.isHeld) wake.release()
                pending.finish()
            }
        }
    }
}
