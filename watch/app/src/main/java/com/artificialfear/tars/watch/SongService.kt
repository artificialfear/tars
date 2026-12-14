package com.artificialfear.tars.watch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.concurrent.thread

/**
 * Plays a routine's song on the watch when the Movie Room TV is off (Rip and Tear from the watch),
 * and runs Stand Down when it ends, so the lights never stay on the routine. A notification lets you
 * stop it early (which also runs Stand Down). Stand Down run any other way just stops the song.
 */
class SongService : Service() {

    companion object {
        private const val CHANNEL = "song"
        private const val ID = 7
        const val ACTION_PLAY = "play"
        const val ACTION_STOP_AND_STAND_DOWN = "standDown"
        const val ACTION_STOP = "stop"

        fun play(context: Context, song: Song) {
            val i = Intent(context, SongService::class.java).setAction(ACTION_PLAY)
                .putExtra("url", song.url).putExtra("name", song.name).putExtra("standDown", song.standDown)
            context.startForegroundService(i)
        }

        /** Stand Down was run some other way: just stop the song. */
        fun stop(context: Context) {
            if (running) context.startService(Intent(context, SongService::class.java).setAction(ACTION_STOP))
        }

        @Volatile var running = false
    }

    private var player: ExoPlayer? = null
    private var standDown: String? = null
    private var ended = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> start(intent)
            ACTION_STOP_AND_STAND_DOWN -> finish(true)
            ACTION_STOP -> finish(false)
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun start(intent: Intent) {
        val url = intent.getStringExtra("url") ?: run { stopSelf(); return }
        val name = intent.getStringExtra("name") ?: "Song"
        standDown = intent.getStringExtra("standDown")
        ended = false
        running = true
        startForeground(ID, notification(name), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        player?.release()
        val attrs = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        val p = ExoPlayer.Builder(this).setAudioAttributes(attrs, true).build()
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) finish(true)
            }
            override fun onPlayerError(error: PlaybackException) {
                toast("Song didn't play: " + error.errorCodeName)
                finish(true)
            }
        })
        p.setMediaItem(MediaItem.fromUri(url))
        p.prepare()
        p.play()
        player = p
    }

    /** Stops the song; with [runStandDown], also ends the routine's lights. */
    private fun finish(runStandDown: Boolean) {
        if (ended) return
        ended = true
        running = false
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        val sd = standDown
        if (runStandDown && sd != null) {
            val prefs = Prefs(this)
            thread {
                val err = runCatching { Uplink(prefs).runScene(sd) }.exceptionOrNull()
                if (err != null) toast("Stand Down failed: " + (err.message ?: "the house didn't answer"))
            }
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(name: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Routine songs", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 1, Intent(this, SongService::class.java).setAction(ACTION_STOP_AND_STAND_DOWN),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tars)
            .setContentTitle(name)
            .setContentText("Playing on the watch. Stand Down when it ends.")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stand Down", stop).build())
            .build()
    }

    private fun toast(msg: String) = Handler(Looper.getMainLooper()).post { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }

    override fun onDestroy() {
        running = false
        player?.release(); player = null
        super.onDestroy()
    }
}
