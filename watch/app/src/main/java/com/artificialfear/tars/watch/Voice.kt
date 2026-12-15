package com.artificialfear.tars.watch

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Build 21: TARS's streamed voice. The uplink sends raw 16-bit mono audio inside the answer stream
 * (worker 2.25); this plays it as it arrives, so his voice starts without fetching an MP3 per sentence.
 *
 * write() and end() are called from the network thread; one writer thread feeds the AudioTrack.
 * [hold] pauses the audio (it waits, nothing is dropped) while the "Checking." clip plays.
 * [started] fires once when the first audio goes out, [ended] once all of it has played
 * (never after stop()). Both are called on the writer thread.
 */
class LiveVoice(
    private val hold: () -> Boolean,
    private val started: () -> Unit,
    private val ended: () -> Unit,
) {
    private val queue = LinkedBlockingQueue<ByteArray>()
    @Volatile private var stopped = false
    @Volatile private var inputDone = false
    @Volatile private var dead = false
    @Volatile var gotAudio = false; private set
    private var rate = 0
    private var thread: Thread? = null
    private var track: AudioTrack? = null
    private var carry: Byte? = null
    private var frames = 0L

    val active get() = thread != null && !stopped

    /** One chunk of audio at [sampleRate] Hz. The first chunk sets the rate for this answer. */
    @Synchronized fun write(sampleRate: Int, pcm: ByteArray) {
        if (stopped || inputDone || dead || pcm.isEmpty()) return
        if (thread == null) {
            rate = sampleRate
            thread = Thread({ run() }, "tars-voice").also { it.start() }
        }
        if (sampleRate != rate) return            // never mixes rates (the uplink only changes rate before any audio)
        gotAudio = true
        queue.put(pcm)
    }

    /** No more audio is coming; [ended] fires once what's queued has played. */
    @Synchronized fun end() {
        inputDone = true
        if (thread == null) { if (!stopped) ended() } else if (!dead) queue.put(DONE)
    }

    fun stop() {
        stopped = true
        queue.clear(); queue.put(DONE)
        runCatching { track?.pause(); track?.flush() }
    }

    private fun run() {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val t = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(min, rate / 2))        // ~¼ s of audio
                .build()
        }.getOrNull()
        if (t == null) { dead = true; queue.clear(); if (!stopped) ended(); return }      // no audio output: the answer still finishes
        track = t
        var playing = false
        try {
            while (!stopped) {
                val chunk = queue.poll(250, TimeUnit.MILLISECONDS) ?: continue
                if (chunk === DONE) break
                while (hold() && !stopped) Thread.sleep(20)
                if (stopped) break
                val pcm = louder(aligned(chunk))
                if (pcm.isEmpty()) continue
                if (!playing) { t.play(); playing = true }
                var off = 0
                while (off < pcm.size && !stopped) {
                    val n = t.write(pcm, off, pcm.size - off)
                    if (n <= 0) break
                    if (off == 0 && frames == 0L) started()
                    off += n
                }
                frames += pcm.size / 2
            }
            if (!stopped && playing) {
                // Let the last of it play out: wait until the speaker has reached the end (at most a few seconds).
                val deadline = System.currentTimeMillis() + (frames * 1000 / rate) + 3000
                while (!stopped && (t.playbackHeadPosition.toLong() and 0xffffffffL) < frames && System.currentTimeMillis() < deadline) Thread.sleep(30)
            }
        } catch (_: InterruptedException) {
        } finally {
            runCatching { t.stop() }
            t.release()
            track = null
            if (!stopped) ended()
        }
    }

    // Chunks can split a 2-byte sample; keep the odd byte for the next one.
    private fun aligned(b: ByteArray): ByteArray {
        var bytes = b
        carry?.let { c -> bytes = ByteArray(b.size + 1).also { it[0] = c; System.arraycopy(b, 0, it, 1, b.size) }; carry = null }
        if (bytes.size % 2 == 1) { carry = bytes[bytes.size - 1]; bytes = bytes.copyOf(bytes.size - 1) }
        return bytes
    }

    // Fish's live stream is loudness-normalised a little quieter than its MP3 clips: same lift as the phone (×1.27).
    private fun louder(b: ByteArray): ByteArray {
        val out = ByteArray(b.size)
        var i = 0
        while (i + 1 < b.size) {
            val s = (b[i].toInt() and 0xff) or (b[i + 1].toInt() shl 8)
            val v = (s * 127 / 100).coerceIn(-32768, 32767)
            out[i] = (v and 0xff).toByte(); out[i + 1] = (v shr 8).toByte()
            i += 2
        }
        return out
    }

    private companion object { val DONE = ByteArray(0) }
}
