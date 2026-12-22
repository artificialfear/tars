package com.artificialfear.tars.car

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput

/** TARS's streamed voice: "TPCM", the sample rate (4 bytes), then 16-bit mono little-endian audio of unknown length. */
class PcmExtractor : Extractor {
    private lateinit var output: ExtractorOutput
    private lateinit var track: TrackOutput
    private var rate = 0
    private var written = 0L      // audio bytes handed on as samples
    private var pending = 0

    override fun sniff(input: ExtractorInput): Boolean {
        val b = ByteArray(4)
        return input.peekFully(b, 0, 4, true) && b.contentEquals(MAGIC)
    }

    override fun init(output: ExtractorOutput) {
        this.output = output
        track = output.track(0, C.TRACK_TYPE_AUDIO)
        output.endTracks()
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (input.position < HEADER) {
            val h = ParsableByteArray(HEADER)
            if (!input.readFully(h.data, 0, HEADER, true)) return Extractor.RESULT_END_OF_INPUT
            h.skipBytes(4)
            rate = h.readInt()
            track.format(Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setPcmEncoding(C.ENCODING_PCM_16BIT)
                .setChannelCount(1).setSampleRate(rate).setAverageBitrate(rate * 16).setMaxInputSize(CHUNK).build())
            val len = input.length
            output.seekMap(if (len == C.LENGTH_UNSET.toLong()) SeekMap.Unseekable(C.TIME_UNSET) else Known(rate, len - HEADER))
        }
        val n = track.sampleData(input, CHUNK - pending, true)
        if (n != C.RESULT_END_OF_INPUT) pending += n
        val size = pending / 2 * 2
        if (size > 0) {
            track.sampleMetadata(timeOf(written), C.BUFFER_FLAG_KEY_FRAME, size, pending - size, null)
            written += size; pending -= size
        }
        return if (n == C.RESULT_END_OF_INPUT) Extractor.RESULT_END_OF_INPUT else Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) { written = maxOf(0L, position - HEADER); pending = 0 }
    override fun release() {}
    private fun timeOf(bytes: Long) = bytes / 2 * C.MICROS_PER_SECOND / rate

    private class Known(private val rate: Int, private val bytes: Long) : SeekMap {
        override fun isSeekable() = true
        override fun getDurationUs() = bytes / 2 * C.MICROS_PER_SECOND / rate
        override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
            val at = (timeUs * rate / C.MICROS_PER_SECOND * 2).coerceIn(0L, bytes / 2 * 2)
            return SeekMap.SeekPoints(SeekPoint(at / 2 * C.MICROS_PER_SECOND / rate, at + HEADER))
        }
    }

    companion object {
        val MAGIC = "TPCM".toByteArray()
        const val HEADER = 8
        const val CHUNK = 4800
        fun header(rate: Int): ByteArray = java.nio.ByteBuffer.allocate(HEADER).put(MAGIC).putInt(rate).array()
    }
}
