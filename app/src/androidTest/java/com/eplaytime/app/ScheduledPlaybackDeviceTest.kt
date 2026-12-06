package com.eplaytime.app

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.media.AudioManager
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.content.ContextCompat
import androidx.media3.session.SessionCommand
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import com.eplaytime.app.data.database.PlayTimeDatabase
import com.eplaytime.app.data.model.ScheduledTask
import com.eplaytime.app.service.MusicService
import com.eplaytime.app.service.SchedulePlaybackState
import com.eplaytime.app.util.ScheduledPlaybackPolicy
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

@androidx.test.filters.SdkSuppress(minSdkVersion = 29)
class ScheduledPlaybackDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun silentFixtureProvesTargetFadePauseAndPreviewStopRestoration() = withFixture(45) { context, uri, audio ->
        val original = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val dao = PlayTimeDatabase.getDatabase(context).scheduledTaskDao()
        var controller: MediaController? = null
        var taskId = -1L
        val trace = JSONArray()
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
            val id = runBlocking { dao.insertTask(ScheduledTask(songUri = uri, songTitle = "Audia volume test",
                hour = 0, minute = 0, isEnabled = false, isPreview = true, targetVolume = 0.56f,
                fadeInSeconds = 10, fadeOutSeconds = 20)) }
            taskId = id
            compose.runOnIdle { ContextCompat.startForegroundService(context, MusicService.scheduleIntent(context, id)) }
            val future = compose.runOnIdle { MediaController.Builder(context,
                SessionToken(context, ComponentName(context, MusicService::class.java))).buildAsync() }
            controller = future.get(10, TimeUnit.SECONDS)
            val player = controller!!
            compose.waitUntil(10_000) { compose.runOnIdle { player.isPlaying } }
            assertEquals(ScheduledPlaybackPolicy.targetIndex(0.56f, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)),
                audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            compose.waitUntil(5_000) { runBlocking { (dao.getTaskById(id)?.stopAtEpochMs ?: 0) > 0 } }
            val deadline = runBlocking { dao.getTaskById(id)!!.stopAtEpochMs }
            val early = queryStatus(controller!!).getFloat("PLAYER_GAIN")
            assertTrue("Fade must begin below full gain", early < 0.8f)
            compose.runOnIdle { player.pause() }
            val paused = queryStatus(controller!!).getFloat("PLAYER_GAIN")
            Thread.sleep(500)
            assertEquals(paused, queryStatus(controller!!).getFloat("PLAYER_GAIN"), 0.08f)
            compose.runOnIdle { player.play() }
            val end = System.currentTimeMillis() + 35_000
            var peak = 0f
            var tail = 1f
            var maxPosition = 0L
            while (queryStatus(controller!!).getLong("TASK_ID", -1) >= 0 && System.currentTimeMillis() < end) {
                val sample = compose.runOnIdle { player.currentPosition } to queryStatus(controller!!).getFloat("PLAYER_GAIN")
                peak = maxOf(peak, sample.second)
                maxPosition = maxOf(maxPosition, sample.first)
                if (System.currentTimeMillis() >= deadline - 15_000) tail = minOf(tail, sample.second)
                trace.put(JSONObject().put("positionMs", sample.first).put("gain", sample.second)
                    .put("systemIndex", audio.getStreamVolume(AudioManager.STREAM_MUSIC)))
                Thread.sleep(50)
            }
            compose.waitUntil(5_000) { queryStatus(controller!!).getLong("TASK_ID", -1) < 0 }
            assertTrue("Fade in reaches unity (peak=$peak)", peak > 0.9f)
            assertTrue("Preview fades before its saved deadline (tail=$tail, maxPosition=$maxPosition)", tail < 0.75f)
            assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            assertNull(runBlocking { dao.getTaskById(id) })
        } finally {
            compose.runOnIdle { controller?.release() }
            if (taskId >= 0) context.startService(MusicService.stopScheduleIntent(context, taskId))
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, original, 0)
            context.getExternalFilesDir("qa")?.let { directory ->
                directory.mkdirs()
                java.io.File(directory, "schedule-volume-envelope.json").writeText(trace.toString(2))
            }
        }
    }

    @Test fun fullTargetOverridesLowMediaButManualChangeWinsAtStop() = withFixture { context, uri, audio ->
        val original = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val dao = PlayTimeDatabase.getDatabase(context).scheduledTaskDao()
        var taskId = -1L
        var controller: MediaController? = null
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            val id = runBlocking { dao.insertTask(ScheduledTask(songUri = uri, songTitle = "Audia volume test",
                hour = 0, minute = 0, isEnabled = false, isPreview = true, targetVolume = 1f,
                fadeInSeconds = 0, fadeOutSeconds = 0)) }
            taskId = id
            compose.runOnIdle { ContextCompat.startForegroundService(context, MusicService.scheduleIntent(context, id)) }
            val future = compose.runOnIdle { MediaController.Builder(context,
                SessionToken(context, ComponentName(context, MusicService::class.java))).buildAsync() }
            controller = future.get(10, TimeUnit.SECONDS)
            compose.waitUntil(10_000) { queryStatus(controller!!).getInt("EFFECTIVE_PERCENT", -1) >= 0 }
            assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
            Thread.sleep(250)
            compose.runOnIdle { ContextCompat.startForegroundService(context, MusicService.stopScheduleIntent(context, id)) }
            compose.waitUntil(5_000) { queryStatus(controller!!).getLong("TASK_ID", -1) < 0 }
            assertEquals(3, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        } finally {
            compose.runOnIdle { controller?.release() }
            if (taskId >= 0) ContextCompat.startForegroundService(context, MusicService.stopScheduleIntent(context, taskId))
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, original, 0)
        }
    }

    @Test fun timedSessionEndsAtItsSavedDeadlineWhilePaused() = withFixture(70) { context, uri, audio ->
        val original = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val dao = PlayTimeDatabase.getDatabase(context).scheduledTaskDao()
        var id = -1L
        var controller: MediaController? = null
        try {
            id = runBlocking { dao.insertTask(ScheduledTask(songUri = uri, songTitle = "Audia deadline test",
                hour = 0, minute = 0, isEnabled = true, targetVolume = 0.56f,
                fadeInSeconds = 1, fadeOutSeconds = 1, stopAfterMinutes = 1)) }
            compose.runOnIdle { ContextCompat.startForegroundService(context, MusicService.scheduleIntent(context, id)) }
            compose.waitUntil(15_000) { runBlocking { dao.getTaskById(id)?.sessionStartedAtMs ?: 0 } > 0 }
            val started = runBlocking { dao.getTaskById(id)!! }
            assertEquals(60_000L, started.stopAtEpochMs - started.sessionStartedAtMs)
            val future = compose.runOnIdle { MediaController.Builder(context,
                SessionToken(context, ComponentName(context, MusicService::class.java))).buildAsync() }
            controller = future.get(10, TimeUnit.SECONDS)
            compose.runOnIdle { controller!!.pause() }
            compose.waitUntil(70_000) { queryStatus(controller!!).getLong("TASK_ID", -1) < 0 }
            val finished = runBlocking { dao.getTaskById(id)!! }
            assertEquals("COMPLETED", finished.lastResult)
            assertTrue(System.currentTimeMillis() >= started.stopAtEpochMs)
            assertEquals(original, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        } finally {
            compose.runOnIdle { controller?.release() }
            if (id >= 0) {
                ContextCompat.startForegroundService(context, MusicService.stopScheduleIntent(context, id))
                compose.waitUntil(5000) { queryStatus(controller!!).getLong("TASK_ID", -1) != id }
                runBlocking { dao.deleteTaskById(id) }
            }
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, original, 0)
        }
    }

    private fun queryStatus(controller: MediaController): android.os.Bundle = compose.runOnIdle {
        controller.sendCustomCommand(
            SessionCommand(MusicService.ACTION_GET_SCHEDULE_PLAYBACK_STATUS, android.os.Bundle.EMPTY),
            android.os.Bundle.EMPTY
        )
    }.get(3, TimeUnit.SECONDS).extras

    private fun withFixture(seconds: Int = 6, block: (Context, String, AudioManager) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "audia-qa-${System.nanoTime()}.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/AudiaQA")
        }
        val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)!!
        try {
            // Digital silence exercises the audio path without loud test sound.
            val pcm = ByteArray(8_000 * 2 * seconds)
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt(36 + pcm.size); put("WAVEfmt ".toByteArray())
                putInt(16); putShort(1); putShort(1); putInt(8_000); putInt(16_000); putShort(2); putShort(16)
                put("data".toByteArray()); putInt(pcm.size)
            }.array()
            context.contentResolver.openOutputStream(uri)!!.use { it.write(header); it.write(pcm) }
            block(context, uri.toString(), context.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
        } finally { context.contentResolver.delete(uri, null, null) }
    }
}
