package com.artificialfear.tars.watch

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Handler
import android.os.Looper
import kotlin.math.sqrt

/**
 * Beta: listens while TARS talks, so Mat can cut in by speaking. The mic uses the voice-call input
 * (with the watch's echo canceller when it has one). The first 0.6 s measures how loud TARS's own
 * voice comes back; a sound well above that for about a quarter second counts as Mat talking.
 */
class Barge(private val onVoice: () -> Unit) {
    @Volatile private var running = false
    private var thread: Thread? = null

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        running = true
        thread = Thread {
            val rate = 16000
            val size = maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 3200)
            val rec = runCatching { AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size) }.getOrNull()
            if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { running = false; rec?.release(); return@Thread }
            val aec = if (AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
            val buf = ShortArray(320)                      // 20 ms
            val t0 = System.currentTimeMillis()
            var base = 0.0; var hot = 0
            runCatching { rec.startRecording() }
            while (running) {
                val n = rec.read(buf, 0, buf.size)
                if (n <= 0) continue
                var e = 0.0
                for (i in 0 until n) { val v = buf[i] / 32768.0; e += v * v }
                val rms = sqrt(e / n)
                if (System.currentTimeMillis() - t0 < 600) { if (rms > base) base = rms; continue }
                hot = if (rms > maxOf(0.03, base * 2.5)) hot + 1 else maxOf(0, hot - 1)
                if (hot >= 12) { running = false; Handler(Looper.getMainLooper()).post(onVoice) }
            }
            runCatching { rec.stop() }
            aec?.release()
            rec.release()
        }.also { it.start() }
    }

    fun stop() { running = false }
}
