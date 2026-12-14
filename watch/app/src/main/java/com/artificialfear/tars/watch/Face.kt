package com.artificialfear.tars.watch

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** What TARS is doing; the slabs, the status arc and TALK all follow it (build 16). */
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

/** The status line, bent along the top edge of the round screen. */
class ArcTextView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var text: CharSequence = ""
        set(v) { if (field.toString() != v.toString()) { field = v; invalidate() } }
    var color: Int
        get() = paint.color
        set(v) { paint.color = v; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER
        color = Color.rgb(0x9A, 0x9A, 0x9A); letterSpacing = 0.06f
    }
    private val path = Path()
    private val oval = RectF()

    override fun onDraw(c: Canvas) {
        val t = text.toString(); if (t.isBlank()) return
        val dp = resources.displayMetrics.density
        paint.textSize = 11f * resources.displayMetrics.scaledDensity
        val inset = 8f * dp + paint.textSize          // baseline this far in from the edge
        val size = min(width, height).toFloat()
        oval.set(inset, inset, size - inset, size - inset)
        path.reset()
        path.addArc(oval, 205f, 130f)                 // the top of the circle, 205° to 335°
        val arcLen = (oval.width() / 2) * (130f * PI.toFloat() / 180f)
        var shown = t
        while (shown.length > 3 && paint.measureText(shown) > arcLen) shown = shown.dropLast(2) + "…"
        c.drawTextOnPath(shown, path, arcLen / 2, 0f, paint)
    }
}
