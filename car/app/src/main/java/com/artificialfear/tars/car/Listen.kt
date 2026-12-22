package com.artificialfear.tars.car

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.widget.TextView
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * The test part: hearing Mat when he taps Talk in the car. Android silences the mic for an app that isn't on the
 * screen, so with "Appear on top" allowed a small listening screen opens on the phone for those few seconds.
 * Without it, the service tries the mic directly.
 */
object Listen {
    class Heard(val text: String, val way: String)
    class Failed(val way: String, message: String, val quiet: Boolean = false) : Exception(message)

    private val main = Handler(Looper.getMainLooper())
    @Volatile var appVisible = false
    @Volatile internal var waiting: CompletableFuture<String>? = null
    @Volatile internal var screenOpened = false

    fun hear(context: Context): Heard {
        val direct = appVisible || !Settings.canDrawOverlays(context)
        val way = if (appVisible) "app open" else if (direct) "background mic" else "listening screen"
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            throw Failed(way, "Allow the microphone in TARS Car on your phone")
        val f = CompletableFuture<String>()
        waiting?.cancel(true)
        waiting = f; screenOpened = false
        var session: Session? = null
        main.post {
            if (direct) session = Session(context, f)
            else context.startActivity(Intent(context, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        }
        if (!direct) main.postDelayed({ if (!screenOpened) f.completeExceptionally(Failed(way, "The listening screen didn't open")) }, 4_000)
        try {
            return Heard(f.get(25, TimeUnit.SECONDS), way)
        } catch (e: ExecutionException) {
            val c = e.cause
            if (c is Failed) throw Failed(way, c.message.orEmpty(), c.quiet)
            throw Failed(way, c?.message ?: "The microphone didn't open")
        } catch (e: TimeoutException) {
            throw Failed(way, "The microphone never answered")
        } catch (e: java.util.concurrent.CancellationException) {
            throw Failed(way, "Started over", quiet = true)
        } finally {
            main.post { session?.close() }
            if (waiting === f) waiting = null
        }
    }

    /** One go at the phone's speech recognizer. Main thread only. */
    class Session(context: Context, private val f: CompletableFuture<String>) : RecognitionListener {
        private var rec: SpeechRecognizer? = null
        private val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 60) }.getOrNull()

        init {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) f.completeExceptionally(Failed("", "This phone has no speech recognizer"))
            else {
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
                main.postDelayed({
                    if (!f.isDone) rec = SpeechRecognizer.createSpeechRecognizer(context).also {
                        it.setRecognitionListener(this)
                        it.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US"))
                    }
                }, 250)
            }
        }
        fun close() { rec?.destroy(); rec = null; tone?.release() }

        override fun onResults(results: Bundle?) {
            val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().trim()
            if (t.isEmpty()) f.completeExceptionally(Failed("", "Heard nothing", quiet = true)) else f.complete(t)
        }
        override fun onError(error: Int) {
            f.completeExceptionally(when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Failed("", "Heard nothing", quiet = true)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> Failed("", "Android blocked the microphone")
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> Failed("", "Speech recognition has no signal")
                else -> Failed("", "Speech recognition failed ($error)")
            })
        }
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}

/** On the phone's screen only while he's listening, then gone. */
class ListenActivity : Activity() {
    private var session: Listen.Session? = null
    private var mine: CompletableFuture<String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "TARS IS LISTENING"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(0xFFEF9F27.toInt()) })
    }
    override fun onResume() {
        super.onResume()
        val f = Listen.waiting
        if (f == null || f.isDone) { finish(); return }
        if (mine === f) return
        mine = f
        Listen.screenOpened = true
        session = Listen.Session(this, f)
        f.whenComplete { _, _ -> runOnUiThread { finish() } }
    }
    override fun onDestroy() {
        session?.close()
        mine?.let { if (!it.isDone) it.completeExceptionally(Listen.Failed("", "Listening was closed", quiet = true)) }
        super.onDestroy()
    }
}
