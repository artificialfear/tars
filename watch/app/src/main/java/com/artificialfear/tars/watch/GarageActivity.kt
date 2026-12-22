package com.artificialfear.tars.watch

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Garage tile's button opens this (build 45): the door's state and one ring. Hold the ring about a second
 * to open or close; letting go early does nothing. Then it watches the door until it has finished moving
 * (MyQ takes a while), buzzes, and closes.
 */
class GarageActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var hold: HoldButton
    private lateinit var icon: ImageView
    private var door: Door? = null
    private var busy = false
    private var watching: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        if (!prefs.ready) { Toast.makeText(this, "Set up TARS first", Toast.LENGTH_SHORT).show(); finish(); return }

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        // Logo A "Classic", the same picture as the tile (amber closed, red open, grey offline).
        icon = ImageView(this).apply { setImageResource(R.drawable.garage_closed); contentDescription = "Garage" }
        col.addView(icon, LinearLayout.LayoutParams(px(30), px(30)))
        status = TextView(this).apply {
            textSize = 15f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setTextColor(0xFFEFEFEF.toInt())
        }
        col.addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(2); bottomMargin = px(8) })
        hold = HoldButton(this).apply {
            onDone = { act() }
            // Build 46: say so when the ring is let go early, instead of quietly doing nothing.
            onEarly = { if (!busy) { status.text = "Hold until the ring fills"; status.setTextColor(0xFFEF9F27.toInt()) } }
        }
        col.addView(hold, LinearLayout.LayoutParams(px(118), px(118)))

        val root = FrameLayout(this).apply { setBackgroundColor(0xFF0B0B0B.toInt()) }
        root.addView(col, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER))
        setContentView(root)

        show(Door.saved(prefs).firstOrNull())
        lifecycleScope.launch {
            val fresh = withContext(Dispatchers.IO) { runCatching { Uplink(prefs).doors() } }
            fresh.getOrNull()?.let {
                val before = Door.saved(prefs).firstOrNull()
                Door.save(prefs, it)
                if (!busy) show(it.firstOrNull())
                // Build 56: the tile could keep counting "open" after the door was closed elsewhere; the live
                // reading taken here now redraws it straight away when it differs.
                if (before?.state != it.firstOrNull()?.state || before?.since != it.firstOrNull()?.since) GarageTileService.refresh(this@GarageActivity)
            }
            if (fresh.isFailure && door == null) status.text = "The house didn't answer"
        }
    }

    // Leaving the screen (back, swipe, timeout) redraws the tile from the latest reading too.
    override fun onStop() { super.onStop(); GarageTileService.refresh(this) }

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).toInt()

    private fun show(d: Door?) {
        door = d
        if (d == null) { status.text = "No garage door found"; hold.isEnabled = false; hold.label = ""; hold.invalidate(); return }
        // "CLOSED · 2 H 5 MIN" / "OPEN · 12 MIN" (build 54: closed shows its time too).
        icon.setImageResource(when { d.offline -> R.drawable.garage_offline; d.isOpen -> R.drawable.garage_open; else -> R.drawable.garage_closed })
        status.text = if (d.offline || d.moving) d.label()
            else listOf(d.label(), d.forText().removePrefix("for ").uppercase()).filter { it.isNotEmpty() }.joinToString(" · ")
        status.setTextColor(if (d.isOpen) 0xFFFF6B5E.toInt() else 0xFFEFEFEF.toInt())
        hold.isEnabled = !d.offline && !d.moving
        hold.label = when { d.offline -> "OFFLINE"; d.moving -> "WAIT"; d.isOpen -> "HOLD TO\nCLOSE"; else -> "HOLD TO\nOPEN" }
        hold.color = if (d.isOpen) 0xFFFF6B5E.toInt() else 0xFFEF9F27.toInt()
        hold.reset()
    }

    private fun act() {
        val d = door ?: return
        val open = !d.isOpen
        busy = true; hold.isEnabled = false
        hold.label = if (open) "OPENING" else "CLOSING"; hold.invalidate()
        status.text = if (open) "OPENING…" else "CLOSING…"
        buzz(40)
        // The screen stays on until the door has answered, or its timeout would end the check.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        watching?.cancel()      // a second try replaces the first one's late check
        watching = lifecycleScope.launch {
            val up = Uplink(prefs)
            val sent = withContext(Dispatchers.IO) { runCatching { up.moveDoor(d.id, open) } }
            if (sent.isFailure) {
                prefs.addMiss("garage " + (if (open) "open" else "close") + ": " + (sent.exceptionOrNull()?.message ?: "no answer"))
                busy = false
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                show(d)
                status.text = "✗ " + (sent.exceptionOrNull()?.message ?: "The garage didn't answer")
                status.setTextColor(0xFFFF6B5E.toInt())
                buzz(200)
                return@launch
            }
            // Watch the door until it reaches where it was sent (up to about 50 seconds). "opening" only means MyQ took
            // the command: the uplink reports what the door's own sensor says once an open has had 18 seconds (2.45.3).
            val want = if (open) "open" else "closed"
            val began = android.os.SystemClock.elapsedRealtime()
            fun gone() = android.os.SystemClock.elapsedRealtime() - began
            var last: Door? = null
            var told = false
            while (gone() < if (told) LATE_MS else WATCH_MS) {
                delay(if (told) 4_000 else 2_500)
                val asked = gone()
                val now = withContext(Dispatchers.IO) { runCatching { up.doors() }.getOrNull() } ?: continue
                Door.save(prefs, now)
                val hit = now.firstOrNull { it.id == d.id } ?: continue
                last = hit
                if (hit.state == want) break
                if (open && !told && hit.state == "closed" && asked >= STALL_MS) {
                    // MyQ took it and the door never moved (12/21). Say so and let him try again; never resend by itself,
                    // since a second command could stop a door he has just opened from the wall.
                    told = true; busy = false
                    prefs.addMiss("garage open: sent, but the door hasn't moved")
                    withContext(Dispatchers.IO) { runCatching { up.postMisses() } }
                    show(hit)
                    status.text = "Door hasn't moved"; status.setTextColor(0xFFFF6B5E.toInt())
                    hold.label = "HOLD TO\nTRY AGAIN"; hold.invalidate()
                    GarageTileService.refresh(this@GarageActivity)
                    buzz(400)
                }
            }
            busy = false
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            GarageTileService.refresh(this@GarageActivity)
            if (last?.state == want) {
                buzz(80)
                show(last)
                hold.isEnabled = false
                status.text = if (open) "✓ OPEN" else "✓ CLOSED"
                status.setTextColor(0xFFEFEFEF.toInt())
                hold.label = "✓"; hold.invalidate()
                delay(1_500); finish()
            } else if (!told) {
                val state = last?.state
                prefs.addMiss("garage " + (if (open) "open" else "close") + ": sent, but the door still reads " + (state ?: "unknown"))
                // Unlocked even if MyQ still says it's moving: he can see the door, and it isn't where he sent it.
                show(last?.let { if (it.moving) it.copy(state = if (open) "closed" else "open") else it } ?: d)
                status.text = if (last == null) "No answer. Check the door." else "Not " + want + " yet. Check the door."
            }
        }
    }

    private companion object {
        const val STALL_MS = 18_000L      // a real open shows on the door's sensor in 11 to 14 s
        const val WATCH_MS = 50_000L
        const val LATE_MS = 75_000L       // after "hasn't moved", keep looking in case it was only late
    }

    private fun buzz(ms: Long) {
        runCatching { (getSystemService(VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }
}

/** A round button that has to be held: a ring fills over about a second, and only a full ring counts. */
class HoldButton(context: Context) : View(context) {
    var label = ""
    var color = 0xFFEF9F27.toInt()
    var onDone: (() -> Unit)? = null
    var onEarly: (() -> Unit)? = null
    private var progress = 0f
    private var anim: ValueAnimator? = null
    private val density = context.resources.displayMetrics.density
    private val stroke = 6f * density
    private val face = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1C1C1C.toInt() }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; color = 0xFF3A3A3A.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD; textSize = 13f * density }
    private val box = RectF()

    fun reset() { anim?.cancel(); progress = 0f; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = minOf(width, height) / 2f - stroke
        canvas.drawCircle(cx, cy, r, face)
        canvas.drawCircle(cx, cy, r, track)
        if (progress > 0f) {
            ring.color = color
            box.set(cx - r, cy - r, cx + r, cy + r)
            canvas.drawArc(box, -90f, 360f * progress, false, ring)
        }
        ink.color = if (isEnabled) color else 0xFF878787.toInt()
        val lines = label.split("\n")
        val lh = ink.textSize * 1.15f
        var y = cy - (lines.size - 1) * lh / 2f - (ink.ascent() + ink.descent()) / 2f
        for (line in lines) { canvas.drawText(line, cx, y, ink); y += lh }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { start(); return true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { letGo(); return true }
        }
        return true
    }

    private fun start() {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)   // a tick: the hold has started
        anim?.cancel()
        var cancelled = false
        anim = ValueAnimator.ofFloat(progress, 1f).apply {
            duration = ((1f - progress) * 1000).toLong().coerceAtLeast(1)
            interpolator = LinearInterpolator()
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled && progress >= 0.999f) {
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        onDone?.invoke()
                    }
                }
            })
            start()
        }
    }

    // Let go early: the ring runs back to empty and nothing happens.
    private fun letGo() {
        if (progress >= 0.999f) return
        anim?.cancel()
        onEarly?.invoke()
        anim = ValueAnimator.ofFloat(progress, 0f).apply {
            duration = (progress * 250).toLong().coerceAtLeast(1)
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
            start()
        }
    }
}
