package com.artificialfear.tars.watch

import android.Manifest
import android.app.RemoteInput
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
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
import androidx.annotation.OptIn
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.wear.input.RemoteInputIntentHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import org.json.JSONObject

/**
 * One screen: tap TALK (or open TARS from the app list, the double-press, the tile or a complication,
 * which start listening right away), speak, and TARS answers on screen and out loud. His answer streams:
 * each sentence's voice starts as soon as he's written it. If he ends on a question, the watch listens
 * again. Long-press TALK for setup.
 */
@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private lateinit var uplink: Uplink
    private lateinit var status: TextView
    private lateinit var reply: TextView
    private lateinit var scroll: ScrollView
    private lateinit var mic: TextView
    private lateinit var cue: View
    private lateinit var timerPill: TextView
    private lateinit var slabs: SlabsView
    private lateinit var ring: TimerRingView
    private var pulse: ObjectAnimator? = null
    private var ticker: kotlinx.coroutines.Job? = null
    private var upAt = 0L                 // when a timer last hit zero on screen ("TIME'S UP" for a few seconds)

    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var busy = false
    private var lastReply = ""

    // His voice: one player per answer, a queue of sentences.
    private var player: ExoPlayer? = null
    private var pendingSong: Song? = null
    private var answerDone = true        // the uplink has sent everything for this answer
    @Volatile private var gen = 0        // bumps when an answer is stopped, so late sentences are dropped

    // Build 21: his streamed voice (audio inside the answer stream). liveOk = this answer is using it; if it
    // breaks, the sentences said so far (spoken) and the tail go to the MP3 queue instead.
    private var live: LiveVoice? = null
    @Volatile private var liveOk = false
    private var mp3Wait = false          // MP3 sentences wait while the broken stream finishes what it had
    private val spoken = mutableListOf<String>()
    private var answerTail = ""
    private var answered = false
    // The "Checking." clip on lookups: while it plays, his voice waits.
    @Volatile private var clipHold = false
    private var clipPlayer: ExoPlayer? = null
    private var warmedAt = 0L
    private var updateNote = ""
    private var windowJob: kotlinx.coroutines.Job? = null

    // Response-speed trace (build 15): ms from when Mat stopped talking to each step of the answer,
    // posted to the uplink's /perf once his voice starts (or the answer ends, if replies aren't spoken).
    private var tEnd = 0L                // SystemClock.elapsedRealtime() at onEndOfSpeech
    private var tHeard = 0L              // … at onResults
    private var trace: Trace? = null
    private inner class Trace(val base: Long, val gen: Int) {
        val m = JSONObject(); var server: JSONObject? = null; var kind = "plain"; var sent = false; var path = "mp3"
        fun mark(k: String, at: Long = SystemClock.elapsedRealtime()) { if (!m.has(k) && at >= base) m.put(k, at - base) }
        fun send(voice: Boolean = true) {
            if (sent) return
            sent = true
            val body = JSONObject().put("device", "watch").put("kind", kind).put("m", m).put("voice", voice).put("path", path)
            server?.let { body.put("server", it) }
            lifecycleScope.launch(Dispatchers.IO) { runCatching { uplink.postPerf(body) } }
        }
    }
    private var barge: Barge? = null
    private val greetings = listOf(
        "What's on your mind, Mat?", "Go ahead, Mat.", "TARS here. What's the mission?", "Listening. What do you need?",
        "Standing by. What's on your mind?", "All systems green. Go ahead.", "What are we doing, Mat?",
    )
    private var greetPlayer: ExoPlayer? = null
    private var greetDone: (() -> Unit)? = null
    private val GREET_LEAD_MS = 400L          // how long before the greeting ends the mic starts opening
    private val notifyPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    // Kept as a fallback; the uplink's shared log (phone + watch) is what TARS normally remembers.
    private val history = mutableListOf<Pair<String, String>>()
    private var lastTalk = 0L

    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (said.isNullOrBlank()) { cue(Cue.Kind.FAIL); idle("Didn't catch that.") } else { cue(Cue.Kind.HEARD); ask(said) }
    }
    private val typed = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence("q")?.toString() }
        if (said.isNullOrBlank()) { cue(Cue.Kind.FAIL); idle("Didn't catch that.") } else { cue(Cue.Kind.HEARD); ask(said) }
    }
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) listenInline() else listenPopup()
    }
    private val setup = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        idle(if (prefs.ready) "Tap to talk." else "Set up the uplink first.")
        if (prefs.ready && prefs.speakGreeting) saveGreetings()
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
        timerPill = findViewById(R.id.timer)
        slabs = findViewById(R.id.slabs)
        ring = findViewById(R.id.ring)
        timerPill.setOnClickListener { status.text = "Long-press the timer to cancel it." }
        timerPill.setOnLongClickListener { cancelShownTimer(); true }

        mic.setOnClickListener {
            when {
                greetPlayer != null -> { stopGreeting(); listen() }
                listening -> recognizer?.stopListening()
                busy -> stopAnswer()
                else -> listen()
            }
        }
        mic.setOnLongClickListener { setup.launch(Intent(this, SetupActivity::class.java)); true }
        reply.setOnClickListener { if (lastReply.isNotBlank() && !busy) sayAll(lastReply) }
        checkForUpdate()
        if (prefs.ready && prefs.speak) saveLookClips()
        handle(intent, fresh = savedInstanceState == null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent, fresh = true)
    }

    private fun handle(intent: Intent?, fresh: Boolean) {
        // Setup from a computer: adb shell am start -n com.artificialfear.tars.watch/.MainActivity --es code XXXX
        intent?.getStringExtra("uplink")?.let { if (it.startsWith("https://")) prefs.uplink = it }
        intent?.getStringExtra("code")?.let { if (it.isNotBlank()) prefs.code = it }
        if (!prefs.ready) {
            idle("Set up the uplink first.")
            setup.launch(Intent(this, SetupActivity::class.java))
            return
        }
        val fromTile = intent?.getBooleanExtra("listen", false) == true
        // Opened from the app list or the Home double-press (not from Recents).
        val fromLauncher = fresh && intent?.action == Intent.ACTION_MAIN &&
            (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
        intent?.removeExtra("listen")
        val wantListen = fromTile || (fromLauncher && prefs.listenOnOpen)
        if (fresh && !busy && (fromTile || fromLauncher)) {
            lastReply = ""
            val g = greetings.random()
            reply.text = g
            if (prefs.speakGreeting && prefs.speak) { sayGreeting(g) { if (wantListen) listen() }; return }
        }
        if (wantListen) listen()
        else if (!busy) idle(if (lastReply.isBlank()) "Tap to talk." else "")
    }

    // ---------------- listening ----------------

    private fun listen(window: Boolean = false) {
        windowJob?.cancel()
        if (busy || listening) return
        if (!prefs.ready) { setup.launch(Intent(this, SetupActivity::class.java)); return }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { listenPopup(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO); return
        }
        listenInline(window)
    }

    // Listening inside the app (no Google screen): the button turns red, words show at the top as he talks.
    // window: the short listen after an answer. If Mat doesn't start talking within 5 s, it closes quietly.
    private fun listenInline(window: Boolean = false) {
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { recognizer = it }
        var heard = false
        tEnd = 0L; tHeard = 0L
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                cue(Cue.Kind.LISTEN)
                warmUplink()
                status.text = if (window) "Anything else?" else ""     // the big slabs say "listening"
                if (window) windowJob = lifecycleScope.launch {
                    delay(5000)
                    if (!heard && listening) { recognizer?.cancel(); stopListeningUi(); idle("Tap to talk.") }
                }
            }
            override fun onBeginningOfSpeech() { heard = true; windowJob?.cancel() }
            override fun onRmsChanged(rmsdB: Float) { slabs.rms(rmsdB) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { tEnd = SystemClock.elapsedRealtime(); status.text = "…" }
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }?.let { status.text = "“$it”" }
            }
            override fun onResults(results: Bundle?) {
                tHeard = SystemClock.elapsedRealtime()
                stopListeningUi()
                val said = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (said.isNullOrBlank()) { cue(Cue.Kind.FAIL); idle("Didn't catch that.") } else { cue(Cue.Kind.HEARD); ask(said) }
            }
            override fun onError(error: Int) {
                stopListeningUi()
                windowJob?.cancel()
                if (window) { idle("Tap to talk."); return }              // the after-answer window never falls back to the popup
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { cue(Cue.Kind.FAIL); idle(if (window) "" else "Didn't catch that.") }
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> { prefs.addMiss("speech: no connection ($error)"); cue(Cue.Kind.FAIL); idle("No signal, so I couldn't hear you. Try again in a few seconds.") }
                    // The watch's speech service won't listen in-app: use the system screen instead,
                    // but only while TARS is on screen (a dark screen also ends listening with an error).
                    else -> {
                        if (!backgrounded) prefs.addMiss("speech: error $error")
                        recognizer?.destroy(); recognizer = null
                        if (backgrounded || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) idle("Tap to talk.")
                        else listenPopup()
                    }
                }
            }
        })
        listening = true
        face(FaceState.LISTEN)
        status.text = ""
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                .apply { if (android.os.Build.VERSION.SDK_INT >= 33) putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, bias()) }
        )
    }

    // Build 20: Mat's words the recognizer should expect ("first share flute" was "first chair flute").
    // Biasing only nudges; TARS's band rule also allows for mishearings.
    private val BIAS = arrayListOf(
        "TARS", "first chair", "second chair", "third chair", "chair", "pass-off", "pass-offs", "Raven Band",
        "7th grade band", "8th grade band", "6th grade band", "1st block", "3rd block", "4th block", "6th block", "7th block",
        "flute", "clarinet", "bass clarinet", "alto sax", "tenor sax", "bari sax", "trumpet", "French horn", "trombone",
        "euphonium", "tuba", "percussion", "mallets", "snare", "Band Ninja",
        "quest board", "The Crawl", "quests", "Stand Down", "Showtime", "Intermission", "Rip and Tear", "Movie Room",
        "metronome", "tuner", "not yet", "take that back", "passed", "who's in line", "call the next student",
    )

    // Build 23: the class roster too (first and full names, from the Hub through the uplink), refreshed twice a day.
    private fun bias(): ArrayList<String> {
        val names = prefs.rosterNames.split("\n").filter { it.isNotBlank() }
        val firsts = names.map { it.substringBefore(' ') }.distinct()
        return ArrayList((BIAS + firsts + names).distinct().take(500))
    }

    private fun refreshRoster() {
        if (!prefs.ready || System.currentTimeMillis() - prefs.rosterAt < 12 * 3600_000L) return
        lifecycleScope.launch {
            val names = withContext(Dispatchers.IO) { runCatching { uplink.roster() }.getOrNull() } ?: return@launch
            if (names.isNotEmpty()) prefs.rosterNames = names.joinToString("\n")
            prefs.rosterAt = System.currentTimeMillis()
        }
    }

    private fun stopListeningUi() {
        listening = false
        face(FaceState.IDLE)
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

    // ---------------- asking ----------------

    /** Metronome / tuner by voice: opened on the watch at once, no uplink (works with no signal; build 23). */
    private fun runLocal(c: Local.Cmd, text: String) {
        ++gen
        busy = false
        status.text = "“$text”"
        buzz()
        when (c) {
            is Local.Cmd.Metronome -> {
                val bpm = if (c.bpm > 0) c.bpm else prefs.metronomeBpm
                reply.text = "Metronome · $bpm"
                ToolsActivity.metronome(this, bpm, c.beats)
            }
            Local.Cmd.Tuner -> { reply.text = "Tuner"; ToolsActivity.tuner(this) }
            Local.Cmd.StopTool -> { reply.text = "Stopped."; ToolsActivity.stop(this) }
        }
    }

    private fun openTool(t: org.json.JSONObject) {
        when (t.optString("kind")) {
            "metronome" -> ToolsActivity.metronome(this, t.optInt("bpm", 0).takeIf { it in 30..300 } ?: prefs.metronomeBpm, t.optInt("beats", 0))
            "tuner" -> ToolsActivity.tuner(this)
            "stop" -> ToolsActivity.stop(this)
        }
    }

    private fun ask(text: String) {
        Local.parse(text)?.let { runLocal(it, text); return }
        if (System.currentTimeMillis() - lastTalk > 5 * 60_000) history.clear()
        lastTalk = System.currentTimeMillis()
        val askedAt = lastTalk
        val myGen = ++gen
        val now = SystemClock.elapsedRealtime()
        val base = if (tEnd > 0 && now - tEnd < 15_000) tEnd else if (tHeard > 0 && now - tHeard < 15_000) tHeard else now
        val tr = Trace(base, myGen).also { trace = it }
        if (tHeard > 0 && now - tHeard < 15_000) tr.mark("heard", tHeard)
        tr.mark("sent", now)
        tEnd = 0L; tHeard = 0L
        busy = true
        answerDone = false
        keepAwake(true)
        status.text = "“$text”"
        reply.text = "…"
        cue.visibility = View.INVISIBLE
        face(FaceState.THINK)
        val shown = StringBuilder()
        val useLive = prefs.speak && prefs.liveVoice
        stopVoice()
        liveOk = useLive; mp3Wait = false; spoken.clear(); answerTail = ""; answered = false
        tr.path = if (useLive) "live" else "mp3"
        val myLive = if (!useLive) null else LiveVoice(
            hold = { clipHold },
            started = { runOnUiThread { if (myGen == gen) voiceStarted() } },
            ended = { runOnUiThread { liveEnded(myGen) } },
        ).also { live = it }
        val rid = java.util.UUID.randomUUID().toString()
        var gotDone = false
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    uplink.askStream(text, history.toList(), useLive, rid = rid, s = object : Uplink.Stream {
                        override fun sentence(text: String) = runOnUiThread {
                            if (myGen != gen) return@runOnUiThread
                            if (shown.isEmpty()) { buzz(); tr.mark("sentence") }
                            shown.append(if (shown.isEmpty()) "" else " ").append(text)
                            reply.text = shown
                            spoken.add(text)
                            if (!liveOk) enqueue(text)
                        }
                        override fun audio(rate: Int, pcm: ByteArray) { if (myGen == gen && liveOk) myLive?.write(rate, pcm) }
                        override fun wanted() = myGen == gen
                        override fun retrying() = runOnUiThread { if (myGen == gen) status.text = "Weak signal · trying again…" }
                        override fun lookup(what: String) = runOnUiThread { if (myGen == gen && shown.isEmpty()) lookupClip() }
                        override fun done(a: Answer) { gotDone = true; runOnUiThread { if (myGen == gen) answer(text, a, tr, shown) } }
                        override fun voice(state: String, hadAudio: Boolean) {
                            if (state == "end") myLive?.end()
                            else runOnUiThread { if (myGen == gen) liveFailed() }
                        }
                    })
                }
            } catch (e: Exception) {
                if (myGen != gen) return@launch
                // The connection dropped (Wear OS "Software caused connection abort" when it swaps Bluetooth and
                // Wi-Fi, 12/15) but the uplink finishes the answer anyway: fetch it instead of failing (build 22).
                if (e is java.io.IOException && e !is NoSignal && !gotDone) {
                    status.text = "Signal dropped · getting his answer…"
                    val got = runCatching { withContext(Dispatchers.IO) { uplink.askResult(rid) } }.getOrNull()
                    if (myGen != gen) return@launch
                    if (got != null) { recovered(text, got, tr, shown); return@launch }
                }
                // No uplink: a plain timer still gets set here (offline basics, build 23).
                if (e is java.io.IOException) Local.timer(text)?.let { (secs, label) ->
                    val at = askedAt + secs * 1000          // from when he said it, not after the retries
                    Timers.set(this@MainActivity, WatchTimer("w" + System.currentTimeMillis(), at, label, System.currentTimeMillis()))
                    tick()
                    reply.text = "No signal, so I set it on the watch: " + clock(secs * 1000) + (if (label.isNotBlank()) " · $label" else "") + "."
                    status.text = "Offline timer"
                    answerDone = true
                    stopVoice(); done()
                    return@launch
                }
                val why = (e as? NoSignal)?.cause ?: e
                prefs.addMiss("${if (e is NoSignal) "no signal" else "cut off"} (${why.javaClass.simpleName}): $text")
                cue(Cue.Kind.FAIL)
                reply.text = if (e is NoSignal) "No signal. The watch can't get online, so that never reached me. Try again in a minute."
                    else "Uplink trouble: " + (e.message ?: e.javaClass.simpleName)
                status.text = ""
                answerDone = true
                stopVoice(); done()
            }
        }
    }

    /**
     * A dropped stream's answer, fetched afterwards. The saved answer has no voice field, so answer() treats the
     * live voice as failed: what already came plays, then the clip voice says the rest (tail = text not yet received).
     */
    private fun recovered(text: String, a: Answer, tr: Trace, shown: StringBuilder) {
        val got = spoken.joinToString(" ").trim()
        val rest = when {
            got.isEmpty() -> a.text
            a.text.startsWith(got) -> a.text.substring(got.length).trim()
            else -> ""
        }
        answer(text, a.copy(tail = rest), tr, shown)
    }

    /** The answer is complete (his voice may still be playing). */
    private fun answer(text: String, a: Answer, tr: Trace, shown: StringBuilder) {
        tr.mark("sentence"); tr.server = a.timing; tr.kind = a.kind
        if (!prefs.speak) tr.send(voice = false) else if (tr.m.has("audio")) tr.send()   // voice already started
        history.add("user" to text); history.add("assistant" to a.text)
        lifecycleScope.launch(Dispatchers.IO) { runCatching { uplink.postMisses() } }     // we're online: report earlier misses
        lastReply = a.text
        reply.text = a.text
        cue.visibility = if (a.joke) View.VISIBLE else View.INVISIBLE
        status.text = (a.actions.joinToString(" · ").ifBlank { updateNote }).take(80)
        if (a.actions.any { it.startsWith("✗") }) cue(Cue.Kind.FAIL)          // something he tried didn't work
        if (shown.isEmpty()) buzz()
        answered = true
        answerTail = a.tail
        if (liveOk && a.voice != "live") liveFailed()              // an older uplink, or the stream never started
        else if (!liveOk && a.tail.isNotBlank()) enqueue(a.tail)
        if (a.standDown) SongService.stop(this@MainActivity)
        a.tool?.let { openTool(it) }
        for (t in a.timers) Timers.set(this@MainActivity, t)
        for (id in a.timerCancel) Timers.cancel(this@MainActivity, id)
        if (a.timers.isNotEmpty() || a.timerCancel.isNotEmpty()) tick()
        if (a.timers.isNotEmpty() && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        // Movie Room TV off: the routine's song plays here once he's done talking.
        pendingSong = a.song
        answerDone = true
        if (voiceIdle()) finishAnswer()
    }

    /** The streamed voice broke (or never started): say the rest the old way, one MP3 per sentence. */
    private fun liveFailed() {
        if (!liveOk) return
        liveOk = false
        trace?.let { if (it.gen == gen && !it.m.has("audio")) it.path = "mp3" }
        val l = live
        if (l == null || !l.gotAudio) {
            l?.stop(); live = null
            for (t in spoken) enqueue(t)                          // nothing was heard yet: all of it
        } else {
            mp3Wait = true; l.end()                               // let what came play, then the rest
        }
        if (answered && answerTail.isNotBlank()) enqueue(answerTail)
        if (answerDone && voiceIdle()) finishAnswer()
    }

    private fun liveEnded(myGen: Int) {
        if (myGen != gen) return
        val l = live ?: return
        live = null
        if (liveOk && !l.gotAudio) { liveFailed(); return }   // the stream ended without a sound
        if (mp3Wait) { mp3Wait = false; player?.play() }
        if (answerDone && voiceIdle()) finishAnswer()
    }

    /** Nothing is (or will be) playing for this answer. */
    private fun voiceIdle(): Boolean {
        val p = player
        return (p == null || p.playbackState == Player.STATE_ENDED) && live == null && clipPlayer == null
    }

    /** His voice just started (either way): show it, time it, and let Mat interrupt. */
    private fun voiceStarted() {
        if (busy) face(FaceState.SPEAK)
        trace?.let { if (it.gen == gen) { it.mark("audio"); if (it.server != null || answerDone) it.send() } }
        startBarge()
    }

    // ---------------- lookups: "Checking." while he reads the band sheets, email or quest board ----------------

    private val lookLines = listOf("Checking.", "One moment.", "Pulling that up.")
    private fun lookFile(t: String) = java.io.File(filesDir, "look_" + Integer.toHexString(t.hashCode()) + ".mp3")

    private fun lookupClip() {
        if (!prefs.speak || clipPlayer != null) return
        val f = lookLines.map { lookFile(it) }.filter { it.exists() }.randomOrNull() ?: return
        val p = ExoPlayer.Builder(this).build()
        clipPlayer = p; clipHold = true
        player?.playWhenReady = false
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) endClip(p) }
            override fun onPlayerError(error: PlaybackException) { endClip(p) }
        })
        p.setMediaItem(MediaItem.fromUri(Uri.fromFile(f))); p.prepare(); p.play()
        if (busy) face(FaceState.SPEAK)
        lifecycleScope.launch { delay(2500); endClip(p) }        // never hold his answer up for long
    }

    private fun endClip(p: ExoPlayer) {
        if (clipPlayer !== p) return
        clipPlayer = null; clipHold = false
        runCatching { p.stop() }; p.release()
        if (!mp3Wait) player?.playWhenReady = true
        if (busy && live?.gotAudio != true && player?.isPlaying != true) face(FaceState.THINK)
        if (answerDone && voiceIdle()) finishAnswer()
    }

    /** Saves the lookup lines' voice on the watch (once), so they play instantly. */
    private fun saveLookClips() {
        val missing = lookLines.filter { !lookFile(it).exists() }
        if (missing.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) { for (t in missing) runCatching { uplink.speechTo(t, lookFile(t)) } }
    }

    /** The mic is open: the uplink gathers calendar, weather and the house while Mat talks (worker 2.25). */
    private fun warmUplink() {
        val now = SystemClock.elapsedRealtime()
        if (now - warmedAt < 3000) return
        warmedAt = now
        lifecycleScope.launch(Dispatchers.IO) { runCatching { uplink.warm() } }
    }

    // ---------------- his voice ----------------

    private fun ttsSource(text: String) = ProgressiveMediaSource.Factory(
        DefaultHttpDataSource.Factory()
            .setDefaultRequestProperties(mapOf("X-Access-Code" to prefs.code))
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(30_000)
    ).createMediaSource(MediaItem.fromUri(
        Uri.parse(prefs.uplink + "/tts").buildUpon().appendQueryParameter("text", text.take(1200)).build()
    ))

    private fun newPlayer(): ExoPlayer {
        // Start after a quarter second of audio (the default waits for 2.5 s, meant for video).
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(1_000, 20_000, 250, 500).build()
        val p = ExoPlayer.Builder(this).setLoadControl(load).build()
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && player === p && answerDone && voiceIdle()) finishAnswer()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (player === p && isPlaying) voiceStarted()
            }
            override fun onPlayerError(error: PlaybackException) {
                if (player !== p) return
                cue(Cue.Kind.FAIL)
                status.text = "No voice: " + error.errorCodeName
                stopVoice(); if (answerDone) done()
            }
        })
        p.playWhenReady = !clipHold && !mp3Wait
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) status.text = "Media volume is at zero: turn it up to hear me."
        return p
    }

    /** Adds a sentence to his voice queue; it plays after whatever is already queued. */
    private fun enqueue(text: String) {
        if (!prefs.speak || text.isBlank()) return
        val p = player ?: newPlayer().also { player = it }
        val wasEnded = p.playbackState == Player.STATE_ENDED
        p.addMediaSource(ttsSource(text))
        when {
            p.playbackState == Player.STATE_IDLE -> p.prepare()
            wasEnded -> { p.seekToDefaultPosition(p.mediaItemCount - 1); if (!clipHold && !mp3Wait) p.play() }
        }
    }

    private fun sayAll(text: String) {
        val myGen = ++gen
        stopVoice()
        liveOk = false
        busy = true; answerDone = true
        face(FaceState.THINK); keepAwake(true)
        stopVoice()
        if (myGen == gen) enqueue(text)
        if (player == null) done()
    }

    private fun startBarge() {
        if (!prefs.barge || barge != null) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        barge = Barge {
            barge = null
            if (!busy) return@Barge
            stopAnswer()
            lifecycleScope.launch { delay(300); listen() }   // let the interrupt mic close first
        }.also { it.start() }
    }

    private fun stopVoice() {
        barge?.stop(); barge = null
        live?.stop(); live = null; mp3Wait = false
        clipPlayer?.let { clipPlayer = null; clipHold = false; runCatching { it.stop() }; it.release() }
        val p = player ?: return
        player = null
        runCatching { p.stop() }
        p.release()
    }

    /** TALK pressed while he's answering: stop talking and drop the rest of this answer. */
    private fun stopAnswer() {
        gen++
        answerDone = true
        stopVoice()
        done()
    }

    private fun finishAnswer() {
        val song = pendingSong != null
        stopVoice()
        done()
        // He asked something: listen for the answer. Otherwise a short window in case Mat has more.
        // (Not while a routine's song is playing on the watch.)
        if (song || SongService.running) return
        val asked = prefs.followUp && lastReply.trim().endsWith("?")
        if (asked || prefs.listenWindow) {
            lifecycleScope.launch { delay(250); if (!busy && !listening) listen(window = !asked) }
        }
    }

    // ---------------- screen ----------------

    private fun done() {
        pendingSong?.let { pendingSong = null; SongService.play(this, it) }
        busy = false
        mic.isEnabled = true
        face(FaceState.IDLE)
        keepAwake(false)
    }

    private fun idle(msg: String) {
        busy = false
        mic.isEnabled = true
        face(FaceState.IDLE)
        if (msg.isNotEmpty()) status.text = if (updateNote.isNotEmpty() && msg == "Tap to talk.") updateNote else msg
        if (lastReply.isBlank()) reply.text = "TARS"
    }

    // Once a day: is there a newer build on GitHub? (It still installs with adb from the Mac.)
    private fun checkForUpdate() {
        val mine = runCatching { packageManager.getPackageInfo(packageName, 0).longVersionCode.toInt() }.getOrDefault(0)
        if (prefs.latestBuild > mine) updateNote = "Update available: build ${prefs.latestBuild}"
        if (System.currentTimeMillis() - prefs.updateCheckedAt < 12 * 3600_000L) return
        lifecycleScope.launch {
            val latest = withContext(Dispatchers.IO) { runCatching { uplink.latestBuild() }.getOrDefault(0) }
            prefs.updateCheckedAt = System.currentTimeMillis()
            if (latest > 0) prefs.latestBuild = latest
            if (latest > mine) {
                updateNote = "Update available: build $latest"
                if (!busy && !listening) status.text = updateNote
            }
        }
    }

    private fun cue(kind: Cue.Kind) = Cue.play(this, kind, prefs.sounds)

    /** Build 16: the slabs, the status colour and TALK all show what TARS is doing. */
    private fun face(s: FaceState) {
        val was = slabs.state
        slabs.state = s
        pulse?.cancel(); pulse = null; mic.scaleX = 1f; mic.scaleY = 1f
        status.setTextColor(if (s == FaceState.LISTEN) 0xFFEFEFEF.toInt() else 0xFF878787.toInt())
        when (s) {
            FaceState.IDLE -> { mic.setBackgroundResource(R.drawable.mic_bg); mic.text = "TALK"; mic.setTextColor(0xFF412402.toInt()); mic.textSize = 14f }
            FaceState.LISTEN -> { mic.setBackgroundResource(R.drawable.mic_quiet); mic.text = "DONE"; mic.setTextColor(0xFFC4C4C4.toInt()); mic.textSize = 13f }
            FaceState.THINK -> { mic.setBackgroundResource(R.drawable.mic_quiet); mic.text = "STOP"; mic.setTextColor(0xFFC4C4C4.toInt()); mic.textSize = 13f }
            FaceState.SPEAK -> { mic.setBackgroundResource(R.drawable.mic_speak); mic.text = "STOP"; mic.setTextColor(0xFFEF9F27.toInt()); mic.textSize = 13f }
        }
        stage(s == FaceState.LISTEN || s == FaceState.THINK, animate = was != s)
    }

    /**
     * Build 18: while listening and thinking (nothing to read yet) TARS is big and centred with your words
     * under him; when his reply appears he shrinks back to the top. Done by scaling and moving the views,
     * so the layout itself never changes.
     */
    private var centred = false
    private fun stage(big: Boolean, animate: Boolean) {
        if (big == centred && animate) return
        centred = big
        val dp = resources.displayMetrics.density
        val ms = if (animate) 250L else 0L
        // No pivot set here: a view scales around its own middle by default, even when this runs before the first layout
        // (width still 0), which put him down and to the right when he opened straight into listening (Mat, 12/16).
        slabs.animate().scaleX(if (big) 1.9f else 1f).scaleY(if (big) 1.9f else 1f)
            .translationY(if (big) 48 * dp else 0f).setDuration(ms).start()
        status.animate().translationY(if (big) 72 * dp else 0f).setDuration(ms).start()
        status.textSize = if (big) 12f else 10f
        status.maxLines = if (big) 2 else 1
        scroll.animate().alpha(if (big) 0f else 1f).setDuration(ms).start()
        cue.animate().alpha(if (big) 0f else 1f).setDuration(ms).start()
    }

    private fun buzz() {
        runCatching { (getSystemService(VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    private fun keepAwake(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    // ---------------- spoken greeting (setting "Say a greeting when opened") ----------------

    private fun greetFile(g: String) = java.io.File(filesDir, "greet_" + Integer.toHexString(g.hashCode()) + ".mp3")

    /** Plays the greeting (saved on the watch after the first time, so it starts at once), then [then]. */
    private fun sayGreeting(g: String, then: () -> Unit) {
        stopGreeting()
        val f = greetFile(g)
        val p = ExoPlayer.Builder(this).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(1_000, 20_000, 250, 500).build()).build()
        greetPlayer = p
        greetDone = then
        status.text = ""
        face(FaceState.SPEAK)
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED && greetPlayer === p) finishGreeting() }
            override fun onPlayerError(error: PlaybackException) { if (greetPlayer === p) finishGreeting() }
        })
        if (f.exists()) p.setMediaItem(MediaItem.fromUri(Uri.fromFile(f))) else p.setMediaSource(ttsSource(g))
        p.prepare(); p.play()
        // Build 41: the mic is connected while he talks, and opens as the greeting ends rather than after the file does
        // (the recording has a little silence at the end, and the speech service takes a moment to open).
        warmRecognizer()
        lifecycleScope.launch {
            while (greetPlayer === p) {
                val left = p.duration - p.currentPosition
                if (p.isPlaying && p.duration > 0 && left <= GREET_LEAD_MS) { val then2 = greetDone; greetDone = null; then2?.invoke(); break }
                delay(40)
            }
        }
        lifecycleScope.launch { delay(8000); if (greetPlayer === p) finishGreeting() }      // never hold the mic up for long
        saveGreetings()
    }

    /** Connects to the speech service ahead of time (no listening yet), so the first listen opens sooner. */
    private fun warmRecognizer() {
        if (recognizer != null || !SpeechRecognizer.isRecognitionAvailable(this)) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onResults(results: Bundle?) {}
                override fun onError(error: Int) {}
            })
        }
    }

    private fun finishGreeting() {
        val then = greetDone
        stopGreeting()
        then?.invoke()
    }

    private fun stopGreeting() {
        greetDone = null
        val p = greetPlayer ?: return
        greetPlayer = null
        if (!listening) face(FaceState.IDLE)
        runCatching { p.stop() }
        p.release()
    }

    /** Saves every greeting's voice on the watch (once), so the next ones play instantly. */
    private fun saveGreetings() {
        val missing = greetings.filter { !greetFile(it).exists() }
        if (missing.isEmpty()) return
        lifecycleScope.launch(Dispatchers.IO) { for (g in missing) runCatching { uplink.speechTo(g, greetFile(g)) } }
    }

    // ---------------- timer countdown ----------------

    override fun onResume() {
        super.onResume()
        refreshRoster()
        ticker?.cancel()
        ticker = lifecycleScope.launch { while (true) { tick(); delay(1000) } }
        // Pick up timers set on the phone too (and drop ones cancelled there).
        if (prefs.ready) lifecycleScope.launch {
            val remote = withContext(Dispatchers.IO) { runCatching { uplink.timers() }.getOrNull() } ?: return@launch
            // The uplink hands a watch timer's copy off in its last minute: keep those from the local list.
            val now = System.currentTimeMillis()
            Timers.save(this@MainActivity, remote + Timers.active(this@MainActivity).filter { it.at > now && it.at - now < 90_000 })
            tick()
        }
    }

    override fun onPause() {
        ticker?.cancel(); ticker = null
        super.onPause()
    }

    private fun clock(ms: Long): String {
        val s = (ms + 999) / 1000
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    private fun tick() {
        val now = System.currentTimeMillis()
        val list = Timers.active(this)
        val running = list.filter { it.at > now }
        val shown = running.firstOrNull()
        val text = when {
            shown != null -> "⏱ " + (if (shown.label.isNotBlank()) shown.label.uppercase().take(10) + " " else "") +
                clock(shown.at - now) + (if (running.size > 1) " +" + (running.size - 1) else "")
            list.any { it.at <= now } -> { if (upAt == 0L) upAt = now; "⏱ TIME'S UP" }
            else -> null
        }
        if (shown != null) upAt = 0L
        ring.show(shown?.at, shown?.from ?: 0L)
        if (text == null || (upAt > 0 && now - upAt > 8000)) {
            if (upAt > 0 && now - upAt > 8000) { Timers.save(this, running); upAt = 0L }
            if (timerPill.visibility != View.GONE) { timerPill.visibility = View.GONE; setReplyBottom(62) }
            return
        }
        timerPill.text = text
        if (timerPill.visibility != View.VISIBLE) { timerPill.visibility = View.VISIBLE; setReplyBottom(86) }
    }

    private fun setReplyBottom(dp: Int) {
        val lp = scroll.layoutParams as android.widget.FrameLayout.LayoutParams
        lp.bottomMargin = (dp * resources.displayMetrics.density).toInt()
        scroll.layoutParams = lp
    }

    private fun cancelShownTimer() {
        val t = Timers.active(this).firstOrNull { it.at > System.currentTimeMillis() } ?: return
        Timers.cancel(this, t.id)
        buzz()
        status.text = (if (t.label.isNotBlank()) t.label.replaceFirstChar { it.uppercase() } + " timer" else "Timer") + " cancelled."
        tick()
        lifecycleScope.launch(Dispatchers.IO) { runCatching { uplink.cancelTimer(t.id) } }
    }

    // Build 18: lowering your wrist darkens the screen and stops the activity, but that isn't "leave".
    // The answer keeps going (you hear it with your wrist down); listening wraps up with what it heard;
    // and nothing may open Google's speech screen while we're not on screen.
    private var backgrounded = false
    override fun onStart() { super.onStart(); backgrounded = false }
    override fun onStop() {
        super.onStop()
        backgrounded = true
        stopGreeting()
        windowJob?.cancel()
        if (isFinishing && busy) stopAnswer()
        if (listening) recognizer?.stopListening()
    }

    override fun onDestroy() {
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }
}
