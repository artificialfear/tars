package com.artificialfear.tars.watch

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.locks.LockSupport
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Band tools that run entirely on the watch (build 23, Mat 12/15): a haptic metronome (the watch taps the beat on
 * his wrist, beat 1 stronger) and a tuner (note + cents from the watch's mic). No network needed, so they work with
 * no signal. Opened by voice ("TARS, give me 92", "open the tuner") or from TARS's answer tags.
 * The screen stays on while it's open; the crown/bezel changes the tempo.
 */
class ToolsActivity : Activity() {
    companion object {
        fun metronome(c: Context, bpm: Int, beats: Int = 0) = c.startActivity(
            Intent(c, ToolsActivity::class.java).putExtra("mode", "metronome").putExtra("bpm", bpm).putExtra("beats", beats)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        fun tuner(c: Context) = c.startActivity(
            Intent(c, ToolsActivity::class.java).putExtra("mode", "tuner")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        /** Stops whichever tool is open (the activity finishes itself). */
        fun stop(c: Context) = c.startActivity(
            Intent(c, ToolsActivity::class.java).putExtra("mode", "stop")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))

        private const val CORAL = 0xFFE8836B.toInt()
        private const val CREAM = 0xFFF3E9DC.toInt()
        private const val SKY = 0xFF6FA8DC.toInt()
        private const val GREEN = 0xFF7BD389.toInt()
        private const val AMBER = 0xFFF2C14E.toInt()
        private const val DIM = 0xFF5D7385.toInt()
    }

    private lateinit var prefs: Prefs
    private lateinit var root: FrameLayout
    private var mode = "metronome"

    // ---------------- metronome state ----------------
    @Volatile private var bpm = 92
    @Volatile private var beats = 4
    @Volatile private var running = false
    private var beatThread: Thread? = null
    private var beatNum = 0
    private val taps = ArrayList<Long>()
    private lateinit var bpmText: TextView
    private lateinit var meterText: TextView
    private lateinit var startBtn: TextView
    private lateinit var dots: LinearLayout
    private var rotaryAcc = 0f

    // ---------------- tuner state ----------------
    @Volatile private var listening = false
    private var micThread: Thread? = null
    private lateinit var noteText: TextView
    private lateinit var centsText: TextView
    private lateinit var needle: View
    private lateinit var track: FrameLayout
    private lateinit var keyText: TextView
    private val recent = ArrayDeque<Double>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK); isFocusable = true; isFocusableInTouchMode = true }
        setContentView(root)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent) {
        when (i.getStringExtra("mode") ?: "metronome") {
            "stop" -> { stopAll(); finish() }
            "tuner" -> showTuner()
            else -> {
                val b = i.getIntExtra("bpm", 0)
                bpm = (if (b in 30..300) b else prefs.metronomeBpm).coerceIn(30, 300)
                val m = i.getIntExtra("beats", 0)
                beats = if (m in 1..12) m else prefs.metronomeBeats
                showMetronome(start = true)
            }
        }
    }

    private fun stopAll() {
        running = false; beatThread?.interrupt(); beatThread = null
        audio = null                                   // the sound thread sees this and stops its stream
        runCatching { vibrator().cancel() }
        if (::startBtn.isInitialized) { ui.removeCallbacks(restart); ui.removeCallbacksAndMessages(startToken) }
        android.view.Choreographer.getInstance().removeFrameCallback(frame)
        flashView?.alpha = 0f
        listening = false; micThread?.interrupt(); micThread = null
    }

    override fun onStop() {
        super.onStop()
        // Leaving the screen stops both: a metronome buzzing in his pocket with no way to see it is worse than none.
        stopAll()
        if (::startBtn.isInitialized && mode == "metronome") startBtn.text = "START"
    }

    override fun onResume() {
        super.onResume()
        root.requestFocus()
        if (mode == "tuner" && !listening) startMic()
    }

    // =============== METRONOME ===============

    // Build 31 (Mat 12/15: BUZZ/TUNER were off the bottom of the round screen): a tighter layout with the tempo
    // between − and +, no title or hint lines. Long-press − / + = 10 BPM.
    private fun showMetronome(start: Boolean) {
        stopAll()
        mode = "metronome"
        root.removeAllViews()
        flashView = View(this).apply { alpha = 0f }
        root.addView(flashView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val col = column()
        dots = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        col.addView(dots, lp(wrap = true).apply { topMargin = dp(10); bottomMargin = dp(2) })
        drawDots()
        // Build 37: CENTER, not CENTER_VERTICAL. The row is full width, so CENTER_VERTICAL left it hugging the left edge,
        // which cut the − button off on the round screen (Mat's photos, builds 32 and 34).
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        top.addView(pill("−", SKY) { nudge(-1) }.also { it.setOnLongClickListener { nudge(-10); true }; it.setPadding(0, 0, 0, 0); it.textSize = 20f }, round())
        bpmText = label(bpm.toString(), 38f, CREAM, bold = true).apply { includeFontPadding = false }
        top.addView(bpmText, LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))
        top.addView(pill("+", SKY) { nudge(1) }.also { it.setOnLongClickListener { nudge(10); true }; it.setPadding(0, 0, 0, 0); it.textSize = 20f }, round())
        col.addView(top)
        col.addView(label("BPM", 10f, DIM))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        meterText = pill(meterLabel(), SKY) { beats = if (beats >= 7) 1 else beats + 1; prefs.metronomeBeats = beats; meterText.text = meterLabel(); drawDots(); if (running) { ui.removeCallbacks(restart); ui.postDelayed(restart, 350) } }
        row.addView(meterText, small(h = 32))
        row.addView(pill("TAP", SKY) { tap() }, small(h = 32))
        col.addView(row, lp(wrap = true).apply { topMargin = dp(4) })
        startBtn = pill("START", CORAL) { if (running) stopBeat() else startBeat() }
        col.addView(startBtn, small(wide = true, h = 34).apply { topMargin = dp(5) })
        val row3 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        styleBtn = pill(styleLabel(), DIM) {
            val list = styles()
            prefs.metronomeStyle = list[(list.indexOf(style()) + 1) % list.size]
            styleBtn.text = styleLabel()
            if (running) startBeat()
        }.apply { textSize = 10f; setPadding(dp(8), 0, dp(8), 0) }
        row3.addView(styleBtn, small(h = 28))
        row3.addView(pill("TUNER", DIM) { showTuner() }.apply { textSize = 10f; setPadding(dp(8), 0, dp(8), 0) }, small(h = 28))
        col.addView(row3, lp(wrap = true).apply { topMargin = dp(5) })
        root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.requestFocus()
        if (start) startBeat()
    }

    private fun meterLabel() = if (beats == 1) "NO ACCENT" else "$beats/BAR"

    private fun nudge(d: Int) {
        bpm = (bpm + d).coerceIn(30, 300)
        prefs.metronomeBpm = bpm
        bpmText.text = bpm.toString()
        if (running) { ui.removeCallbacks(restart); ui.postDelayed(restart, 350) }
    }

    private fun tap() {
        val now = System.currentTimeMillis()
        if (taps.isNotEmpty() && now - taps.last() > 2000) taps.clear()
        taps.add(now)
        if (taps.size > 6) taps.removeAt(0)
        if (taps.size >= 3) {
            val gaps = taps.zipWithNext { a, b -> b - a }.sorted()
            val mid = gaps[gaps.size / 2].toDouble()
            nudge((60_000.0 / mid).roundToInt() - bpm)
        }
    }

    private fun drawDots() {
        if (!::dots.isInitialized) return
        dots.removeAllViews()
        for (i in 0 until beats.coerceAtMost(7)) {
            val v = View(this)
            v.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(DIM) }
            dots.addView(v, LinearLayout.LayoutParams(dp(if (i == 0 && beats > 1) 12 else 9), dp(if (i == 0 && beats > 1) 12 else 9)).apply { marginStart = dp(4); marginEnd = dp(4) })
        }
    }

    private fun lightDot(n: Int) {
        for (i in 0 until dots.childCount) {
            (dots.getChildAt(i).background as? GradientDrawable)?.setColor(if (i == n) (if (i == 0 && beats > 1) CORAL else CREAM) else DIM)
        }
    }

    private fun vibrator(): Vibrator =
        if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)

    // Build 27 (Mat 12/15: "the vibration is very uneven"): one buzz call per beat from the app went through the
    // vibrator service with uneven delay. Now ONE repeating waveform holds a whole bar (buzz, silence, buzz…), so the
    // system's vibrator keeps the time itself. The dots follow the same start time on the screen.
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private var beatStart = 0L
    private val restart = Runnable { if (running) startBeat() }
    private val dotTick = Runnable { }     // (build 35: the dots follow the flash's frame clock below)

    // FLASH (build 35, Mat 12/15: "hold off on the buzzing, have it flash to the tempo"): the whole screen lights on
    // each beat (coral on beat 1, sky blue on the others) and fades over 140 ms. It's drawn on the screen's own frame
    // clock (Choreographer, every refresh), worked out from one start time, so it can't drift or bunch up.
    private var flashView: View? = null
    private var beatStartNs = 0L
    private val frame = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            if (!running) return
            val beatNs = 60_000_000_000.0 / bpm
            val since = (t - beatStartNs).coerceAtLeast(0L)
            val n = (since / beatNs).toLong()
            val phaseMs = (since - n * beatNs) / 1_000_000.0
            val b = beats
            val accent = b > 1 && n % b == 0L
            flashView?.let { v ->
                v.setBackgroundColor(if (accent) CORAL else SKY)
                v.alpha = if (phaseMs < 140) (1 - phaseMs / 140).toFloat() * (if (accent) 0.95f else 0.7f) else 0f
            }
            lightDot(if (b > 1) (n % b).toInt() else 0)
            android.view.Choreographer.getInstance().postFrameCallback(this)
        }
    }

    // ---- buzz styles (build 29, Mat 12/15: build 28's repeating pattern was still uneven at 92 on the Watch 9) ----
    private lateinit var styleBtn: TextView
    private var chunkBeats = 32
    private fun clicksOk(): Boolean = Build.VERSION.SDK_INT >= 31 && runCatching {
        vibrator().areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
    }.getOrDefault(false)
    // Build 33 (Mat 12/15: TICK and PULSE both uneven at 92-100; CLICK never showed = this watch has no haptic click
    // primitives): SOUND = a click from the watch speaker, written sample by sample into one audio stream, so it can't drift.
    // SOUND+BUZZ = the same click plus TICK's buzz.
    // Build 35: buzz styles are off for now (Mat): flash only, or flash with the speaker click.
    private fun styles(): List<String> = listOf("flash", "flash+sound")
    private fun style(): String = prefs.metronomeStyle.takeIf { it in styles() } ?: styles().first()
    private fun styleLabel() = if (style() == "flash") "🔇 FLASH" else "🔊 + SOUND"

    private fun startBeat() {
        stopAll()
        running = true
        startBtn.text = "STOP"
        if (::styleBtn.isInitialized) styleBtn.text = styleLabel()
        beatStart = android.os.SystemClock.uptimeMillis()
        beatStartNs = System.nanoTime()
        when (style()) {
            "flash+sound" -> soundThread()
            else -> {}
        }
        android.view.Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun play(vib: Vibrator, effect: VibrationEffect) = runCatching {
        if (Build.VERSION.SDK_INT >= 33) vib.vibrate(effect, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_ALARM))
        else vib.vibrate(effect)
    }

    // CLICK: the system's own haptic clicks with the gaps inside one effect, so the watch's haptic chip keeps the
    // time (no app or system thread per beat). A new chunk of beats is handed over just before the last one ends.
    private fun clickChunk(firstBeat: Long) {
        if (!running) return
        val vib = vibrator()
        val beatMs = 60_000.0 / bpm
        val dur = if (Build.VERSION.SDK_INT >= 31) runCatching { vib.getPrimitiveDurations(VibrationEffect.Composition.PRIMITIVE_CLICK)[0] }.getOrDefault(10) else 10
        val c = VibrationEffect.startComposition()
        var prevEnd = 0L
        for (k in 0 until chunkBeats) {
            val n = firstBeat + k
            val at = Math.round(n * beatMs) - Math.round(firstBeat * beatMs)      // ms from this chunk's start
            val accent = beats > 1 && n % beats == 0L
            c.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, if (accent) 1.0f else 0.55f, (at - prevEnd).toInt().coerceAtLeast(0))
            prevEnd = at + dur
        }
        val ok = runCatching { play(vib, c.compose()).getOrThrow() }.isSuccess
        if (!ok && chunkBeats > 4) { chunkBeats /= 2; clickChunk(firstBeat); return }
        if (!ok) { tickThread(); return }          // the watch won't take clicks this far apart (very slow tempos): own timer instead
        val next = firstBeat + chunkBeats
        ui.postAtTime({ if (running) clickChunk(next) }, startToken, beatStart + Math.round(next * beatMs) - 5)
    }
    private val startToken = Any()

    // TICK: TARS's own high-priority timer, one crisp system click per beat (pre-made, so nothing is built on the beat).
    private fun tickThread() {
        val vib = vibrator()
        val strong = if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK) else VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE)
        val soft = if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK) else VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE)
        val t0 = System.nanoTime()
        beatThread = Thread {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            var n = 0L
            while (running) {
                val due = t0 + Math.round(n * 60_000_000_000.0 / bpm)
                var now = System.nanoTime()
                if (due - now > 3_000_000L) { LockSupport.parkNanos(due - now - 2_000_000L); continue }
                while (System.nanoTime() < due) { /* last ~2 ms: spin for an exact start */ }
                val b = beats
                runCatching { vib.vibrate(if (b > 1 && n % b == 0L) strong else soft) }
                n++
                now = System.nanoTime()
                if (t0 + Math.round(n * 60_000_000_000.0 / bpm) < now) n = ((now - t0) * bpm / 60_000_000_000.0).toLong() + 1   // fell behind: skip, never double-buzz
                if (Thread.interrupted()) break
            }
        }.apply { isDaemon = true; start() }
    }

    // SOUND: one continuous 48 kHz stream; every beat is a short click placed at an exact sample, so the gaps are exact.
    @Volatile private var audio: android.media.AudioTrack? = null
    private fun soundThread() {
        val rate = 48_000
        val track = runCatching {
            android.media.AudioTrack.Builder()
                .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(android.media.AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(rate / 5 * 2)
                .build()
        }.getOrNull() ?: return
        audio = track
        fun click(hz: Double): ShortArray { val n = rate * 25 / 1000; return ShortArray(n) { i -> (Math.sin(2 * Math.PI * hz * i / rate) * Math.exp(-i / (n / 5.0)) * 30000).toInt().toShort() } }
        val hi = click(2400.0); val lo = click(1500.0)
        val thread = Thread {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
            track.play()
            var sample = 0L; var n = 0L
            val block = ShortArray(rate / 50)                       // 20 ms at a time
            while (running && audio === track) {
                java.util.Arrays.fill(block, 0)
                val end = sample + block.size
                while (true) {
                    val at = Math.round(n * rate * 60.0 / bpm)
                    if (at >= end) break
                    val c = if (beats > 1 && n % beats == 0L) hi else lo
                    for (k in c.indices) { val p = at + k - sample; if (p in 0 until block.size) block[p.toInt()] = c[k] }
                    if (at + c.size <= end) n++ else break          // a click that spills over finishes in the next block
                }
                // finish a click that started in the previous block
                val prev = Math.round((n - 1) * rate * 60.0 / bpm)
                if (n > 0 && prev < sample) { val c = if (beats > 1 && (n - 1) % beats == 0L) hi else lo; for (k in c.indices) { val p = prev + k - sample; if (p in 0 until block.size) block[p.toInt()] = c[k] } }
                track.write(block, 0, block.size)
                sample = end
            }
            runCatching { track.stop() }; track.release()
        }
        thread.isDaemon = true; thread.start()
    }

    // PULSE (build 28): one repeating vibration pattern per bar.
    private fun pulsePattern() {
        val vib = vibrator()
        val amp = vib.hasAmplitudeControl()
        val b = beats.coerceIn(1, 12)
        val beatMs = 60_000.0 / bpm
        val at = (0..b).map { Math.round(it * beatMs) }
        val timings = ArrayList<Long>(); val amps = ArrayList<Int>()
        for (i in 0 until b) {
            val accent = b > 1 && i == 0
            val on = if (accent) 55L else 30L
            timings.add(on); amps.add(if (accent) 255 else 150)
            timings.add((at[i + 1] - at[i] - on).coerceAtLeast(20L)); amps.add(0)
        }
        val effect = if (amp) VibrationEffect.createWaveform(timings.toLongArray(), amps.toIntArray(), 0)
            else VibrationEffect.createWaveform((listOf(0L) + timings).toLongArray(), 0)
        play(vib, effect)
    }

    private fun stopBeat() {
        stopAll()
        startBtn.text = "START"
        lightDot(-1)
    }

    override fun onGenericMotionEvent(ev: MotionEvent): Boolean {
        if (mode == "metronome" && ev.action == MotionEvent.ACTION_SCROLL && ev.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
            rotaryAcc += -ev.getAxisValue(MotionEvent.AXIS_SCROLL)
            val steps = rotaryAcc.toInt()
            if (steps != 0) { rotaryAcc -= steps; nudge(steps) }
            return true
        }
        return super.onGenericMotionEvent(ev)
    }

    // =============== TUNER ===============

    private val keys = listOf("C" to 0, "B♭" to 2, "E♭" to 9, "F" to 7)
    private val names = arrayOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")

    private fun showTuner() {
        stopAll()
        flashView = null
        mode = "tuner"
        root.removeAllViews()
        val col = column()
        keyText = pill("Concert pitch", DIM) {
            val i = (keys.indexOfFirst { it.first == prefs.tunerKey } + 1) % keys.size
            prefs.tunerKey = keys[i].first
            keyText.text = keyLabel()
        }
        keyText.text = keyLabel()
        col.addView(keyText)
        noteText = label("–", 60f, CREAM, bold = true)
        col.addView(noteText)
        centsText = label("play a note", 13f, DIM)
        col.addView(centsText)
        track = FrameLayout(this).apply {
            background = GradientDrawable().apply { cornerRadius = dp(4).toFloat(); setColor(0xFF1C3646.toInt()) }
        }
        val mid = View(this).apply { setBackgroundColor(DIM) }
        track.addView(mid, FrameLayout.LayoutParams(dp(2), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL))
        needle = View(this).apply { background = GradientDrawable().apply { cornerRadius = dp(3).toFloat(); setColor(DIM) } }
        track.addView(needle, FrameLayout.LayoutParams(dp(6), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL))
        col.addView(track, LinearLayout.LayoutParams(dp(150), dp(14)).apply { topMargin = dp(8); bottomMargin = dp(10) })
        col.addView(pill("‹ METRONOME", DIM) { showMetronome(start = false) })
        root.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7)
        } else startMic()
    }

    private fun keyLabel() = if (prefs.tunerKey == "C") "Concert pitch · tap" else prefs.tunerKey + " instrument · tap"

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 7 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && mode == "tuner") startMic()
        else if (requestCode == 7) centsText.text = "Needs the microphone"
    }

    private fun startMic() {
        if (listening) return
        val rate = 22050
        val n = 2048
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            @Suppress("MissingPermission")
            AudioRecord(MediaRecorder.AudioSource.UNPROCESSED.takeIf { Build.VERSION.SDK_INT >= 24 } ?: MediaRecorder.AudioSource.MIC,
                rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, n * 4))
        } catch (e: Exception) { centsText.text = "Mic unavailable"; return }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); centsText.text = "Mic unavailable"; return }
        listening = true
        recent.clear()
        micThread = Thread {
            val buf = ShortArray(n)
            val f = FloatArray(n)
            rec.startRecording()
            try {
                while (listening && !Thread.interrupted()) {
                    var got = 0
                    while (got < n && listening) { val r = rec.read(buf, got, n - got); if (r <= 0) break; got += r }
                    if (got < n) continue
                    var sum = 0.0
                    for (i in 0 until n) { f[i] = buf[i] / 32768f; sum += f[i] * f[i] }
                    val rms = sqrt(sum / n)
                    val hz = if (rms > 0.01) Pitch.yin(f, rate) else -1.0
                    runOnUiThread { if (listening) showPitch(hz) }
                }
            } finally { runCatching { rec.stop() }; rec.release() }
        }.apply { isDaemon = true; start() }
    }

    private var quietSince = 0L
    private fun showPitch(hz: Double) {
        if (hz <= 0) {
            if (quietSince == 0L) quietSince = System.currentTimeMillis()
            if (System.currentTimeMillis() - quietSince > 1200) { recent.clear(); centsText.text = "play a note"; centsText.setTextColor(DIM); setNeedle(0.0, DIM) }
            return
        }
        quietSince = 0L
        recent.addLast(hz); if (recent.size > 5) recent.removeFirst()
        val h = recent.sorted()[recent.size / 2]                 // median of the last few: steadier needle
        val midi = 69 + 12 * log2(h / 440.0)
        val near = midi.roundToInt()
        val cents = ((midi - near) * 100)
        val shift = keys.firstOrNull { it.first == prefs.tunerKey }?.second ?: 0
        val written = near + shift
        val name = names[((written % 12) + 12) % 12]
        val octave = written / 12 - 1
        noteText.text = name + octave
        val c = cents.roundToInt()
        val color = when { abs(c) <= 5 -> GREEN; abs(c) <= 15 -> AMBER; else -> CORAL }
        centsText.text = when { abs(c) <= 5 -> "in tune"; c > 0 -> "+$c¢ sharp"; else -> "$c¢ flat" }
        centsText.setTextColor(color)
        setNeedle(cents, color)
    }

    private fun setNeedle(cents: Double, color: Int) {
        val w = track.width - needle.width
        needle.translationX = (cents.coerceIn(-50.0, 50.0) / 50.0 * w / 2).toFloat()
        (needle.background as? GradientDrawable)?.setColor(color)
    }

    // =============== little view helpers ===============

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
    private fun lp(wrap: Boolean) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    private fun small(wide: Boolean = false, h: Int = 38) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(h)).apply {
        marginStart = dp(3); marginEnd = dp(3)
        if (wide) width = dp(96)
    }
    private fun round() = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(2); marginEnd = dp(2) }
    private fun label(t: String, sp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = sp; setTextColor(color); gravity = Gravity.CENTER
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun pill(t: String, color: Int, onTap: () -> Unit) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(Color.BLACK); gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = GradientDrawable().apply { cornerRadius = dp(19).toFloat(); setColor(color) }
        if (color == DIM) setTextColor(CREAM)
        setOnClickListener { onTap() }
    }
}

/** Pitch detection (YIN, de Cheveigné & Kawahara 2002) on one block of samples. Hz, or -1 when there's no clear note. */
object Pitch {
    fun yin(x: FloatArray, rate: Int, threshold: Double = 0.12): Double {
        val half = x.size / 2
        val maxTau = minOf(half - 1, rate / 50)          // lowest note ~50 Hz (tuba low B♭ is 58)
        val minTau = maxOf(2, rate / 2000)               // highest ~2000 Hz (piccolo range)
        val d = DoubleArray(maxTau + 1)
        for (tau in 1..maxTau) {
            var s = 0.0
            for (i in 0 until half) { val v = x[i] - x[i + tau]; s += v * v }
            d[tau] = s
        }
        // cumulative mean normalized difference
        var running = 0.0
        val cm = DoubleArray(maxTau + 1); cm[0] = 1.0
        for (tau in 1..maxTau) { running += d[tau]; cm[tau] = if (running == 0.0) 1.0 else d[tau] * tau / running }
        var tau = -1
        var t = minTau
        while (t <= maxTau) {
            if (cm[t] < threshold) {
                while (t + 1 <= maxTau && cm[t + 1] < cm[t]) t++
                tau = t; break
            }
            t++
        }
        if (tau < 0) return -1.0
        // parabolic interpolation for a finer period
        val better = if (tau in 1 until maxTau) {
            val a = cm[tau - 1]; val b = cm[tau]; val c = cm[tau + 1]
            val den = 2 * (2 * b - a - c)
            if (den != 0.0) tau + (c - a) / den else tau.toDouble()
        } else tau.toDouble()
        return rate / better
    }
}
