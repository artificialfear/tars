package com.artificialfear.tars.car

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp

/** Turns his voice up by [gain] and holds the peaks just under full, so it's louder without crackling. 16-bit audio. */
@OptIn(UnstableApi::class)
class Louder(private val gain: Float) : BaseAudioProcessor() {
    private var level = 0f        // how loud the last moment was, after the gain
    private var fall = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        fall = exp(-1f / (0.06f * inputAudioFormat.sampleRate * inputAudioFormat.channelCount))      // 60 ms
        return inputAudioFormat
    }
    override fun queueInput(inputBuffer: ByteBuffer) {
        val out = replaceOutputBuffer(inputBuffer.remaining())
        while (inputBuffer.remaining() >= 2) out.putShort(next(inputBuffer.getShort()))
        out.flip()
    }
    fun next(s: Short): Short {
        val x = s * gain
        level = maxOf(abs(x), level * fall)
        return (if (level > TOP) x * TOP / level else x).toInt().toShort()
    }
    override fun onFlush() { level = 0f }
    override fun onReset() { level = 0f }

    companion object { const val TOP = 31_000f }
}
