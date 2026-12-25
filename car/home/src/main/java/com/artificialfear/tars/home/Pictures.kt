package com.artificialfear.tars.home

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface

/** The tiles' own pictures. They're drawn by car/art/make.py; the numbers on the calendar and the raven are added here. */
object Pictures {
    fun id(name: String): Int = when (name) {
        "garage_closed" -> R.drawable.h_garage_closed
        "garage_open" -> R.drawable.h_garage_open
        "garage_offline" -> R.drawable.h_garage_offline
        "talk" -> R.drawable.h_talk
        "sun" -> R.drawable.h_sun
        "moon" -> R.drawable.h_moon
        "cloud" -> R.drawable.h_cloud
        "rain" -> R.drawable.h_rain
        "snow" -> R.drawable.h_snow
        "storm" -> R.drawable.h_storm
        "fog" -> R.drawable.h_fog
        "calendar" -> R.drawable.h_calendar
        "raven" -> R.drawable.h_raven
        "morning" -> R.drawable.h_morning
        "evening" -> R.drawable.h_evening
        else -> R.drawable.h_partly
    }

    fun marked(res: Resources, name: String, mark: String): Bitmap {
        val b = BitmapFactory.decodeResource(res, id(name), BitmapFactory.Options().apply { inScaled = false; inMutable = true })
        val c = Canvas(b)
        val u = b.width / 96f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
        fun text(s: String, x: Float, y: Float, size: Float, color: Int) {
            p.color = color; p.textSize = size * u
            c.drawText(s, x * u, y * u - (p.ascent() + p.descent()) / 2, p)
        }
        if (name == "calendar") text(mark, 48f, 64f, 42f, 0xFF1B1D2A.toInt())
        else {
            p.color = 0xFFFFFFFF.toInt(); c.drawCircle(74 * u, 22 * u, 20 * u, p)
            p.color = 0xFFE23B32.toInt(); c.drawCircle(74 * u, 22 * u, 17 * u, p)
            text(if (mark.length > 1) "9+" else mark, 74f, 22f, if (mark.length > 1) 20f else 26f, 0xFFFFFFFF.toInt())
        }
        return b
    }
}
