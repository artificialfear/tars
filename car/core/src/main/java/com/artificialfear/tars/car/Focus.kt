package com.artificialfear.tars.car

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.media3.common.Player

/**
 * Borrows the speakers instead of taking them, so music or a podcast picks up again when he's done. (The player's own
 * handling always takes them for good.) The player isn't paused while he's still listening or thinking: the speech
 * recognizer borrows the speakers then, and he simply asks for them back when he has something to say.
 *
 * [insist] (TARS Home): since Android 15 an app that isn't on the phone's screen may be refused the speakers outright. He
 * then speaks anyway, unless there's a call, and for anything longer than a garage line presses pause and play himself.
 *
 * [quiet] (the garage): music is only turned down while he says a line, and plays normally while the door moves.
 */
class Focus(context: Context, private val player: Player, private val insist: Boolean = false, private val quiet: () -> Boolean) : Player.Listener, AudioManager.OnAudioFocusChangeListener {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val borrow = request(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
    private val duck = request(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
    private var using = borrow
    private fun request(gain: Int) = AudioFocusRequest.Builder(gain)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener(this, Handler(Looper.getMainLooper())).build()
    private var have = false
    private var held = false       // paused by a call or a direction, to go on afterwards

    override fun onEvents(player: Player, events: Player.Events) {
        if (!events.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) return
        val q = quiet()
        val busy = player.playbackState == Player.STATE_READY || (player.playbackState == Player.STATE_BUFFERING && !q)
        if (player.playWhenReady && busy) {
            held = false
            val want = if (q) duck else borrow
            if (have && using !== want) drop()
            if (!have) {
                using = want
                have = audio.requestAudioFocus(want) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                if (!have) refused(q)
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

    private var pressed = false
    private fun refused(q: Boolean) {
        if (!insist || audio.mode != AudioManager.MODE_NORMAL) { if (player.playbackState == Player.STATE_READY) player.pause(); return }
        if (!q && !pressed && audio.isMusicActive) { pressed = true; press(KeyEvent.KEYCODE_MEDIA_PAUSE) }
    }
    private fun press(key: Int) { for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) audio.dispatchMediaKeyEvent(KeyEvent(a, key)) }

    fun drop() {
        if (pressed) { pressed = false; press(KeyEvent.KEYCODE_MEDIA_PLAY) }
        held = false; have = false; audio.abandonAudioFocusRequest(using)
    }
}
