package com.eplaytime.app.service

import com.eplaytime.app.R

import android.content.ContentUris
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.eplaytime.app.data.repository.MusicRepository
import com.eplaytime.app.data.dao.PlaylistDao
import com.eplaytime.app.data.model.Playlist
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.eplaytime.app.util.AudioEffectManager

@AndroidEntryPoint
class MusicService : MediaLibraryService() {

    companion object {
        const val ACTION_PLAY_ALARM = "com.eplaytime.app.action.PLAY_ALARM"
        const val ACTION_STOP_ALARM = "com.eplaytime.app.action.STOP_ALARM"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        private const val EXTRA_SCHEDULE_AUTH = "schedule_auth"
        private val scheduleNonce = java.util.UUID.randomUUID().toString()
        internal const val ACTION_GET_SCHEDULE_PLAYBACK_STATUS = "ACTION_GET_SCHEDULE_PLAYBACK_STATUS"

        // Raw service starts are exported for Media3; scheduled commands need process-local proof.
        internal fun scheduleIntent(context: android.content.Context, taskId: Long) =
            Intent(context, MusicService::class.java).setAction(ACTION_PLAY_ALARM)
                .putExtra(EXTRA_ALARM_ID, taskId).putExtra(EXTRA_SCHEDULE_AUTH, scheduleNonce)

        internal fun stopScheduleIntent(context: android.content.Context, expectedTaskId: Long = -1) =
            Intent(context, MusicService::class.java).setAction(ACTION_STOP_ALARM)
                .putExtra(EXTRA_SCHEDULE_AUTH, scheduleNonce).putExtra(EXTRA_ALARM_ID, expectedTaskId)
        const val NOTIFICATION_ID_ALARM = 12345
        private const val TAG = "MusicService"

        // Android Auto & MediaBrowser navigation constants
        const val MEDIA_ROOT_ID = "root"
        const val MEDIA_CATEGORY_TRACKS = "category_tracks"
        const val MEDIA_CATEGORY_PLAYLISTS = "category_playlists"
        const val MEDIA_CATEGORY_ALBUMS = "category_albums"
        const val MEDIA_CATEGORY_ARTISTS = "category_artists"
        const val MEDIA_CATEGORY_FAVORITES = "category_favorites"
    }

    @Inject
    lateinit var musicRepository: MusicRepository
    @Inject
    lateinit var favoritesRepository: com.eplaytime.app.data.repository.FavoritesRepository
    @Inject
    lateinit var playlistDao: com.eplaytime.app.data.dao.PlaylistDao
    @Inject
    lateinit var scheduledTaskDao: com.eplaytime.app.data.dao.ScheduledTaskDao

    private var player: ExoPlayer? = null
    private var mediaSession: MediaLibrarySession? = null
    private lateinit var scheduledSession: ScheduledPlaybackSession
    private val serviceScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate
    )
    private var radioRetryCount = 0
    private var radioFallbackTried = false
    private val retryHandler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            if (showScheduledNotification()) scheduledSession.recover()
            return START_STICKY
        }
        if (intent.action == ACTION_PLAY_ALARM || intent.action == ACTION_STOP_ALARM) {
            if (intent.getStringExtra(EXTRA_SCHEDULE_AUTH) != scheduleNonce) {
                Log.w(TAG, "Rejected unauthorised scheduled playback command")
                if (!scheduledSession.isActive && player?.playWhenReady != true) stopSelf(startId)
                return START_NOT_STICKY
            }
            if (!showScheduledNotification()) return START_NOT_STICKY
            if (intent.action == ACTION_STOP_ALARM) scheduledSession.stop(expectedTaskId = intent.getLongExtra(EXTRA_ALARM_ID, -1))
            else scheduledSession.start(intent.getLongExtra(EXTRA_ALARM_ID, -1))
            return START_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun showScheduledNotification(): Boolean {
        return try {
            val manager = getSystemService(android.app.NotificationManager::class.java)
            val channelId = "scheduled_playback_v2"
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(android.app.NotificationChannel(
                    channelId, "Scheduled playback", android.app.NotificationManager.IMPORTANCE_LOW
                ).apply { setSound(null, null); enableVibration(false) })
            }
            val stop = android.app.PendingIntent.getBroadcast(this, 1,
                Intent(this, com.eplaytime.app.receiver.AlarmReceiver::class.java)
                    .setAction(ACTION_STOP_ALARM),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
            val notification = androidx.core.app.NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.drawable.ic_audia_notification)
                .setContentTitle("Scheduled playback")
                .setContentText("Your music session is active")
                .setSilent(true).setOnlyAlertOnce(true).setOngoing(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop)
                .build()
            androidx.core.app.ServiceCompat.startForeground(this, NOTIFICATION_ID_ALARM, notification,
                if (android.os.Build.VERSION.SDK_INT >= 29)
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
            true
        } catch (error: Exception) {
            Log.e(TAG, "Cannot start scheduled foreground playback", error)
            stopSelf()
            false
        }
    }

    // Callback for MediaSession & Android Auto MediaLibrary events
    @OptIn(UnstableApi::class)
    private val sessionCallback = object : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val isInternal = controller.uid == android.os.Process.myUid()
            if (!isInternal && !controller.isTrusted) return MediaSession.ConnectionResult.reject()
            val sessionCommandsBuilder = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
            // Security: only expose internal DSP session ID command to Audia's own verified process
            if (isInternal) {
                sessionCommandsBuilder.add(SessionCommand("ACTION_GET_AUDIO_SESSION_ID", Bundle.EMPTY))
                sessionCommandsBuilder.add(SessionCommand(ACTION_GET_SCHEDULE_PLAYBACK_STATUS, Bundle.EMPTY))
            }
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommandsBuilder.build())
                .build()
        }

        override fun onPlayerInteractionFinished(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            playerCommands: Player.Commands
        ) {
            if (playerCommands.contains(Player.COMMAND_STOP) && scheduledSession.isActive) {
                scheduledSession.stop()
            }
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val rootItem = MediaItem.Builder()
                .setMediaId(MEDIA_ROOT_ID)
                .setMediaMetadata(
                    androidx.media3.common.MediaMetadata.Builder()
                        .setTitle("Audia")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val settable = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            serviceScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    var currentSongs = musicRepository.songs.value
                    if (currentSongs.isEmpty()) {
                        currentSongs = musicRepository.getAllSongs()
                    }
                    val items = buildMediaChildren(parentId, currentSongs)
                    val pagedItems = if (pageSize > 0 && page >= 0) {
                        val fromIndex = (page * pageSize).coerceAtMost(items.size)
                        val toIndex = (fromIndex + pageSize).coerceAtMost(items.size)
                        items.subList(fromIndex, toIndex)
                    } else {
                        items.take(100) // Safe clamp preventing IPC Binder TransactionTooLargeException
                    }
                    settable.set(LibraryResult.ofItemList(ImmutableList.copyOf(pagedItems), params))
                } catch (e: Exception) {
                    Log.e(TAG, "Error building media children for $parentId", e)
                    settable.set(LibraryResult.ofItemList(ImmutableList.of(), params))
                }
            }
            return settable
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            if (mediaId.startsWith("song_")) {
                val songId = mediaId.removePrefix("song_").toLongOrNull()
                val song = musicRepository.songs.value.find { it.id == songId }
                if (song != null) {
                    return Futures.immediateFuture(LibraryResult.ofItem(songToMediaItem(song), null))
                }
            }
            return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>
        ): ListenableFuture<List<MediaItem>> {
            val currentSongs = musicRepository.songs.value
            val internal = controller.uid == android.os.Process.myUid()
            val resolvedItems = mediaItems.mapNotNull { item ->
                if (!internal) {
                    val songId = item.mediaId.takeIf { it.startsWith("song_") }?.removePrefix("song_")?.toLongOrNull()
                    currentSongs.find { it.id == songId }?.let(::songToMediaItem)
                } else if (item.requestMetadata.mediaUri != null) {
                    item
                } else {
                    val idStr = item.mediaId
                    if (idStr.startsWith("song_")) {
                        val songId = idStr.removePrefix("song_").toLongOrNull()
                        val song = currentSongs.find { it.id == songId }
                        if (song != null) songToMediaItem(song) else item
                    } else item
                }
            }
            return Futures.immediateFuture(resolvedItems)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            session.notifySearchResultChanged(browser, query, 50, params)
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val settable = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            serviceScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    var currentSongs = musicRepository.songs.value
                    if (currentSongs.isEmpty()) {
                        currentSongs = musicRepository.getAllSongs()
                    }
                    val q = query.trim().lowercase()
                    val matched = currentSongs.filter {
                        it.title.lowercase().contains(q) ||
                        it.artist.lowercase().contains(q) ||
                        it.album.lowercase().contains(q)
                    }.take(50).map { songToMediaItem(it) }
                    settable.set(LibraryResult.ofItemList(ImmutableList.copyOf(matched), params))
                } catch (e: Exception) {
                    Log.e(TAG, "Error performing search for $query", e)
                    settable.set(LibraryResult.ofItemList(ImmutableList.of(), params))
                }
            }
            return settable
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            command: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            val isInternal = controller.uid == android.os.Process.myUid()
            if (!isInternal) {
                Log.w(TAG, "Rejected custom command ${command.customAction} from external controller: ${controller.packageName} (UID: ${controller.uid})")
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
            }
            return try {
                val action = command.customAction
                if (action == "ACTION_GET_AUDIO_SESSION_ID") {
                    val sessionId = player?.audioSessionId?.takeIf { it != C.AUDIO_SESSION_ID_UNSET && it > 0 }
                        ?: AudioEffectManager.activeSessionId.value
                    if (sessionId > 0) {
                        AudioEffectManager.initialize(sessionId)
                    }
                    val extras = Bundle().apply {
                        putInt("AUDIO_SESSION_ID", sessionId)
                    }
                    Log.d(TAG, "Responding to ACTION_GET_AUDIO_SESSION_ID with session: $sessionId")
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, extras))
                } else if (action == ACTION_GET_SCHEDULE_PLAYBACK_STATUS) {
                    val status = SchedulePlaybackState.status.value
                    val extras = Bundle().apply {
                        putLong("TASK_ID", status.taskId)
                        putBoolean("IS_PREVIEW", status.isPreview)
                        putInt("EFFECTIVE_PERCENT", status.effectivePercent)
                        putFloat("PLAYER_GAIN", status.gain)
                    }
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, extras))
                } else {
                    Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling custom command", e)
                Futures.immediateFuture(SessionResult(SessionError.ERROR_UNKNOWN))
            }
        }
    }

    private fun buildBrowsableItem(id: String, title: String, subtitle: String): MediaItem {
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .build()
            )
            .build()
    }

    private fun songToMediaItem(song: com.eplaytime.app.data.model.Song): MediaItem {
        val songUri = if (song.uri.isNotBlank()) {
            Uri.parse(song.uri)
        } else {
            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, song.id)
        }
        return MediaItem.Builder()
            .setMediaId("song_${song.id}")
            .setUri(songUri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(songUri).build())
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(song.title)
                    .setArtist(song.artist)
                    .setAlbumTitle(song.album)
                    .setArtworkUri(song.albumArtUri?.let { Uri.parse(it) })
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    private fun favoriteToMediaItem(fav: com.eplaytime.app.data.database.FavoriteSong): MediaItem {
        val songUri = if (fav.uri.isNotBlank()) {
            Uri.parse(fav.uri)
        } else {
            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, fav.id)
        }
        return MediaItem.Builder()
            .setMediaId("song_${fav.id}")
            .setUri(songUri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(songUri).build())
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(fav.title)
                    .setArtist(fav.artist)
                    .setArtworkUri(fav.albumArtUri?.let { Uri.parse(it) })
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    private suspend fun buildMediaChildren(parentId: String, songs: List<com.eplaytime.app.data.model.Song>): List<MediaItem> {
        val favorites = try {
            favoritesRepository.getAllFavorites().firstOrNull() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        return when (parentId) {
            MEDIA_ROOT_ID -> {
                listOf(
                    buildBrowsableItem(MEDIA_CATEGORY_TRACKS, "All Songs", "${songs.size} tracks"),
                    buildBrowsableItem(MEDIA_CATEGORY_PLAYLISTS, "Playlists", "Custom playlists"),
                    buildBrowsableItem(MEDIA_CATEGORY_ALBUMS, "Albums", "Browse by album"),
                    buildBrowsableItem(MEDIA_CATEGORY_ARTISTS, "Artists", "Browse by artist"),
                    buildBrowsableItem(MEDIA_CATEGORY_FAVORITES, "Favorites", "${favorites.size} tracks")
                )
            }
            MEDIA_CATEGORY_TRACKS -> {
                songs.map { songToMediaItem(it) }
            }
            MEDIA_CATEGORY_PLAYLISTS -> {
                val playlists: List<Playlist> = try {
                    playlistDao.getAllPlaylists().firstOrNull() ?: emptyList()
                } catch (e: Exception) {
                    emptyList()
                }
                playlists.map { playlist ->
                    buildBrowsableItem(
                        "playlist_${playlist.id}",
                        playlist.name,
                        playlist.description.ifBlank { "Playlist" }
                    )
                }
            }
            MEDIA_CATEGORY_FAVORITES -> {
                favorites.map { favoriteToMediaItem(it) }
            }
            MEDIA_CATEGORY_ALBUMS -> {
                songs.groupBy { it.album }.map { (albumName, albumSongs) ->
                    val firstSong = albumSongs.firstOrNull()
                    val mediaMetadata = androidx.media3.common.MediaMetadata.Builder()
                        .setTitle(albumName.ifBlank { "Unknown Album" })
                        .setArtist(firstSong?.artist ?: "Unknown Artist")
                        .setArtworkUri(firstSong?.albumArtUri?.let { Uri.parse(it) })
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                    MediaItem.Builder()
                        .setMediaId("album_$albumName")
                        .setMediaMetadata(mediaMetadata)
                        .build()
                }
            }
            MEDIA_CATEGORY_ARTISTS -> {
                songs.groupBy { it.artist }.map { (artistName, artistSongs) ->
                    val firstSong = artistSongs.firstOrNull()
                    val mediaMetadata = androidx.media3.common.MediaMetadata.Builder()
                        .setTitle(artistName.ifBlank { "Unknown Artist" })
                        .setArtworkUri(firstSong?.albumArtUri?.let { Uri.parse(it) })
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                    MediaItem.Builder()
                        .setMediaId("artist_$artistName")
                        .setMediaMetadata(mediaMetadata)
                        .build()
                }
            }
            else -> {
                when {
                    parentId.startsWith("album_") -> {
                        val albumName = parentId.removePrefix("album_")
                        songs.filter { it.album == albumName }.map { songToMediaItem(it) }
                    }
                    parentId.startsWith("artist_") -> {
                        val artistName = parentId.removePrefix("artist_")
                        songs.filter { it.artist == artistName }.map { songToMediaItem(it) }
                    }
                    parentId.startsWith("playlist_") -> {
                        val playlistId = parentId.removePrefix("playlist_").toLongOrNull() ?: return emptyList()
                        val items = try {
                            playlistDao.getPlaylistItemsDirect(playlistId)
                        } catch (e: Exception) {
                            emptyList()
                        }
                        items.map { item ->
                            val mediaMetadata = androidx.media3.common.MediaMetadata.Builder()
                                .setTitle(item.title)
                                .setArtist(item.artist)
                                .setAlbumTitle(item.album)
                                .setArtworkUri(item.albumArtUri?.let { Uri.parse(it) })
                                .setIsBrowsable(false)
                                .setIsPlayable(true)
                                .build()
                            MediaItem.Builder()
                                .setMediaId("song_${item.songId}")
                                .setUri(item.songUri)
                                .setMediaMetadata(mediaMetadata)
                                .build()
                        }
                    }
                    else -> emptyList()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        initializePlayer()
        scheduledSession = ScheduledPlaybackSession(this, player!!, scheduledTaskDao, serviceScope) {
            if (player?.playWhenReady != true) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else getSystemService(android.app.NotificationManager::class.java).cancel(NOTIFICATION_ID_ALARM)
        }
        player?.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                radioRetryCount = 0
                radioFallbackTried = false
                scheduledSession.onQueueChanged()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                com.eplaytime.app.util.FirebaseDiagnostics.recordPlaybackState(if (isPlaying) "PLAYING" else "PAUSED")
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (scheduledSession.isActive && playbackState == Player.STATE_ENDED) {
                    scheduledSession.stop("COMPLETED")
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (scheduledSession.isActive) {
                    scheduledSession.stop("FAILED")
                    return
                }
                val exo = player ?: return
                val item = exo.currentMediaItem ?: return
                if (!item.mediaId.startsWith("radio:")) return

                val fallback = item.mediaMetadata.extras?.getString("fallback_url").orEmpty()
                if (!radioFallbackTried && fallback.isNotBlank() &&
                    item.localConfiguration?.uri?.toString() != fallback
                ) {
                    radioFallbackTried = true
                    exo.setMediaItem(item.buildUpon().setUri(fallback).build())
                    exo.prepare()
                    exo.play()
                    return
                }

                if (radioRetryCount < 3) {
                    val delayMs = 1_000L shl radioRetryCount
                    radioRetryCount++
                    retryHandler.postDelayed({
                        player?.takeIf { it.currentMediaItem?.mediaId == item.mediaId }?.let {
                            it.prepare()
                            it.play()
                        }
                    }, delayMs)
                }
            }
        })
    }

    @OptIn(UnstableApi::class)
    private fun initializePlayer() {
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL) // Keep CPU awake
            .build()

        val audioManager = getSystemService(AUDIO_SERVICE) as? android.media.AudioManager
        val generatedSessionId = audioManager?.generateAudioSessionId() ?: C.AUDIO_SESSION_ID_UNSET
        if (generatedSessionId > 0 && generatedSessionId != C.AUDIO_SESSION_ID_UNSET) {
            try {
                player?.setAudioSessionId(generatedSessionId)
                AudioEffectManager.initialize(generatedSessionId)
                Log.d(TAG, "Assigned proactive audioSessionId: $generatedSessionId to ExoPlayer")
            } catch (e: Exception) {
                Log.e(TAG, "Failed setting audioSessionId on ExoPlayer", e)
            }
        }

        // Intent to open app when clicking notification
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(this, com.eplaytime.app.MainActivity::class.java)
        val pendingIntent = android.app.PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )

        val controllerPlayer = object : androidx.media3.common.ForwardingPlayer(player!!) {
            override fun setVolume(volume: Float) {
                if (!SchedulePlaybackState.isActive) super.setVolume(volume)
            }
        }
        mediaSession = MediaLibrarySession.Builder(this, controllerPlayer, sessionCallback)
            .setId("MusicService")
            .setSessionActivity(pendingIntent)
            .build()

        // Ensure Notification Channel for Media Playback has VISIBILITY_PUBLIC for Android 11/12 Lock Screen
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val nm = getSystemService(android.app.NotificationManager::class.java)
            val channel = android.app.NotificationChannel(
                "default_channel_id",
                "Music Playback",
                android.app.NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Playback controls and lock screen media controls"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
            }
            nm?.createNotificationChannel(channel)
        }

        try {
            val notificationProvider = androidx.media3.session.DefaultMediaNotificationProvider.Builder(this)
                .setChannelId("default_channel_id")
                .setChannelName(R.string.app_name)
                .build()
            notificationProvider.setSmallIcon(R.drawable.ic_audia_notification)
            setMediaNotificationProvider(notificationProvider)
            Log.d(TAG, "Custom DefaultMediaNotificationProvider configured with ic_audia_notification & lockscreen visibility")
        } catch (e: Exception) {
            Log.w(TAG, "Could not set custom MediaNotificationProvider: ${e.message}")
        }
            
        player?.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId != 0 && audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
                    AudioEffectManager.initialize(audioSessionId)
                    Log.d(TAG, "ExoPlayer onAudioSessionIdChanged: $audioSessionId")
                }
            }
        })
        val initialSessionId = player?.audioSessionId ?: 0
        if (initialSessionId != 0 && initialSessionId != C.AUDIO_SESSION_ID_UNSET) {
            AudioEffectManager.initialize(initialSessionId)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaSession
    }

    override fun onDestroy() {
        retryHandler.removeCallbacksAndMessages(null)
        scheduledSession.close()
        serviceScope.cancel()
        AudioEffectManager.release()
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (!scheduledSession.isActive && (player?.playWhenReady == false || player?.mediaItemCount == 0)) {
            stopSelf()
        }
    }
}
