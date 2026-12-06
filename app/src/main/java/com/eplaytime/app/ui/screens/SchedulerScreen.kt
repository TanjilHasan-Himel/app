package com.eplaytime.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eplaytime.app.data.model.ScheduledTask
import com.eplaytime.app.data.model.Song
import com.eplaytime.app.ui.components.AlarmDialog
import com.eplaytime.app.ui.theme.BlackBackground
import com.eplaytime.app.ui.theme.OswaldFontFamily
import com.eplaytime.app.ui.theme.OutfitFontFamily
import com.eplaytime.app.ui.theme.SoftGold
import com.eplaytime.app.ui.theme.SoftGoldLight
import com.eplaytime.app.ui.theme.TextSecondary
import com.eplaytime.app.ui.theme.TextTertiary
import com.eplaytime.app.ui.viewmodel.MusicViewModel
import com.eplaytime.app.ui.viewmodel.SchedulerViewModel
import com.eplaytime.app.util.PermissionHelper
import com.eplaytime.app.util.ScheduledOccurrenceCalculator
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val StudioCardBg = Color(0xFF121217)
private val StudioCardMutedBg = Color(0xFF0E0E12)
private val StudioPillBg = Color(0xFF1A1A22)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchedulerScreen(
    onNavigateBack: () -> Unit,
    schedulerViewModel: SchedulerViewModel = hiltViewModel(),
    musicViewModel: MusicViewModel
) {
    val tasks by schedulerViewModel.tasks.collectAsStateWithLifecycle()
    val playlists by schedulerViewModel.playlists.collectAsStateWithLifecycle()
    val songs by musicViewModel.songList.collectAsStateWithLifecycle()
    val playback by schedulerViewModel.playbackStatus.collectAsStateWithLifecycle()
    val message by schedulerViewModel.message.collectAsStateWithLifecycle()
    val previewRequested by schedulerViewModel.previewRequested.collectAsStateWithLifecycle()

    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ScheduledTask?>(null) }
    var deleting by remember { mutableStateOf<ScheduledTask?>(null) }
    var batteryDismissed by rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var needsAlarmAccess by remember { mutableStateOf(false) }
    var needsNotifications by remember { mutableStateOf(false) }
    var batteryRestricted by remember { mutableStateOf(false) }

    DisposableEffect(lifecycle) {
        fun refresh() {
            needsAlarmAccess = !PermissionHelper.canScheduleExactAlarms(context)
            needsNotifications = !PermissionHelper.hasNotificationPermission(context)
            batteryRestricted = !PermissionHelper.isIgnoringBatteryOptimizations(context)
        }
        refresh()
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }

    val nextEnabledTime = remember(tasks) {
        tasks.filter { it.isEnabled }.minOfOrNull { task ->
            task.nextRunAt.takeIf { it > System.currentTimeMillis() }
                ?: ScheduledOccurrenceCalculator.nextTriggerMillis(task.hour, task.minute, task.repeatDays)
        }
    }

    Scaffold(
        containerColor = BlackBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Scheduled playback",
                        fontFamily = OutfitFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = null; showDialog = true },
                containerColor = SoftGold,
                contentColor = Color.Black,
                shape = RoundedCornerShape(18.dp),
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New schedule", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold) }
            )
        }
    ) { insets ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(SoftGold.copy(alpha = 0.08f), BlackBackground),
                        endY = 520f
                    )
                )
                .padding(insets),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Your music, on time",
                            color = Color.White,
                            fontFamily = OutfitFontFamily,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Set your volume. Ease in. Wind down.",
                            color = TextSecondary,
                            fontFamily = OutfitFontFamily,
                            fontSize = 14.sp
                        )
                    }
                }

                if (nextEnabledTime != null && playback.taskId < 0) {
                    item {
                        val formatted = remember(nextEnabledTime) {
                            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                                .format(Date(nextEnabledTime))
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = SoftGold.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, SoftGold.copy(alpha = 0.28f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Schedule, contentDescription = null, tint = SoftGold, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "Next up • $formatted",
                                    fontFamily = OutfitFontFamily,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = SoftGoldLight
                                )
                            }
                        }
                    }
                }

                val showReadiness = needsAlarmAccess || needsNotifications || (batteryRestricted && !batteryDismissed)
                if (showReadiness) {
                    item {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = StudioCardBg),
                            border = BorderStroke(1.dp, SoftGold.copy(alpha = 0.25f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Playback readiness",
                                        fontFamily = OutfitFontFamily,
                                        color = SoftGold,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    if (!needsAlarmAccess && !needsNotifications && batteryRestricted) {
                                        TextButton(onClick = { batteryDismissed = true }) {
                                            Text("Later", fontFamily = OutfitFontFamily, color = TextSecondary, fontSize = 12.sp)
                                        }
                                    }
                                }
                                if (needsAlarmAccess) {
                                    ReadinessAction("Allow precise start times", "Allow") {
                                        PermissionHelper.openExactAlarmSettings(context)
                                    }
                                }
                                if (needsNotifications) {
                                    ReadinessAction("Show playback controls", "Settings") {
                                        PermissionHelper.openNotificationSettings(context)
                                    }
                                }
                                if (batteryRestricted && !batteryDismissed) {
                                    ReadinessAction("Background battery settings", "Review") {
                                        PermissionHelper.openBatteryOptimizationSettings(context)
                                    }
                                }
                            }
                        }
                    }
                }

                if (playback.taskId >= 0) {
                    item {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = StudioCardBg),
                            border = BorderStroke(1.dp, SoftGold.copy(alpha = 0.45f))
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = SoftGold, modifier = Modifier.size(18.dp))
                                        Text(
                                            text = if (playback.isPreview) "Preview playing" else "Session active",
                                            fontFamily = OutfitFontFamily,
                                            color = SoftGold,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        )
                                    }
                                    if (playback.effectivePercent >= 0) {
                                        Text(
                                            text = "${playback.effectivePercent}% vol",
                                            fontFamily = OswaldFontFamily,
                                            fontSize = 16.sp,
                                            color = Color.White
                                        )
                                    }
                                }

                                LinearProgressIndicator(
                                    progress = { playback.gain.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                    color = SoftGold,
                                    trackColor = Color.White.copy(alpha = 0.10f)
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Live level ${(playback.gain * 100).roundToInt()}%",
                                        fontFamily = OutfitFontFamily,
                                        fontSize = 12.sp,
                                        color = TextSecondary
                                    )
                                    TextButton(
                                        onClick = {
                                            if (playback.isPreview) schedulerViewModel.stopPreview()
                                            else schedulerViewModel.stopActiveSession(playback.taskId)
                                        },
                                        modifier = Modifier.heightIn(min = 44.dp)
                                    ) {
                                        Icon(Icons.Default.Stop, contentDescription = null, tint = SoftGold, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (playback.isPreview) "Stop preview" else "Stop session",
                                            fontFamily = OutfitFontFamily,
                                            color = SoftGold,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (playback.message.isNotBlank() || message.isNotBlank()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SoftGold.copy(alpha = 0.12f)
                        ) {
                            Text(
                                text = playback.message.ifBlank { message },
                                fontFamily = OutfitFontFamily,
                                color = SoftGoldLight,
                                fontSize = 13.sp,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                if (tasks.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = StudioCardBg,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(58.dp)
                                        .clip(CircleShape)
                                        .background(SoftGold.copy(alpha = 0.14f))
                                        .border(1.dp, SoftGold.copy(alpha = 0.35f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Schedule, contentDescription = null, tint = SoftGold, modifier = Modifier.size(28.dp))
                                }
                                Text(
                                    text = "Make room for a little music",
                                    fontFamily = OutfitFontFamily,
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Choose a song, album, folder, or playlist, then set your exact volume and gentle fades.",
                                    fontFamily = OutfitFontFamily,
                                    color = TextSecondary,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp
                                )
                                Button(
                                    onClick = { editing = null; showDialog = true },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = SoftGold, contentColor = Color.Black)
                                ) {
                                    Text("Create your first schedule", fontFamily = OutfitFontFamily, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                items(tasks, key = { it.id }) { task ->
                    TaskCard(
                        task = task,
                        isActive = playback.taskId == task.id,
                        onToggle = { schedulerViewModel.toggleTask(task) },
                        onEdit = { editing = task; showDialog = true },
                        onDelete = { deleting = task }
                    )
                }
            }
        }
    }

    if (showDialog) {
        AlarmDialog(
            songList = songs,
            playlists = playlists,
            alarmToEdit = editing,
            isPreviewPlaying = playback.isPreview || previewRequested,
            previewGain = playback.gain,
            playbackMessage = playback.message.ifBlank { message },
            onPreview = { content, volume, fadeIn, fadeOut ->
                schedulerViewModel.preview(content.songs, volume, fadeIn, fadeOut)
            },
            onStopPreview = schedulerViewModel::stopPreview,
            onDismiss = { showDialog = false; editing = null },
            onConfirm = { content, volume, days, hour, minute, stop, fadeIn, fadeOut ->
                val existing = editing
                if (existing == null) {
                    schedulerViewModel.createTask(
                        content.type, content.songs.map(Song::uri), content.title,
                        hour, minute, volume, days, stop, fadeIn, fadeOut
                    )
                } else {
                    schedulerViewModel.updateTask(
                        existing, content.type, content.songs.map(Song::uri), content.title,
                        hour, minute, volume, days, stop, fadeIn, fadeOut
                    )
                }
                showDialog = false
                editing = null
            }
        )
    }

    deleting?.let { task ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Color(0xFF17171D),
            title = { Text("Delete this schedule?", fontFamily = OutfitFontFamily, color = Color.White) },
            text = { Text("Your music will stay in your library.", fontFamily = OutfitFontFamily, color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = { schedulerViewModel.deleteTask(task); deleting = null }) {
                    Text("Delete", fontFamily = OutfitFontFamily, color = SoftGold, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text("Cancel", fontFamily = OutfitFontFamily, color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ReadinessAction(text: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontFamily = OutfitFontFamily, color = TextSecondary, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 44.dp)) {
            Text(action, fontFamily = OutfitFontFamily, color = SoftGold, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskCard(
    task: ScheduledTask,
    isActive: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val activeLook = isActive || task.isEnabled
    Card(
        onClick = onEdit,
        enabled = !isActive,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = if (activeLook) StudioCardBg else StudioCardMutedBg),
        border = BorderStroke(
            width = 1.dp,
            color = when {
                isActive -> SoftGold.copy(alpha = 0.65f)
                task.isEnabled -> SoftGold.copy(alpha = 0.25f)
                else -> Color.White.copy(alpha = 0.07f)
            }
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Row: Time + Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = formatClockDigits(task.hour, task.minute),
                        color = if (activeLook) Color.White else Color.White.copy(alpha = 0.45f),
                        fontFamily = OswaldFontFamily,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (task.hour < 12) "AM" else "PM",
                        color = if (activeLook) SoftGold else TextTertiary,
                        fontFamily = OutfitFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
                Switch(
                    checked = task.isEnabled,
                    onCheckedChange = { onToggle() },
                    modifier = Modifier.semantics { contentDescription = "Enable schedule for ${task.songTitle}" },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = SoftGold,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = Color.White.copy(alpha = 0.12f)
                    )
                )
            }

            // Content Title Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (activeLook) SoftGold.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.05f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (task.contentType) {
                            "ALBUM" -> Icons.Default.Album
                            "FOLDER" -> Icons.Default.Folder
                            "PLAYLIST" -> Icons.AutoMirrored.Filled.PlaylistPlay
                            "QUEUE" -> Icons.AutoMirrored.Filled.QueueMusic
                            else -> Icons.Default.MusicNote
                        },
                        contentDescription = null,
                        tint = if (activeLook) SoftGold else TextTertiary,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Text(
                    text = task.songTitle,
                    fontFamily = OutfitFontFamily,
                    color = if (activeLook) Color.White else TextSecondary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 15.5.sp,
                    modifier = Modifier.weight(1f)
                )
            }

            // Acoustic & Schedule Meta Pills
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetaPill("${(task.targetVolume * 100).roundToInt()}% vol", highlight = activeLook)
                MetaPill(if (task.fadeInSeconds == 0) "No fade in" else "In ${task.fadeInSeconds}s")
                MetaPill(if (task.fadeOutSeconds == 0) "No fade out" else "Out ${task.fadeOutSeconds}s")
                MetaPill(if (task.stopAfterMinutes == 0) "Until ends" else "${task.stopAfterMinutes}m limit")
                if (task.repeatDays.isNotBlank()) {
                    MetaPill(task.repeatDays.split(',').filter(String::isNotBlank).joinToString(" • "))
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

            // Footer: Next run status + Compact actions
            val next = remember(task.hour, task.minute, task.repeatDays, task.nextRunAt, task.isEnabled) {
                java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                    .format(
                        Date(
                            task.nextRunAt.takeIf { it > System.currentTimeMillis() }
                                ?: ScheduledOccurrenceCalculator.nextTriggerMillis(task.hour, task.minute, task.repeatDays)
                        )
                    )
            }
            val state = when {
                isActive -> "Playing now"
                task.lastResult == "RESTORE_PENDING" -> "Check media volume after playback"
                task.lastResult == "MISSING_CONTENT" -> "Choose available music"
                task.lastResult == "NEEDS_PERMISSION" -> "Allow exact schedule timing to start on time"
                task.lastResult == "FAILED" -> "Playback could not start"
                task.lastResult in setOf("STARTING", "PLAYING", "INTERRUPTED") -> "Previous session was interrupted"
                !task.isEnabled -> if (task.lastResult == "COMPLETED") "Completed" else "Off"
                else -> "Next: $next"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = state,
                    fontFamily = OutfitFontFamily,
                    color = if (activeLook || isActive) SoftGold else TextTertiary,
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onEdit, enabled = !isActive, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = if (isActive) "Playing" else "Edit schedule",
                        tint = if (isActive) TextTertiary else SoftGold,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete schedule",
                        tint = TextSecondary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaPill(text: String, highlight: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlight) SoftGold.copy(alpha = 0.14f) else StudioPillBg,
        border = BorderStroke(
            width = 0.75.dp,
            color = if (highlight) SoftGold.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.07f)
        )
    ) {
        Text(
            text = text,
            fontFamily = OutfitFontFamily,
            fontSize = 11.5.sp,
            fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Medium,
            color = if (highlight) SoftGoldLight else TextSecondary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}

private fun formatClockDigits(hour: Int, minute: Int): String {
    val hour12 = if (hour % 12 == 0) 12 else hour % 12
    return String.format(Locale.getDefault(), "%02d:%02d", hour12, minute)
}
