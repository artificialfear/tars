package com.artificialfear.tars.car

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The pictures on the car screen, drawn when the car asks for them. Everything drawn is in the address itself
 * (content://…/tile/<icon>/<hot>/<text>), so there's nothing private to read here, and a changed number is a new picture.
 */
object Art {
    const val AUTHORITY = "com.artificialfear.tars.car.art"
    const val AMBER = 0xFFEF9F27.toInt()
    private const val BACK = 0xFF24262C.toInt()
    private const val HOT = 0xFF633806.toInt()
    private const val LIGHT = 0xFFFAEEDA.toInt()
    private const val SLAB = 0xFF3A3D45.toInt()

    fun tile(icon: String, text: String = "", hot: Boolean = false): Uri = uri("tile", icon, hot, text)
    fun player(icon: String): Uri = uri("player", icon, false, "")
    private fun uri(kind: String, icon: String, hot: Boolean, text: String): Uri =
        Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(kind).appendPath(icon).appendPath(if (hot) "1" else "0").appendPath("t" + text.take(6)).build()

    fun draw(context: Context, uri: Uri): Bitmap? {
        val p = uri.pathSegments
        if (p.size != 4 || !p[1].matches(Regex("[a-z_]{1,20}"))) return null
        return if (p[0] == "player") player(context, p[1]) else tile(context, p[1], p[2] == "1", p[3].drop(1).take(6))
    }

    private fun icon(context: Context, c: Canvas, name: String, cx: Float, cy: Float, size: Float, color: Int) {
        val id = context.resources.getIdentifier("t_$name", "drawable", context.packageName)
        val d = (if (id != 0) context.getDrawable(id) else null)?.mutate() ?: return
        if (!name.startsWith("garage_")) d.setTint(color)         // the garage pictures have their own colors
        val h = size / 2
        d.setBounds((cx - h).toInt(), (cy - h).toInt(), (cx + h).toInt(), (cy + h).toInt())
        d.draw(c)
    }

    private fun tile(context: Context, name: String, hot: Boolean, text: String): Bitmap {
        val s = 400
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(if (hot) HOT else BACK)
        val ink = if (hot) LIGHT else AMBER
        if (text.isEmpty()) { icon(context, c, name, 200f, 200f, 210f, ink); return b }
        icon(context, c, name, 200f, 122f, 130f, ink)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LIGHT; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); textSize = 150f }
        val w = paint.measureText(text)
        if (w > 350) paint.textSize *= 350 / w
        c.drawText(text, 200f, 280f - (paint.ascent() + paint.descent()) / 2, paint)
        return b
    }

    /** The player: his four slabs, with what he's talking about lit on the display strip. */
    private fun player(context: Context, name: String): Bitmap {
        val s = 640
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(0xFF15161A.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = SLAB }
        for (i in 0 until 4) c.drawRect(80f + i * 122, 50f, 80f + i * 122 + 114, 590f, paint)
        paint.color = Color.BLACK
        c.drawRoundRect(140f, 170f, 500f, 470f, 18f, 18f, paint)
        paint.color = AMBER
        c.drawRect(140f, 494f, 500f, 502f, paint)
        icon(context, c, name, 320f, 320f, 220f, AMBER)
        return b
    }
}

class ArtProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/png"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val b = Art.draw(context!!, uri) ?: throw java.io.FileNotFoundException(uri.toString())
        return openPipeHelper(uri, "image/png", null, b) { out: ParcelFileDescriptor, _: Uri, _: String, _: Bundle?, pic: Bitmap? ->
            runCatching { ParcelFileDescriptor.AutoCloseOutputStream(out).use { pic!!.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
    }
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}

/** Times and weather, worded for a tile. */
object Say {
    fun time(t: LocalDateTime): String = t.format(DateTimeFormatter.ofPattern("h:mm", Locale.US))
    fun day(t: LocalDateTime, now: LocalDateTime): String {
        val d: LocalDate = t.toLocalDate()
        val name = when (d) {
            now.toLocalDate() -> "Today"
            now.toLocalDate().plusDays(1) -> "Tomorrow"
            else -> t.format(DateTimeFormatter.ofPattern("EEEE", Locale.US))
        }
        return name + " at " + t.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
    }
    fun sky(w: Weather): String = when (w.code) {
        0 -> if (w.day) "sun" else "moon"
        in 1..2 -> if (w.day) "partly" else "moon"
        3 -> "cloud"
        in 4..48 -> "fog"
        in 71..77, 85, 86 -> "snow"
        in 95..99 -> "storm"
        else -> "rain"
    }
}
