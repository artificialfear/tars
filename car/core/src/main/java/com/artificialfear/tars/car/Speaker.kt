package com.artificialfear.tars.car

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor

/** A player for tars://clip/<id>. */
@OptIn(UnstableApi::class)
fun clipPlayer(context: Context, usage: Int, find: (String) -> Clip?, gain: Float = 1f): ExoPlayer {
    val source = DefaultMediaSourceFactory(DataSource.Factory { ClipDataSource(find) },
        ExtractorsFactory { arrayOf(PcmExtractor(), Mp3Extractor(Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)) })
        // The engine does its own retrying; a failed clip has nothing more to give.
        .setLoadErrorHandlingPolicy(object : DefaultLoadErrorHandlingPolicy(0) {
            override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo) = C.TIME_UNSET
        })
    val sound = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context).setAudioProcessors(if (gain == 1f) emptyArray() else arrayOf(Louder(gain))).build()
    }
    return ExoPlayer.Builder(context, sound, source)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), false)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build()
}

/** Says clips aloud with no media session, so nothing opens on the car screen. Main thread only. */
class Speaker(context: Context, find: (String) -> Clip?) {
    private val main = Handler(Looper.getMainLooper())
    private val quiet = HashSet<String>()
    val player = clipPlayer(context, C.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, find, GAIN)
    private val focus = Focus(context, player, insist = true) { player.currentMediaItem?.mediaId in quiet }.also { player.addListener(it) }
    private var released = false

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).setUri("tars://clip/$id").build()

    /** overMusic: only turn the music down (the garage's short lines). */
    fun say(id: String, overMusic: Boolean) {
        if (overMusic) quiet.add(id)
        player.setMediaItem(item(id)); player.prepare(); player.play()
    }
    /** Says [id] once [after] is done, or on its own if he's moved on from that. */
    fun then(after: String, id: String, tries: Int = 10) {
        if (released) return
        quiet.add(id)
        val at = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == after }
        if (at != null) player.addMediaItem(at + 1, item(id))
        else if (tries > 0) main.postDelayed({ then(after, id, tries - 1) }, 50)
    }
    fun stop() { player.stop(); player.clearMediaItems() }
    fun release() { released = true; focus.drop(); player.release() }

    /** Mat asked for him to be much louder in the car (12/25): four times the signal, 12 dB. */
    companion object { const val GAIN = 4f }
}
