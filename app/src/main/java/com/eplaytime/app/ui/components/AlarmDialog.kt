package com.eplaytime.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.eplaytime.app.data.model.ScheduledTask
import com.eplaytime.app.data.model.Song
import com.eplaytime.app.ui.theme.GlassBorder
import com.eplaytime.app.ui.theme.OswaldFontFamily
import com.eplaytime.app.ui.theme.OutfitFontFamily
import com.eplaytime.app.ui.theme.SoftGold
import com.eplaytime.app.ui.theme.SoftGoldLight
import com.eplaytime.app.ui.theme.TextSecondary
import com.eplaytime.app.ui.theme.TextTertiary
import com.eplaytime.app.ui.viewmodel.ScheduledPlaylistOption
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class ScheduledContentSelection(
    val type: String,
    val title: String,
    val songs: List<Song>
)

private val ConsoleSheetBg = Color(0xFF0E0E12)
private val ConsoleCardBg = Color(0xFF15151B)
private val ConsoleWellBg = Color(0xFF0A0A0E)
private val WeekDayOrder = listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")
private val FadePresetSeconds = listOf(0, 5, 10, 15, 30, 60)

/**
 * Audia Studio Schedule Editor — configure timing, music source, volume override,
 * independent fade-in/fade-out envelope, and automatic stop limit.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmDialog(
    songList: List<Song>,
    alarmToEdit: ScheduledTask? = null,
    onDismiss: () -> Unit,
    onConfirm: (ScheduledContentSelection, Float, String, Int, Int, Int, Int, Int) -> Unit,
    onPreview: (ScheduledContentSelection, Float, Int, Int) -> Unit,
    onStopPreview: () -> Unit,
    isPreviewPlaying: Boolean = false,
    playbackMessage: String = "",
    playlists: List<ScheduledPlaylistOption> = emptyList(),
    previewGain: Float = 1f
) {
    val initialCalendar = remember {
        Calendar.getInstance().apply {
            if (alarmToEdit != null) {
                set(Calendar.HOUR_OF_DAY, alarmToEdit.hour)
                set(Calendar.MINUTE, alarmToEdit.minute)
            } else {
                add(Calendar.MINUTE, 1)
            }
        }
    }

    var selectedHour by rememberSaveable { mutableIntStateOf(initialCalendar.get(Calendar.HOUR_OF_DAY)) }
    var selectedMinute by rememberSaveable { mutableIntStateOf(initialCalendar.get(Calendar.MINUTE)) }
    var timerHours by rememberSaveable { mutableIntStateOf(0) }
    var timerMinutes by rememberSaveable { mutableIntStateOf(30) }

    var selectedContentType by rememberSaveable { mutableStateOf(alarmToEdit?.contentType ?: "TRACK") }
    var selectedPlaylistName by rememberSaveable {
        mutableStateOf(alarmToEdit?.takeIf { it.contentType == "PLAYLIST" }?.songTitle.orEmpty())
    }
    var selectedUris by rememberSaveable {
        mutableStateOf(
            ArrayList(
                alarmToEdit?.contentUris?.lineSequence()?.filter(String::isNotBlank)?.toList()
                    .orEmpty().ifEmpty {
                        listOfNotNull(
                            alarmToEdit?.songUri?.takeIf { it.isNotBlank() } ?: songList.firstOrNull()?.uri
                        )
                    }
            )
        )
    }

    val songsByUri = remember(songList, playlists) {
        buildMap {
            playlists.forEach { playlist -> playlist.songs.forEach { putIfAbsent(it.uri, it) } }
            songList.forEach { put(it.uri, it) }
        }
    }
    val selectedContentSongs = remember(selectedUris, songsByUri) {
        selectedUris.mapNotNull { songsByUri[it] }
    }

    var selectedVolume by rememberSaveable { mutableStateOf(alarmToEdit?.targetVolume ?: 0.5f) }
    var stopAfterMinutes by rememberSaveable { mutableIntStateOf(alarmToEdit?.stopAfterMinutes ?: 0) }
    var fadeInSeconds by rememberSaveable { mutableIntStateOf(alarmToEdit?.fadeInSeconds ?: 10) }
    var fadeOutSeconds by rememberSaveable { mutableIntStateOf(alarmToEdit?.fadeOutSeconds ?: 10) }
    var selectedDayList by rememberSaveable {
        val raw = alarmToEdit?.repeatDays?.split(',')?.map(String::trim)?.filter(String::isNotBlank).orEmpty()
        mutableStateOf(ArrayList(WeekDayOrder.filter { it in raw }))
    }
    val selectedDays = selectedDayList.toSet()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showSearchOverlay by remember { mutableStateOf(false) }

    LaunchedEffect(selectedTab, timerHours, timerMinutes) {
        if (selectedTab == 1) {
            val now = Calendar.getInstance()
            now.add(Calendar.HOUR_OF_DAY, timerHours)
            now.add(Calendar.MINUTE, timerMinutes)
            selectedHour = now.get(Calendar.HOUR_OF_DAY)
            selectedMinute = now.get(Calendar.MINUTE)
        }
    }

    fun contentSelection(): ScheduledContentSelection {
        val first = selectedContentSongs.firstOrNull()
        val title = when (selectedContentType) {
            "TRACK" -> first?.title ?: "Track"
            "ALBUM" -> first?.album?.ifBlank { "Album" } ?: "Album"
            "FOLDER" -> first?.bucketDisplayName?.ifBlank { "Folder" } ?: "Folder"
            "PLAYLIST" -> selectedPlaylistName.ifBlank { "${selectedContentSongs.size} playlist tracks" }
            else -> "${selectedContentSongs.size} selected tracks"
        }
        return ScheduledContentSelection(selectedContentType, title, selectedContentSongs)
    }

    DisposableEffect(Unit) { onDispose { onStopPreview() } }
    val canSave = selectedContentSongs.isNotEmpty() && (selectedTab == 0 || timerHours + timerMinutes > 0)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = ConsoleSheetBg),
                border = BorderStroke(
                    1.dp,
                    Brush.verticalGradient(listOf(SoftGold.copy(alpha = 0.40f), Color.White.copy(alpha = 0.08f)))
                )
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, top = 14.dp, end = 8.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(SoftGold.copy(alpha = 0.14f))
                                .border(1.dp, SoftGold.copy(alpha = 0.30f), RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null, tint = SoftGold, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (alarmToEdit == null) "Schedule Playback" else "Edit Schedule",
                                fontFamily = OutfitFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                color = Color.White
                            )
                            Text(
                                text = "A gentle start. A quiet finish.",
                                fontFamily = OutfitFontFamily,
                                fontSize = 12.5.sp,
                                color = TextSecondary
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Close schedule", tint = TextSecondary)
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                    // Scrollable Body
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // 1. WHEN CARD
                        StudioGlassCard(title = "When to play") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ConsoleWellBg)
                                    .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ModeSegmentTab("At a time", selectedTab == 0, Modifier.weight(1f)) { selectedTab = 0 }
                                ModeSegmentTab("After a delay", selectedTab == 1, Modifier.weight(1f)) { selectedTab = 1 }
                            }

                            if (selectedTab == 0) {
                                TimeWheelDeck(
                                    hour24 = selectedHour,
                                    minute = selectedMinute,
                                    onTimeChanged = { h, m ->
                                        selectedHour = h
                                        selectedMinute = m
                                    }
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(
                                        Triple(6, 30, "6:30 AM"),
                                        Triple(7, 0, "7:00 AM"),
                                        Triple(21, 0, "9:00 PM"),
                                        Triple(23, 0, "11:00 PM")
                                    ).forEach { (presetH, presetM, label) ->
                                        AudiaGlassChip(
                                            label = label,
                                            selected = selectedHour == presetH && selectedMinute == presetM,
                                            compact = true,
                                            onClick = { selectedHour = presetH; selectedMinute = presetM }
                                        )
                                    }
                                }
                                HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Repeat", fontFamily = OutfitFontFamily, fontSize = 13.sp, color = TextSecondary)
                                    Text(
                                        text = if (selectedDays.isEmpty()) "One time" else WeekDayOrder.filter { it in selectedDays }.joinToString(" • "),
                                        fontFamily = OutfitFontFamily,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (selectedDays.isEmpty()) TextTertiary else SoftGold
                                    )
                                }
                                WeekDaySelector(selectedDays) { day, isSelected ->
                                    val updated = if (isSelected) selectedDays - day else selectedDays + day
                                    selectedDayList = ArrayList(WeekDayOrder.filter { it in updated })
                                }
                            } else {
                                DelayWheelDeck(
                                    hours = timerHours,
                                    minutes = timerMinutes,
                                    onDurationChanged = { h, m ->
                                        timerHours = h
                                        timerMinutes = m
                                    }
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        Triple(0, 5, "5 min"),
                                        Triple(0, 15, "15 min"),
                                        Triple(0, 30, "30 min"),
                                        Triple(0, 45, "45 min"),
                                        Triple(1, 0, "1 hour")
                                    ).forEach { (h, m, label) ->
                                        AudiaGlassChip(
                                            label = label,
                                            selected = timerHours == h && timerMinutes == m,
                                            onClick = { timerHours = h; timerMinutes = m }
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = SoftGold.copy(alpha = 0.10f),
                                    border = BorderStroke(1.dp, SoftGold.copy(alpha = 0.24f))
                                ) {
                                    Text(
                                        text = if (timerHours + timerMinutes == 0)
                                            "Choose a delay of at least 1 minute."
                                        else "Playback starts at ${formatTime(selectedHour, selectedMinute)}",
                                        fontFamily = OutfitFontFamily,
                                        fontSize = 13.sp,
                                        color = SoftGold,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)
                                    )
                                }
                            }
                        }

                        // 2. SOUND SOURCE CARD
                        StudioGlassCard(title = "Music source") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    "TRACK" to "Track",
                                    "ALBUM" to "Album",
                                    "FOLDER" to "Folder",
                                    "PLAYLIST" to "Playlist",
                                    "QUEUE" to "Pick tracks"
                                ).forEach { (type, label) ->
                                    AudiaGlassChip(
                                        label = label,
                                        selected = selectedContentType == type,
                                        onClick = {
                                            selectedContentType = type
                                            showSearchOverlay = true
                                        }
                                    )
                                }
                            }

                            Surface(
                                onClick = { showSearchOverlay = true },
                                shape = RoundedCornerShape(14.dp),
                                color = ConsoleWellBg,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(SoftGold.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = when (selectedContentType) {
                                                "ALBUM" -> Icons.Default.Album
                                                "FOLDER" -> Icons.Default.Folder
                                                "PLAYLIST" -> Icons.AutoMirrored.Filled.PlaylistPlay
                                                "QUEUE" -> Icons.AutoMirrored.Filled.QueueMusic
                                                else -> Icons.Default.MusicNote
                                            },
                                            contentDescription = null,
                                            tint = SoftGold
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (selectedContentSongs.isEmpty()) "Choose music" else contentSelection().title,
                                            fontFamily = OutfitFontFamily,
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (selectedContentSongs.isEmpty())
                                                "Select a track, album, folder, playlist or queue"
                                            else "${selectedContentSongs.size} track${if (selectedContentSongs.size == 1) "" else "s"} • Plays once",
                                            fontFamily = OutfitFontFamily,
                                            color = TextSecondary,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Icon(Icons.Default.ChevronRight, contentDescription = "Change music", tint = SoftGold)
                                }
                            }
                        }

                        // 3. ACOUSTIC ENVELOPE CARD (VOLUME + FADES)
                        val volumePercent = (selectedVolume * 100).roundToInt()
                        StudioGlassCard(
                            title = "Volume & fade envelope",
                            trailingBadge = "$volumePercent%"
                        ) {
                            FadeEnvelopeGraph(
                                targetVolume = selectedVolume,
                                fadeInSeconds = fadeInSeconds,
                                fadeOutSeconds = fadeOutSeconds
                            )

                            Slider(
                                value = selectedVolume * 100f,
                                onValueChange = { selectedVolume = it.roundToInt() / 100f },
                                valueRange = 0f..100f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .semantics { contentDescription = "Target playback volume" },
                                colors = SliderDefaults.colors(
                                    thumbColor = SoftGold,
                                    activeTrackColor = SoftGold,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.14f)
                                )
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(25, 50, 75, 100).forEach { percent ->
                                    AudiaGlassChip(
                                        label = "$percent%",
                                        selected = volumePercent == percent,
                                        onClick = { selectedVolume = percent / 100f }
                                    )
                                }
                            }

                            Text(
                                text = if (selectedVolume == 0f) "This session will be silent."
                                else "Overrides lower phone media volume safely during playback, then restores it.",
                                fontFamily = OutfitFontFamily,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = TextSecondary
                            )

                            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))

                            ScheduleFadeSection(
                                title = "Fade in",
                                subtitle = "Gradual ramp at start",
                                seconds = fadeInSeconds,
                                onChange = { fadeInSeconds = it }
                            )

                            ScheduleFadeSection(
                                title = "Fade out",
                                subtitle = "Smooth taper before ending",
                                seconds = fadeOutSeconds,
                                onChange = { fadeOutSeconds = it }
                            )
                        }

                        // 4. END LIMIT CARD
                        StudioGlassCard(title = "End session") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    0 to "Music ends",
                                    5 to "5 min",
                                    15 to "15 min",
                                    30 to "30 min",
                                    60 to "1 hour",
                                    120 to "2 hours"
                                ).forEach { (mins, label) ->
                                    AudiaGlassChip(
                                        label = label,
                                        selected = stopAfterMinutes == mins,
                                        onClick = { stopAfterMinutes = mins }
                                    )
                                }
                            }
                            Text(
                                text = "Stops when the selected music ends${if (stopAfterMinutes > 0) " or after $stopAfterMinutes minutes, whichever comes first" else ""}.",
                                fontFamily = OutfitFontFamily,
                                color = TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                    // Sticky Footer
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF101015))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isPreviewPlaying || playbackMessage.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SoftGold.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.GraphicEq, contentDescription = null, tint = SoftGold, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = when {
                                            playbackMessage.isNotBlank() -> playbackMessage
                                            else -> "Preview active • Live level ${(previewGain * 100).roundToInt()}% (max 30s)"
                                        },
                                        fontFamily = OutfitFontFamily,
                                        color = SoftGoldLight,
                                        fontSize = 12.sp,
                                        maxLines = 2
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (isPreviewPlaying) onStopPreview()
                                    else onPreview(contentSelection(), selectedVolume, fadeInSeconds, fadeOutSeconds)
                                },
                                enabled = isPreviewPlaying || (selectedContentSongs.isNotEmpty() && selectedVolume > 0f),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, SoftGold.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = SoftGold)
                            ) {
                                Icon(
                                    imageVector = if (isPreviewPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isPreviewPlaying) "Stop" else "Preview",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }

                            Button(
                                onClick = {
                                    onStopPreview()
                                    if (selectedTab == 1) {
                                        val time = Calendar.getInstance().apply {
                                            add(Calendar.HOUR_OF_DAY, timerHours)
                                            add(Calendar.MINUTE, timerMinutes)
                                        }
                                        selectedHour = time.get(Calendar.HOUR_OF_DAY)
                                        selectedMinute = time.get(Calendar.MINUTE)
                                    }
                                    onConfirm(
                                        contentSelection(),
                                        selectedVolume,
                                        if (selectedTab == 0) WeekDayOrder.filter { it in selectedDays }.joinToString(",") else "",
                                        selectedHour,
                                        selectedMinute,
                                        stopAfterMinutes,
                                        fadeInSeconds,
                                        fadeOutSeconds
                                    )
                                },
                                enabled = canSave,
                                modifier = Modifier.weight(1.35f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SoftGold,
                                    contentColor = Color.Black,
                                    disabledContainerColor = SoftGold.copy(alpha = 0.25f),
                                    disabledContentColor = Color.Black.copy(alpha = 0.45f)
                                )
                            ) {
                                Text(
                                    text = "Save schedule",
                                    fontFamily = OutfitFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSearchOverlay) {
        Dialog(
            onDismissRequest = { showSearchOverlay = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val sheetHeight = maxHeight * 0.9f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable { showSearchOverlay = false }
                )
                Card(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .heightIn(max = sheetHeight)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .border(1.dp, SoftGold.copy(alpha = 0.22f), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF141419))
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(TextSecondary.copy(alpha = 0.45f))
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = when (selectedContentType) {
                                "QUEUE" -> "Pick Tracks"
                                "PLAYLIST" -> "Select Playlist"
                                else -> "Select ${selectedContentType.lowercase().replaceFirstChar(Char::uppercase)}"
                            },
                            fontFamily = OutfitFontFamily,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        ScheduleContentPicker(
                            songList = songList,
                            playlists = playlists,
                            type = selectedContentType,
                            initialSelection = selectedContentSongs,
                            onSelected = { label, songs ->
                                if (selectedContentType == "PLAYLIST") selectedPlaylistName = label
                                selectedUris = ArrayList(songs.map(Song::uri))
                                showSearchOverlay = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioGlassCard(
    title: String,
    trailingBadge: String? = null,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ConsoleCardBg,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontFamily = OutfitFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = Color.White
                )
                if (trailingBadge != null) {
                    Text(
                        text = trailingBadge,
                        fontFamily = OswaldFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        color = SoftGold
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun ModeSegmentTab(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) SoftGold.copy(alpha = 0.16f) else Color.Transparent)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) SoftGold.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = OutfitFontFamily,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) SoftGold else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AudiaGlassChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    contentDescriptionText: String? = null,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) SoftGold.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) SoftGold.copy(alpha = 0.70f) else GlassBorder.copy(alpha = 0.45f)
        ),
        modifier = modifier
            .heightIn(min = 40.dp)
            .then(
                if (contentDescriptionText != null) Modifier.semantics { contentDescription = contentDescriptionText }
                else Modifier
            )
    ) {
        Box(
            modifier = Modifier.padding(horizontal = if (compact) 9.dp else 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontFamily = OutfitFontFamily,
                fontSize = if (compact) 12.sp else 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) SoftGoldLight else TextSecondary,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun FadeEnvelopeGraph(
    targetVolume: Float,
    fadeInSeconds: Int,
    fadeOutSeconds: Int
) {
    val percent = (targetVolume * 100).roundToInt()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ConsoleWellBg,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
            ) {
                val w = size.width
                val h = size.height
                val topPad = 10.dp.toPx()
                val bottomPad = 6.dp.toPx()
                val usableH = (h - topPad - bottomPad).coerceAtLeast(1f)
                val baseY = h - bottomPad
                val peakY = baseY - (usableH * targetVolume.coerceIn(0f, 1f))

                // Subtle reference guide lines (100% and 50%)
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, topPad), Offset(w, topPad), pathEffect = dash)
                drawLine(Color.White.copy(alpha = 0.07f), Offset(0f, topPad + usableH * 0.5f), Offset(w, topPad + usableH * 0.5f), pathEffect = dash)
                drawLine(Color.White.copy(alpha = 0.12f), Offset(0f, baseY), Offset(w, baseY))

                val inFraction = (fadeInSeconds / 60f) * 0.34f
                val outFraction = (fadeOutSeconds / 60f) * 0.34f
                val fadeInEndX = w * inFraction
                val fadeOutStartX = w * (1f - outFraction)

                val fillPath = Path().apply {
                    moveTo(0f, baseY)
                    if (fadeInSeconds > 0) {
                        cubicTo(
                            fadeInEndX * 0.45f, baseY,
                            fadeInEndX * 0.55f, peakY,
                            fadeInEndX, peakY
                        )
                    } else {
                        lineTo(0f, peakY)
                    }
                    lineTo(fadeOutStartX, peakY)
                    if (fadeOutSeconds > 0) {
                        val outWidth = w - fadeOutStartX
                        cubicTo(
                            fadeOutStartX + outWidth * 0.45f, peakY,
                            fadeOutStartX + outWidth * 0.55f, baseY,
                            w, baseY
                        )
                    } else {
                        lineTo(w, peakY)
                        lineTo(w, baseY)
                    }
                    close()
                }

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(SoftGold.copy(alpha = 0.34f), Color.Transparent),
                        startY = peakY,
                        endY = baseY
                    )
                )

                val strokePath = Path().apply {
                    moveTo(0f, if (fadeInSeconds > 0) baseY else peakY)
                    if (fadeInSeconds > 0) {
                        cubicTo(
                            fadeInEndX * 0.45f, baseY,
                            fadeInEndX * 0.55f, peakY,
                            fadeInEndX, peakY
                        )
                    }
                    lineTo(fadeOutStartX, peakY)
                    if (fadeOutSeconds > 0) {
                        val outWidth = w - fadeOutStartX
                        cubicTo(
                            fadeOutStartX + outWidth * 0.45f, peakY,
                            fadeOutStartX + outWidth * 0.55f, baseY,
                            w, baseY
                        )
                    }
                }

                drawPath(
                    path = strokePath,
                    color = SoftGold,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                drawCircle(SoftGoldLight, radius = 4.dp.toPx(), center = Offset(fadeInEndX, peakY))
                drawCircle(SoftGoldLight, radius = 4.dp.toPx(), center = Offset(fadeOutStartX, peakY))
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (fadeInSeconds == 0) "Instant start" else "In ${fadeInSeconds}s",
                    fontFamily = OutfitFontFamily,
                    fontSize = 11.5.sp,
                    color = if (fadeInSeconds > 0) SoftGold else TextTertiary
                )
                Text(
                    text = "Hold $percent%",
                    fontFamily = OutfitFontFamily,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    text = if (fadeOutSeconds == 0) "Hard stop" else "Out ${fadeOutSeconds}s",
                    fontFamily = OutfitFontFamily,
                    fontSize = 11.5.sp,
                    color = if (fadeOutSeconds > 0) SoftGold else TextTertiary
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleFadeSection(
    title: String,
    subtitle: String,
    seconds: Int,
    onChange: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = title },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontFamily = OutfitFontFamily, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, fontFamily = OutfitFontFamily, color = TextSecondary, fontSize = 12.sp)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = { onChange((seconds - 5).coerceAtLeast(0)) },
                    enabled = seconds > 0,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Default.Remove, contentDescription = "Decrease $title", tint = SoftGold, modifier = Modifier.size(18.dp))
                }
                Text(
                    text = if (seconds == 0) "Off" else "${seconds}s",
                    fontFamily = OswaldFontFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SoftGold,
                    modifier = Modifier.widthIn(min = 34.dp)
                )
                IconButton(
                    onClick = { onChange((seconds + 5).coerceAtMost(60)) },
                    enabled = seconds < 60,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Increase $title", tint = SoftGold, modifier = Modifier.size(18.dp))
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FadePresetSeconds.forEach { preset ->
                val text = if (preset == 0) "Off" else "${preset}s"
                val a11yLabel = if (preset == 0) "$title off" else "$title $preset seconds"
                AudiaGlassChip(
                    label = text,
                    selected = seconds == preset,
                    compact = true,
                    contentDescriptionText = a11yLabel,
                    onClick = { onChange(preset) }
                )
            }
        }
    }
}

@Composable
private fun TimeWheelDeck(
    hour24: Int,
    minute: Int,
    onTimeChanged: (Int, Int) -> Unit
) {
    val currentHour24 by rememberUpdatedState(hour24)
    val currentMinute by rememberUpdatedState(minute)
    val isAm = hour24 < 12
    val hour12 = if (hour24 % 12 == 0) 12 else hour24 % 12
    val hours12 = remember { (1..12).toList() }
    val minutes60 = remember { (0..59).toList() }

    fun toHour24(h12: Int, am: Boolean): Int = when {
        am && h12 == 12 -> 0
        am -> h12
        !am && h12 == 12 -> 12
        else -> h12 + 12
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ConsoleWellBg)
                .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            SnapNumberWheel(
                values = hours12,
                selectedValue = hour12,
                label = "Hour",
                loop = true,
                modifier = Modifier.width(78.dp),
                onValueChange = { newH12 ->
                    onTimeChanged(toHour24(newH12, currentHour24 < 12), currentMinute)
                }
            )
            Text(
                text = ":",
                fontFamily = OswaldFontFamily,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = SoftGold.copy(alpha = 0.75f),
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            SnapNumberWheel(
                values = minutes60,
                selectedValue = minute,
                label = "Minute",
                loop = true,
                modifier = Modifier.width(78.dp),
                onValueChange = { newMin ->
                    onTimeChanged(currentHour24, newMin)
                }
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmPmPill(
                    label = "AM",
                    selected = isAm,
                    onClick = { onTimeChanged(toHour24(hour12, true), minute) }
                )
                AmPmPill(
                    label = "PM",
                    selected = !isAm,
                    onClick = { onTimeChanged(toHour24(hour12, false), minute) }
                )
            }
        }
        Text(
            text = "Swipe numbers up or down to scroll freely",
            fontFamily = OutfitFontFamily,
            fontSize = 11.5.sp,
            color = TextTertiary
        )
    }
}

@Composable
private fun DelayWheelDeck(
    hours: Int,
    minutes: Int,
    onDurationChanged: (Int, Int) -> Unit
) {
    val currentHours by rememberUpdatedState(hours)
    val currentMinutes by rememberUpdatedState(minutes)
    val hourRange = remember { (0..23).toList() }
    val minuteRange = remember { (0..59).toList() }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ConsoleWellBg)
                .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SnapNumberWheel(
                    values = hourRange,
                    selectedValue = hours,
                    label = "Delay hours",
                    loop = false,
                    modifier = Modifier.width(82.dp),
                    onValueChange = { newH -> onDurationChanged(newH, currentMinutes) }
                )
                Text("hours", fontFamily = OutfitFontFamily, fontSize = 11.sp, color = TextSecondary)
            }
            Text(
                text = ":",
                fontFamily = OswaldFontFamily,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                color = SoftGold.copy(alpha = 0.75f),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SnapNumberWheel(
                    values = minuteRange,
                    selectedValue = minutes,
                    label = "Delay minutes",
                    loop = true,
                    modifier = Modifier.width(82.dp),
                    onValueChange = { newM -> onDurationChanged(currentHours, newM) }
                )
                Text("mins", fontFamily = OutfitFontFamily, fontSize = 11.sp, color = TextSecondary)
            }
        }
        Text(
            text = "Swipe numbers up or down to scroll freely",
            fontFamily = OutfitFontFamily,
            fontSize = 11.5.sp,
            color = TextTertiary
        )
    }
}

@Composable
private fun AmPmPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) SoftGold else Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, if (selected) SoftGold else Color.White.copy(alpha = 0.10f)),
        modifier = Modifier.width(56.dp).heightIn(min = 44.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontFamily = OutfitFontFamily,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) Color.Black else TextSecondary
            )
        }
    }
}

/**
 * Continuous snap-fling drum wheel built on LazyColumn + rememberSnapFlingBehavior.
 * Isolates vertical nested scrolling so wheel swipes always roll smoothly inside scrollable sheets.
 */
@Composable
private fun SnapNumberWheel(
    values: List<Int>,
    selectedValue: Int,
    label: String,
    loop: Boolean,
    modifier: Modifier = Modifier,
    formatter: (Int) -> String = { String.format(Locale.getDefault(), "%02d", it) },
    onValueChange: (Int) -> Unit
) {
    if (values.isEmpty()) return
    val size = values.size
    val totalCount = if (loop) size * 200 else size
    val selectedIndexInValues = values.indexOf(selectedValue).coerceAtLeast(0)
    val initialIndex = if (loop) (size * 100) + selectedIndexInValues else selectedIndexInValues

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentOnValueChange by rememberUpdatedState(onValueChange)

    val itemHeight = 42.dp
    val centerIndex by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo
            if (visible.isEmpty()) {
                listState.firstVisibleItemIndex
            } else {
                val viewportMid = (info.viewportStartOffset + info.viewportEndOffset) / 2
                visible.minByOrNull { abs((it.offset + it.size / 2) - viewportMid) }?.index
                    ?: listState.firstVisibleItemIndex
            }
        }
    }

    LaunchedEffect(centerIndex) {
        val value = values[centerIndex % size]
        if (listState.isScrollInProgress) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        if (value != selectedValue) {
            currentOnValueChange(value)
        }
    }

    LaunchedEffect(selectedValue) {
        if (!listState.isScrollInProgress) {
            val currentCentered = values[centerIndex % size]
            if (currentCentered != selectedValue) {
                val targetIndex = if (loop) {
                    val targetSlot = values.indexOf(selectedValue).coerceAtLeast(0)
                    val cycleBase = (centerIndex / size) * size
                    listOf(cycleBase - size + targetSlot, cycleBase + targetSlot, cycleBase + size + targetSlot)
                        .filter { it in 0 until totalCount }
                        .minByOrNull { abs(it - centerIndex) } ?: initialIndex
                } else {
                    values.indexOf(selectedValue).coerceIn(0, size - 1)
                }
                listState.animateScrollToItem(targetIndex)
            }
        }
    }

    // Consume leftover vertical scroll so outer modal never steals wheel flicks at ends
    val wheelNestedScroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                return Offset(0f, available.y)
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                return Velocity(0f, available.y)
            }
        }
    }

    Box(
        modifier = modifier
            .height(itemHeight * 3)
            .semantics { contentDescription = "$label: ${formatter(selectedValue)}" },
        contentAlignment = Alignment.Center
    ) {
        // Center selection highlight band
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .clip(RoundedCornerShape(11.dp))
                .background(SoftGold.copy(alpha = 0.14f))
                .border(1.dp, SoftGold.copy(alpha = 0.40f), RoundedCornerShape(11.dp))
        )

        LazyColumn(
            state = listState,
            flingBehavior = flingBehavior,
            contentPadding = PaddingValues(vertical = itemHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(wheelNestedScroll)
        ) {
            items(count = totalCount) { idx ->
                val value = values[idx % size]
                val isCenter = idx == centerIndex
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(itemHeight)
                        .clickable {
                            if (!isCenter) {
                                scope.launch { listState.animateScrollToItem(idx) }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = formatter(value),
                        fontFamily = OswaldFontFamily,
                        fontSize = if (isCenter) 30.sp else 20.sp,
                        fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Normal,
                        color = if (isCenter) Color.White else Color.White.copy(alpha = 0.34f)
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekDaySelector(
    selectedDays: Set<String>,
    onDayToggle: (String, Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        WeekDayOrder.forEach { day ->
            val isSelected = selectedDays.contains(day)
            val shortLabel = when (day) {
                "MON" -> "M"
                "TUE" -> "Tu"
                "WED" -> "W"
                "THU" -> "Th"
                "FRI" -> "F"
                "SAT" -> "Sa"
                else -> "Su"
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .semantics {
                        contentDescription = day
                        stateDescription = if (isSelected) "Selected" else "Not selected"
                    }
                    .clip(CircleShape)
                    .background(if (isSelected) SoftGold else Color.White.copy(alpha = 0.06f))
                    .border(
                        width = 1.dp,
                        color = if (isSelected) SoftGold else Color.White.copy(alpha = 0.08f),
                        shape = CircleShape
                    )
                    .clickable { onDayToggle(day, isSelected) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = shortLabel,
                    fontFamily = OutfitFontFamily,
                    fontSize = 12.5.sp,
                    color = if (isSelected) Color.Black else TextSecondary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

private data class SchedulePickerItem(
    val uniqueKey: String,
    val title: String,
    val subtitle: String,
    val songs: List<Song>
)

@Composable
private fun ScheduleContentPicker(
    songList: List<Song>,
    playlists: List<ScheduledPlaylistOption>,
    type: String,
    initialSelection: List<Song>,
    onSelected: (String, List<Song>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var queueSelection by remember(type, initialSelection) {
        mutableStateOf(initialSelection.map(Song::uri).toSet())
    }
    val items = remember(type, query, songList, playlists) {
        if (type == "PLAYLIST") {
            playlists.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
                .mapIndexed { index, playlist ->
                    SchedulePickerItem(
                        uniqueKey = "playlist_${playlist.id}_$index",
                        title = playlist.name,
                        subtitle = "${playlist.songs.size} track${if (playlist.songs.size == 1) "" else "s"}",
                        songs = playlist.songs
                    )
                }
        } else {
            val source = if (query.isBlank()) songList else songList.filter {
                it.title.contains(query, true) || it.artist.contains(query, true) ||
                    it.album.contains(query, true) || it.bucketDisplayName.contains(query, true)
            }
            when (type) {
                "ALBUM" -> {
                    source.filter { it.album.isNotBlank() }
                        .groupBy(Song::album)
                        .entries
                        .mapIndexed { index, (albumName, songs) ->
                            SchedulePickerItem(
                                uniqueKey = "album_${albumName}_$index",
                                title = albumName,
                                subtitle = "${songs.size} tracks • ${songs.firstOrNull()?.artist.orEmpty()}",
                                songs = songs
                            )
                        }
                }
                "FOLDER" -> {
                    source.groupBy { it.folderPath.ifBlank { it.bucketDisplayName } }
                        .entries
                        .mapIndexed { index, (path, songs) ->
                            val displayName = songs.firstOrNull()?.bucketDisplayName?.ifBlank { path.substringAfterLast('/') } ?: "Folder"
                            SchedulePickerItem(
                                uniqueKey = "folder_${path}_$index",
                                title = displayName,
                                subtitle = "${songs.size} tracks • $path",
                                songs = songs
                            )
                        }
                }
                "QUEUE" -> {
                    source.mapIndexed { index, song ->
                        SchedulePickerItem(
                            uniqueKey = "multi_${song.id}_${song.uri}_$index",
                            title = song.title.ifBlank { "Unknown Title" },
                            subtitle = song.artist.ifBlank { "Unknown Artist" },
                            songs = listOf(song)
                        )
                    }
                }
                else -> {
                    source.mapIndexed { index, song ->
                        SchedulePickerItem(
                            uniqueKey = "track_${song.id}_${song.uri}_$index",
                            title = song.title.ifBlank { "Unknown Title" },
                            subtitle = song.artist.ifBlank { "Unknown Artist" },
                            songs = listOf(song)
                        )
                    }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search ${type.lowercase()}...", color = TextSecondary) },
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                cursorColor = SoftGold,
                focusedBorderColor = SoftGold,
                unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
            ),
            shape = RoundedCornerShape(12.dp),
            leadingIcon = { Icon(Icons.Default.Search, "Search", tint = TextSecondary) }
        )

        if (items.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when {
                        query.isNotBlank() -> "No matching ${type.lowercase()} found"
                        type == "PLAYLIST" -> "No saved playlists yet"
                        else -> "No audio items available"
                    },
                    fontFamily = OutfitFontFamily,
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(items, key = { it.uniqueKey }) { item ->
                    val isMultiSelect = type == "QUEUE"
                    val itemUri = item.songs.firstOrNull()?.uri
                    val selected = isMultiSelect && itemUri != null && itemUri in queueSelection
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isMultiSelect) {
                                    if (itemUri != null) {
                                        queueSelection = if (selected) queueSelection - itemUri else queueSelection + itemUri
                                    }
                                } else if (item.songs.isNotEmpty()) {
                                    onSelected(item.title, item.songs)
                                }
                            }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(SoftGold.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when (type) {
                                    "FOLDER" -> Icons.Default.Folder
                                    "ALBUM" -> Icons.Default.Album
                                    "PLAYLIST" -> Icons.AutoMirrored.Filled.PlaylistPlay
                                    "QUEUE" -> Icons.AutoMirrored.Filled.QueueMusic
                                    else -> Icons.Default.MusicNote
                                },
                                contentDescription = null,
                                tint = SoftGold
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontFamily = OutfitFontFamily,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.subtitle,
                                fontFamily = OutfitFontFamily,
                                color = TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isMultiSelect) {
                            Checkbox(
                                checked = selected,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(checkedColor = SoftGold)
                            )
                        }
                    }
                    HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                }
            }
        }

        if (type == "QUEUE") {
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = { onSelected("", songList.filter { it.uri in queueSelection }) },
                enabled = queueSelection.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SoftGold)
            ) {
                Text("Use ${queueSelection.size} selected tracks", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun formatTime(hour: Int, minute: Int): String {
    val amPm = if (hour < 12) "AM" else "PM"
    val hour12 = if (hour % 12 == 0) 12 else hour % 12
    return String.format(Locale.getDefault(), "%02d:%02d %s", hour12, minute, amPm)
}
