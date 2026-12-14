package com.artificialfear.tars.watch

import android.app.RemoteInput
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.View
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.wear.input.RemoteInputIntentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One screen: tap the mic (or open from the tile / watch-face complication, which starts listening
 * right away), say something, and TARS answers on screen and out loud. Long-press the mic for setup.
 */
class MainActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private lateinit var uplink: Uplink
    private lateinit var status: TextView
    private lateinit var reply: TextView
    private lateinit var scroll: ScrollView
    private lateinit var mic: TextView
    private lateinit var cue: View
    private var player: ExoPlayer? = null
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var busy = false
    private var lastReply = ""

    // The conversation so far (role to text), forgotten after five quiet minutes.
    private val history = mutableListOf<Pair<String, String>>()
    private var lastTalk = 0L

    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (said.isNullOrBlank()) idle("Didn't catch that.") else ask(said)
    }
    private val typed = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence("q")?.toString() }
        if (said.isNullOrBlank()) idle("Didn't catch that.") else ask(said)
    }
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) listenInline() else listenPopup()
    }
    private val setup = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        idle(if (prefs.ready) "Tap to talk." else "Set up the uplink first.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        uplink = Uplink(prefs)
        status = findViewById(R.id.status)
        reply = findViewById(R.id.reply)
        scroll = findViewById(R.id.scroll)
        mic = findViewById(R.id.mic)
        cue = findViewById(R.id.cue)

        mic.setOnClickListener {
            when {
                listening -> recognizer?.stopListening()
                player != null -> stopVoice()
                else -> listen()
            }
        }
        mic.setOnLongClickListener { setup.launch(Intent(this, SetupActivity::class.java)); true }
        reply.setOnClickListener { if (lastReply.isNotBlank() && !busy) speak(lastReply) }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        // Setup from a computer: adb shell am start -n com.artificialfear.tars.watch/.MainActivity --es code XXXX
        intent?.getStringExtra("uplink")?.let { if (it.startsWith("https://")) prefs.uplink = it }
        intent?.getStringExtra("code")?.let { if (it.isNotBlank()) prefs.code = it }
        if (!prefs.ready) {
            idle("Set up the uplink first.")
            setup.launch(Intent(this, SetupActivity::class.java))
            return
        }
        if (intent?.getBooleanExtra("listen", false) == true) {
            intent.removeExtra("listen")
            listen()
        } else if (!busy) idle(if (lastReply.isBlank()) "Tap to talk." else "")
    }

    private fun listen() {
        if (busy || listening) return
        if (!prefs.ready) { setup.launch(Intent(this, SetupActivity::class.java)); return }
        stopVoice()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { listenPopup(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO); return
        }
        listenInline()
    }

    // Listening inside the app (no Google screen): the button turns red, words show at the top as he talks.
    private fun listenInline() {
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { recognizer = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { status.text = "Listening…" }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { status.text = "…" }
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }?.let { status.text = "“$it”" }
            }
            override fun onResults(results: Bundle?) {
                stopListeningUi()
                val said = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (said.isNullOrBlank()) idle("Didn't catch that.") else ask(said)
            }
            override fun onError(error: Int) {
                stopListeningUi()
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> idle("Didn't catch that.")
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> idle("No connection for speech.")
                    // The watch's speech service won't listen in-app: use the system screen instead.
                    else -> { recognizer?.destroy(); recognizer = null; listenPopup() }
                }
            }
        })
        listening = true
        mic.setBackgroundResource(R.drawable.mic_listening)
        mic.text = "●"
        status.text = "Listening…"
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        )
    }

    private fun stopListeningUi() {
        listening = false
        mic.setBackgroundResource(R.drawable.mic_bg)
        mic.text = "TALK"
    }

    // Fallback: the system's listening screen (or voice/keyboard input if there's no recognizer).
    private fun listenPopup() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Talk to TARS")
        try {
            speech.launch(i)
        } catch (e: ActivityNotFoundException) {
            val ri = RemoteInputIntentHelper.createActionRemoteInputIntent()
            RemoteInputIntentHelper.putRemoteInputsExtra(ri, listOf(RemoteInput.Builder("q").setLabel("Talk to TARS").build()))
            typed.launch(ri)
        }
    }

    private fun ask(text: String) {
        if (System.currentTimeMillis() - lastTalk > 5 * 60_000) history.clear()
        lastTalk = System.currentTimeMillis()
        busy = true
        keepAwake(true)
        status.text = "“$text”"
        reply.text = "…"
        cue.visibility = View.INVISIBLE
        mic.isEnabled = false
        lifecycleScope.launch {
            try {
                val a = withContext(Dispatchers.IO) { uplink.ask(text, history.toList()) }
                history.add("user" to text); history.add("assistant" to a.text)
                lastReply = a.text
                reply.text = a.text
                scroll.scrollTo(0, 0)
                cue.visibility = if (a.joke) View.VISIBLE else View.INVISIBLE
                status.text = a.actions.joinToString(" · ").take(80)
                buzz()
                if (prefs.speak) speak(a.text) else done()
            } catch (e: Exception) {
                reply.text = "Uplink trouble: " + (e.message ?: e.javaClass.simpleName)
                status.text = ""
                done()
            }
        }
    }

    // His voice streams from GET /tts?text=…: playback starts with the first audio, not after the whole clip.
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun speak(text: String) {
        stopVoice()
        busy = true
        mic.isEnabled = true
        mic.text = "■"
        keepAwake(true)
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) status.text = "Media volume is at zero: turn it up to hear me."
        val http = DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(mapOf("X-Access-Code" to prefs.code))
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(30_000)
        val uri = Uri.parse(prefs.uplink + "/tts").buildUpon().appendQueryParameter("text", text.take(1200)).build()
        // Start playing after a quarter second of audio (the default waits for 2.5 s, meant for video).
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1_000, 20_000, 250, 500)
            .build()
        val p = ExoPlayer.Builder(this).setLoadControl(load).build()
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && player === p) { stopVoice(); done() }
            }
            override fun onPlayerError(error: PlaybackException) {
                if (player !== p) return
                status.text = "No voice: " + error.errorCodeName
                stopVoice(); done()
            }
        })
        p.setMediaSource(ProgressiveMediaSource.Factory(http).createMediaSource(MediaItem.fromUri(uri)))
        p.playWhenReady = true
        p.prepare()
        player = p
    }

    private fun stopVoice() {
        val p = player ?: return
        player = null
        runCatching { p.stop() }
        p.release()
        if (busy && mic.text == "■") done()
    }

    private fun done() {
        busy = false
        mic.isEnabled = true
        mic.text = "TALK"
        keepAwake(false)
    }

    private fun idle(msg: String) {
        busy = false
        mic.isEnabled = true
        mic.text = "TALK"
        if (msg.isNotEmpty()) status.text = msg
        if (lastReply.isBlank()) reply.text = "TARS"
    }

    private fun buzz() {
        runCatching { (getSystemService(VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    private fun keepAwake(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onStop() {
        super.onStop()
        stopVoice()
        if (listening) { recognizer?.cancel(); stopListeningUi() }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }
}
