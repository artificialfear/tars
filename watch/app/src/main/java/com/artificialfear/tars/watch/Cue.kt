package com.artificialfear.tars.watch

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Sound + buzz cues (build 16), so Mat knows where things stand without looking:
 *  LISTEN: TARS is listening. Two quick rising notes and a light tick.
 *  HEARD:  he heard you and is working on it. Two falling notes and a click.
 *  FAIL:   something didn't work (didn't catch that, no uplink, a light that didn't answer).
 *          Two low notes and a double buzz.
 * The notes are made here (no sound files). Buzzes always happen; the notes only with prefs.sounds,
 * at the watch's media volume.
 */
object Cue {
    enum class Kind { LISTEN, HEARD, FAIL }

    private const val RATE = 22050
    private val cache = HashMap<Kind, ShortArray>()

    fun play(context: Context, kind: Kind, sounds: Boolean) {
        buzz(context, kind)
        if (sounds) runCatching { tone(kind) }
    }

    private fun buzz(context: Context, kind: Kind) {
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        val effect = when (kind) {
            Kind.LISTEN -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            Kind.HEARD -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            Kind.FAIL -> VibrationEffect.createWaveform(longArrayOf(0, 90, 70, 90), -1)
        }
        runCatching { v.vibrate(effect) }
    }

    // (frequency Hz, length ms) for each note
    private fun notes(kind: Kind): List<Pair<Double, Int>> = when (kind) {
        Kind.LISTEN -> listOf(880.0 to 45, 1320.0 to 55)
        Kind.HEARD -> listOf(1320.0 to 40, 990.0 to 50)
        Kind.FAIL -> listOf(330.0 to 110, 247.0 to 160)
    }

    private fun pcm(kind: Kind): ShortArray = cache.getOrPut(kind) {
        val out = ArrayList<Short>()
        for ((f, ms) in notes(kind)) {
            val n = RATE * ms / 1000
            val fade = RATE * 6 / 1000                       // 6 ms in and out, so the notes don't click
            for (i in 0 until n) {
                val env = min(1.0, min(i, n - 1 - i).toDouble() / fade)
                out.add((sin(2 * PI * f * i / RATE) * env * 0.32 * Short.MAX_VALUE).toInt().toShort())
            }
            repeat(RATE * 12 / 1000) { out.add(0) }          // a short gap between notes
        }
        out.toShortArray()
    }

    private fun tone(kind: Kind) {
        val data = pcm(kind)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(data.size * 2)
            .build()
        track.write(data, 0, data.size)
        track.play()
        val ms = data.size * 1000L / RATE + 100
        Handler(Looper.getMainLooper()).postDelayed({ runCatching { track.stop() }; track.release() }, ms)
    }
}
