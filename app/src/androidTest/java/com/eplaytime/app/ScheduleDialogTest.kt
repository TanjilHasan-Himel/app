package com.eplaytime.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.activity.ComponentActivity
import com.eplaytime.app.data.model.Song
import com.eplaytime.app.ui.components.AlarmDialog
import com.eplaytime.app.ui.theme.PlayTimeTheme
import com.eplaytime.app.ui.viewmodel.ScheduledPlaylistOption
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ScheduleDialogTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun volumeAndSeparateFadesReachPreviewAndSave() {
        var previewVolume = -1f
        var savedFade = -1
        var savedTitle = ""
        val song = Song(42, "A quiet morning", "Audia", "Test", "content://media/42", 60_000)
        val playlist = ScheduledPlaylistOption(1L, "Evening Lo-Fi", listOf(song))
        compose.setContent { PlayTimeTheme {
            AlarmDialog(
                songList = listOf(song),
                playlists = listOf(playlist),
                onDismiss = {},
                onStopPreview = {},
                onPreview = { _, volume, _, fade -> previewVolume = volume; savedFade = fade },
                onConfirm = { selection, _, _, _, _, _, _, fade -> savedTitle = selection.title; savedFade = fade }
            )
        } }
        compose.onNodeWithText("Save schedule").assertIsDisplayed()
        compose.onNodeWithText("Playlist").performScrollTo().performClick()
        compose.onNodeWithText("Evening Lo-Fi").performClick()
        compose.onNodeWithContentDescription("Target playback volume").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(56f) }
        compose.onNodeWithContentDescription("Fade out 15 seconds").performScrollTo().performClick()
        compose.onNodeWithText("Preview", useUnmergedTree = true).performClick()
        compose.runOnIdle { assertEquals(0.56f, previewVolume, 0.001f); assertEquals(15, savedFade) }
        val root = compose.onAllNodes(isRoot()).filterToOne(hasAnyDescendant(hasText("Schedule Playback")))
        root.captureToImage().asAndroidBitmap().let { bitmap ->
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            context.getExternalFilesDir("qa")?.let { directory ->
                directory.mkdirs()
                java.io.File(directory, "schedule-dialog.png").outputStream().use {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
        compose.onNodeWithText("Save schedule").performClick()
        compose.runOnIdle { assertEquals(15, savedFade); assertEquals("Evening Lo-Fi", savedTitle) }
    }

    @Test fun enlargedTextKeepsSaveVisibleAndSettingsReachable() {
        val song = Song(42, "A longer title that must remain readable", "Audia", "Test", "content://media/42", 60_000)
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.3f)) {
                PlayTimeTheme { AlarmDialog(listOf(song), onDismiss = {}, onStopPreview = {},
                    onPreview = { _, _, _, _ -> }, onConfirm = { _, _, _, _, _, _, _, _ -> }) }
            }
        }
        compose.onNodeWithText("Save schedule").assertIsDisplayed()
        compose.onNodeWithContentDescription("Fade out 15 seconds").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Save schedule").assertIsDisplayed()
    }

    @Test fun hourAndMinuteWheelsRollOnVerticalSwipe() {
        var confirmedHour = -1
        var confirmedMinute = -1
        val song = Song(42, "A quiet morning", "Audia", "Test", "content://media/42", 60_000)
        val initial = com.eplaytime.app.data.model.ScheduledTask(
            id = 7,
            songUri = song.uri,
            songTitle = song.title,
            hour = 6,
            minute = 30
        )
        compose.setContent {
            PlayTimeTheme {
                AlarmDialog(
                    songList = listOf(song),
                    alarmToEdit = initial,
                    onDismiss = {},
                    onStopPreview = {},
                    onPreview = { _, _, _, _ -> },
                    onConfirm = { _, _, _, hour, minute, _, _, _ ->
                        confirmedHour = hour
                        confirmedMinute = minute
                    }
                )
            }
        }
        compose.onNodeWithContentDescription("Hour: 06").performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Minute: 30").performTouchInput { swipeDown() }
        compose.waitForIdle()
        compose.onNodeWithText("Save schedule").performClick()
        compose.runOnIdle {
            assertNotEquals(6, confirmedHour)
            assertNotEquals(30, confirmedMinute)
        }
    }
}
