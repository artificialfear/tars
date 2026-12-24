package com.artificialfear.tars.car

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player

/**
 * Borrows the speakers instead of taking them, so music or a podcast picks up again when he's done. (The player's own
 * handling always takes them for good.) The player isn't paused while he's still listening or thinking: the speech
 * recognizer borrows the speakers then, and he simply asks for them back when he has something to say.
 */
class Focus(context: Context, private val player: Player) : Player.Listener, AudioManager.OnAudioFocusChangeListener {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener(this, Handler(Looper.getMainLooper())).build()
    private var have = false
    private var held = false       // paused by a call or a direction, to go on afterwards

    override fun onEvents(player: Player, events: Player.Events) {
        if (!events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) return
        val busy = player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY
        if (player.playWhenReady && busy) {
            held = false
            if (!have) {
                have = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                if (!have && player.playbackState == Player.STATE_READY) player.pause()     // on a call
            }
        } else if (!held) drop()
    }

    override fun onAudioFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> { have = true; if (held) { held = false; player.play() } }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS -> {
                have = false
                if (player.playbackState == Player.STATE_READY && player.playWhenReady) {
                    held = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    player.pause()
                }
            }
        }
    }

    fun drop() { held = false; have = false; audio.abandonAudioFocusRequest(request) }
}
