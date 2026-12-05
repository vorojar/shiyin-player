package com.fujimusic.player.player

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.fujimusic.player.LockScreenActivity
import com.fujimusic.player.MainActivity
import com.fujimusic.player.R
import com.fujimusic.player.data.MusicRepository

class PlaybackService : MediaSessionService() {

    companion object {
        const val LOCK_SCREEN_CHANNEL_ID = "shiyin_lock_screen_channel"
        const val LOCK_SCREEN_NOTIF_ID = 2048
    }

    private var mediaSession: MediaSession? = null
    private var screenStateReceiver: BroadcastReceiver? = null
    private var lastLaunchAttemptMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        ensureLockScreenChannel()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_NOW_PLAYING, true)
        }
        val sessionPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionPendingIntent)
            .build()

        val repository = MusicRepository(this)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                val activePlayer = mediaSession?.player
                val isPlaying = activePlayer?.isPlaying == true
                val enabled = repository.isLockScreenEnabled()
                Log.i("ShiyinLock", "onReceive action=$action playing=$isPlaying enabled=$enabled visible=${LockScreenActivity.isVisible}")
                if (!isPlaying || !enabled) return

                when (action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        launchLockScreenIfNeeded()
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        val km = getSystemService(KeyguardManager::class.java)
                        if (km?.isKeyguardLocked == true && !LockScreenActivity.isVisible) {
                            launchLockScreenIfNeeded()
                        }
                    }
                }
            }
        }
        screenStateReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    private fun ensureLockScreenChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(LOCK_SCREEN_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    LOCK_SCREEN_CHANNEL_ID,
                    "全屏专辑锁屏",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "播放音乐锁屏时展示全屏专辑封面"
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun launchLockScreenIfNeeded() {
        val now = System.currentTimeMillis()
        if (now - lastLaunchAttemptMs < 600L) return
        lastLaunchAttemptMs = now

        val lockIntent = Intent(this, LockScreenActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
        }

        // 1. Direct launch (succeeds immediately when SYSTEM_ALERT_WINDOW is granted or app is foreground)
        runCatching { startActivity(lockIntent) }

        // 2. Android 14/15 AOSP BAL-exempt fallback via silent Full-Screen Intent notification
        if (!Settings.canDrawOverlays(this)) {
            runCatching {
                val fullScreenPi = PendingIntent.getActivity(
                    this,
                    LOCK_SCREEN_NOTIF_ID,
                    lockIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(this, LOCK_SCREEN_CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(getString(R.string.app_name))
                    .setContentText("正在播放")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_CALL)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setSilent(true)
                    .setAutoCancel(true)
                    .setTimeoutAfter(3500L)
                    .setFullScreenIntent(fullScreenPi, true)
                    .build()
                getSystemService(NotificationManager::class.java)
                    ?.notify(LOCK_SCREEN_NOTIF_ID, notification)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        screenStateReceiver?.let {
            runCatching { unregisterReceiver(it) }
        }
        screenStateReceiver = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
