package com.example.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState as AndroidPlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File

/**
 * Foreground mediaPlayback service that keeps audiobook playback (both offline WAV and Live Google TTS)
 * alive while the app is minimized or the device is locked, providing native lock-screen controls
 * and Bluetooth/headset media button support on Galaxy S26 Ultra (One UI) and OnePlus 12 (OxygenOS).
 */
class AudiobookPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var audioEngine: AudiobookAudioEngine
    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var cachedCoverPath: String? = null
    private var cachedCoverBitmap: Bitmap? = null
    private var isForegroundStarted = false

    override fun onCreate() {
        super.onCreate()
        audioEngine = AudiobookAppContainer.getInstance(this).audioEngine
        createNotificationChannel()
        initMediaSession()
        observePlaybackState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> audioEngine.togglePlayPause()
            ACTION_PREV -> audioEngine.previousChapter()
            ACTION_NEXT -> audioEngine.nextChapter()
            ACTION_REWIND -> audioEngine.skipDeltaMs(-15_000L)
            ACTION_FORWARD -> audioEngine.skipDeltaMs(30_000L)
            ACTION_STOP -> {
                audioEngine.pause()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                updateMediaSessionAndNotification(audioEngine.playbackState.value)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun initMediaSession() {
        val session = MediaSession(this, "FolioVoiceMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    audioEngine.play()
                }

                override fun onPause() {
                    audioEngine.pause()
                }

                override fun onSkipToNext() {
                    audioEngine.nextChapter()
                }

                override fun onSkipToPrevious() {
                    audioEngine.previousChapter()
                }

                override fun onRewind() {
                    audioEngine.skipDeltaMs(-15_000L)
                }

                override fun onFastForward() {
                    audioEngine.skipDeltaMs(30_000L)
                }

                override fun onSeekTo(pos: Long) {
                    audioEngine.seekToMs(pos)
                }

                override fun onStop() {
                    audioEngine.pause()
                    stopForegroundCompat()
                    stopSelf()
                }
            })
            isActive = true
        }
        mediaSession = session
    }

    private fun observePlaybackState() {
        serviceScope.launch {
            audioEngine.playbackState.collectLatest { state ->
                if (state.activeBookId == null) {
                    releaseWakeLock()
                    stopForegroundCompat()
                    stopSelf()
                } else {
                    if (state.isPlaying) acquireWakeLock() else releaseWakeLock()
                    updateMediaSessionAndNotification(state)
                }
            }
        }
    }

    private fun updateMediaSessionAndNotification(state: PlaybackState) {
        val session = mediaSession ?: return
        val chapterTitle = state.currentChapter?.title ?: "Chapter ${state.currentChapterIndex + 1}"
        val artwork = loadArtwork(state.coverPath)

        val metadataBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, chapterTitle)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, state.bookTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, state.author)
            .putLong(
                MediaMetadata.METADATA_KEY_DURATION,
                if (state.mode == PlaybackMode.AUDIO_FILE) state.durationMs else -1L
            )
        if (artwork != null) {
            metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
        }
        session.setMetadata(metadataBuilder.build())

        val actions = AndroidPlaybackState.ACTION_PLAY or
            AndroidPlaybackState.ACTION_PAUSE or
            AndroidPlaybackState.ACTION_PLAY_PAUSE or
            AndroidPlaybackState.ACTION_SKIP_TO_PREVIOUS or
            AndroidPlaybackState.ACTION_SKIP_TO_NEXT or
            AndroidPlaybackState.ACTION_REWIND or
            AndroidPlaybackState.ACTION_FAST_FORWARD or
            AndroidPlaybackState.ACTION_SEEK_TO or
            AndroidPlaybackState.ACTION_STOP

        val pbState = AndroidPlaybackState.Builder()
            .setActions(actions)
            .setState(
                if (state.isPlaying) AndroidPlaybackState.STATE_PLAYING else AndroidPlaybackState.STATE_PAUSED,
                if (state.mode == PlaybackMode.AUDIO_FILE) state.positionMs else AndroidPlaybackState.PLAYBACK_POSITION_UNKNOWN,
                if (state.isPlaying) state.speechRate else 0f
            )
            .build()
        session.setPlaybackState(pbState)

        val notification = buildNotification(state, chapterTitle, artwork, session)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (state.isPlaying) {
            startForegroundCompat(notification)
        } else if (isForegroundStarted) {
            // Keep rich paused media notification visible on lock screen while relaxing wake lock
            nm.notify(NOTIFICATION_ID, notification)
        } else {
            startForegroundCompat(notification)
        }
    }

    private fun buildNotification(
        state: PlaybackState,
        chapterTitle: String,
        artwork: Bitmap?,
        session: MediaSession
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Previous",
            servicePendingIntent(ACTION_PREV, 1)
        ).build()

        val playPauseAction = Notification.Action.Builder(
            Icon.createWithResource(
                this,
                if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            ),
            if (state.isPlaying) "Pause" else "Play",
            servicePendingIntent(ACTION_PLAY_PAUSE, 2)
        ).build()

        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Next",
            servicePendingIntent(ACTION_NEXT, 3)
        ).build()

        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "Close",
            servicePendingIntent(ACTION_STOP, 4)
        ).build()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val modeLabel = if (state.mode == PlaybackMode.AUDIO_FILE) "Audiobook WAV" else "Live Narration"

        return builder
            .setSmallIcon(R.drawable.ic_notification_audio)
            .setContentTitle(state.bookTitle)
            .setContentText("$chapterTitle · $modeLabel")
            .setSubText(state.author)
            .setLargeIcon(artwork)
            .setContentIntent(contentPendingIntent)
            .setOngoing(state.isPlaying)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, AudiobookPlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun startForegroundCompat(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
        } catch (_: Exception) {
            // Gracefully handle foreground restriction edge cases
        }
    }

    private fun stopForegroundCompat() {
        if (isForegroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundStarted = false
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FolioVoice:AudiobookPlayback").apply {
                setReferenceCounted(false)
            }
        }
        if (wakeLock?.isHeld == false) {
            // 4-hour safety timeout, refreshed on chapter change / released on pause
            wakeLock?.acquire(4 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    private fun loadArtwork(coverPath: String?): Bitmap? {
        if (coverPath == cachedCoverPath && cachedCoverBitmap != null) {
            return cachedCoverBitmap
        }
        cachedCoverPath = coverPath
        cachedCoverBitmap = runCatching {
            val file = coverPath?.let { File(it) }
            if (file != null && file.exists()) {
                BitmapFactory.decodeFile(file.absolutePath)
            } else {
                BitmapFactory.decodeResource(resources, R.drawable.img_cover_classic_1797169518498)
            }
        }.getOrNull()
        return cachedCoverBitmap
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Audiobook Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controls for minimized and lock-screen audiobook playback"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        releaseWakeLock()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "foliovoice_playback_channel"
        private const val NOTIFICATION_ID = 4201

        const val ACTION_SYNC = "com.example.action.SYNC"
        const val ACTION_PLAY_PAUSE = "com.example.action.PLAY_PAUSE"
        const val ACTION_PREV = "com.example.action.PREV"
        const val ACTION_NEXT = "com.example.action.NEXT"
        const val ACTION_REWIND = "com.example.action.REWIND"
        const val ACTION_FORWARD = "com.example.action.FORWARD"
        const val ACTION_STOP = "com.example.action.STOP"

        fun startOrSync(context: Context) {
            val intent = Intent(context.applicationContext, AudiobookPlaybackService::class.java)
                .setAction(ACTION_SYNC)
            runCatching {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }
    }
}
