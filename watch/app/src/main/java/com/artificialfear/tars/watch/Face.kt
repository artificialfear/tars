package com.artificialfear.tars.watch

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** What TARS is doing; the slabs, the status colour and TALK all follow it (build 16). */
enum class FaceState { IDLE, LISTEN, THINK, SPEAK }

/**
 * TARS's four slabs, animated by state (the "animated slabs" mockup):
 *  IDLE:   still; the amber strip breathes slowly.
 *  LISTEN: the slabs stretch with your voice (the mic level from the recognizer).
 *  THINK:  a ripple runs across the slabs, left to right.
 *  SPEAK:  the outer slabs swing from their tops and the strip flickers like a voice meter.
 */
class SlabsView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var state = FaceState.IDLE
        set(v) { if (field != v) { field = v; since = SystemClock.uptimeMillis(); invalidate() } }
    private var since = SystemClock.uptimeMillis()
    private var level = 0f            // smoothed mic level, 0..1
    private var target = 0f

    /** The recognizer's onRmsChanged value (about −2 to 10 dB). */
    fun rms(db: Float) { target = ((db + 2f) / 12f).coerceIn(0f, 1f) }

    private val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0x5E, 0x5E, 0x5E) }
    private val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0xB3, 0xB3, 0xB3) }
    private val strip = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val t = (SystemClock.uptimeMillis() - since).toFloat()
        level += (target - level) * 0.35f
        target *= 0.92f
        val w = width.toFloat(); val h = height.toFloat()
        val gap = w * 4f / 72f
        val sw = (w - 3 * gap) / 4f
        val sh = h * 0.80f                           // room above and below for the stretch and the ripple
        val top = (h - sh) / 2f
        for (i in 0 until 4) {
            val left = i * (sw + gap)
            c.save()
            when (state) {
                FaceState.LISTEN -> {
                    val wob = 0.5f + 0.5f * sin(t / (110f + 25f * i) + i * 1.7f)
                    val s = 0.82f + 0.26f * level * (0.55f + 0.45f * wob) + 0.03f * wob
                    c.scale(1f, s, left + sw / 2, h / 2)
                }
                FaceState.THINK -> {
                    val phase = ((t - i * 180f) % 1400f + 1400f) % 1400f / 1400f
                    val bump = exp(-((phase - 0.22f) * (phase - 0.22f)) / 0.006f)
                    c.translate(0f, -bump * h * 0.12f)
                }
                FaceState.SPEAK -> if (i == 0 || i == 3) {
                    val a = 5f * sin(2 * PI.toFloat() * t / 1600f) * (if (i == 0) 1f else -1f)
                    c.rotate(a, left + sw / 2, top)
                }
                FaceState.IDLE -> {}
            }
            r.set(left, top, left + sw, top + sh)
            c.drawRect(r, if (i == 0 || i == 3) outer else inner)
            if (i == 1) {
                val a = when (state) {
                    FaceState.IDLE -> 0.5f + 0.25f * (1 + sin(2 * PI.toFloat() * t / 4000f))
                    FaceState.LISTEN -> 1f
                    FaceState.THINK -> 0.5f + 0.25f * (1 + sin(2 * PI.toFloat() * t / 1400f))
                    FaceState.SPEAK -> 0.45f + 0.55f * (0.5f + 0.5f * sin(t / 47f) * sin(t / 131f + 1f))
                }
                strip.color = if (state == FaceState.LISTEN) Color.rgb(0xFA, 0xC7, 0x75) else Color.rgb(0xEF, 0x9F, 0x27)
                strip.alpha = (a.coerceIn(0f, 1f) * 255).toInt()
                r.set(left + sw * 0.2f, top + sh * 0.17f, left + sw * 0.8f, top + sh * 0.28f)
                c.drawRect(r, strip)
            }
            c.restore()
        }
        // IDLE only needs a slow breath: about 20 frames a second is plenty and saves battery.
        if (isShown) { if (state == FaceState.IDLE) postInvalidateDelayed(50) else postInvalidateOnAnimation() }
    }
}

/**
 * Build 19: the timer ring around the edge of the app screen (same look as the tile's countdown). A dark track,
 * and an amber arc from 12 o'clock that drains clockwise as the timer runs out, redrawn every frame while one runs.
 */
class TimerRingView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private var at = 0L
    private var from = 0L
    private val dp = resources.displayMetrics.density
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f * dp; color = Color.rgb(0x24, 0x24, 0x24) }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f * dp; strokeCap = Paint.Cap.ROUND; color = Color.rgb(0xEF, 0x9F, 0x27) }
    private val oval = RectF()

    /** Show a timer ending at [endAt] that was set at [setAt] (0 = unknown: the ring starts full now). Null hides it. */
    fun show(endAt: Long?, setAt: Long) {
        val now = System.currentTimeMillis()
        if (endAt == null || endAt <= now) { if (at != 0L) { at = 0L; invalidate() }; return }
        if (endAt != at) { at = endAt; from = if (setAt in 1 until endAt) setAt else now; invalidate() }
    }

    override fun onDraw(c: Canvas) {
        if (at == 0L) return
        val now = System.currentTimeMillis()
        val left = (at - now).coerceAtLeast(0L)
        val total = (at - from).coerceAtLeast(1L)
        val inset = track.strokeWidth / 2 + 2f * dp
        oval.set(inset, inset, width - inset, height - inset)
        c.drawArc(oval, 0f, 360f, false, track)
        val sweep = 360f * left / total
        if (sweep > 0.5f) c.drawArc(oval, -90f, sweep, false, arc)
        if (left > 0 && isShown) postInvalidateDelayed(33)   // about 30 frames a second: smooth, light on battery
        else if (left == 0L) { at = 0L; invalidate() }
    }
}

