package com.artificialfear.tars.car

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDateTime
import java.time.OffsetDateTime

const val DEFAULT_UPLINK = "https://tars-uplink.mathew-t-graham.workers.dev"

/** Where the uplink is and the access code, kept on this phone only. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("tars", Context.MODE_PRIVATE)
    var uplink: String
        get() = p.getString("uplink", DEFAULT_UPLINK) ?: DEFAULT_UPLINK
        set(v) = p.edit().putString("uplink", v.trim().trimEnd('/')).apply()
    var code: String
        get() = p.getString("code", "") ?: ""
        set(v) = p.edit().putString("code", v.trim()).apply()
    /** How the last "Talk to TARS" went, shown on the setup screen. */
    var lastTalk: String
        get() = p.getString("lastTalk", "") ?: ""
        set(v) = p.edit().putString("lastTalk", v).apply()
    /** How many row buttons the car allows ("custom browse actions"): -1 until a car has connected, 0 if none. */
    var rowButtons: Int
        get() = p.getInt("rowButtons", -1)
        set(v) = p.edit().putInt("rowButtons", v).apply()
    val ready get() = code.isNotBlank()
}

class UplinkError(message: String) : IOException(message)

/** Never connected, so nothing was sent: safe to try again. */
class NoSignal(cause: Throwable) : IOException("No signal", cause)

data class Weather(val temp: Int, val code: Int, val day: Boolean, val text: String, val high: Int?)
data class Next(val title: String, val start: LocalDateTime)

/** state: open, closed, opening, closing, unavailable, unknown. */
data class Door(val id: String, val state: String, val since: Long?) {
    val offline get() = state !in setOf("open", "closed", "opening", "closing")
    val moving get() = state == "opening" || state == "closing"
    fun forText(now: Long = System.currentTimeMillis()): String {
        val m = ((now - (since ?: return "")) / 60_000).toInt()
        return when {
            m < 1 -> "Just now"
            m < 60 -> "For $m min"
            m < 48 * 60 -> "For ${m / 60} h" + if (m % 60 > 0) " ${m % 60} min" else ""
            else -> "For ${m / 1440} days"
        }
    }
}

/** GET /car. away is null when TARS doesn't know where Mat is. briefing: which of today's briefings is the newest, or "". */
data class Info(val weather: Weather?, val next: Next?, val door: Door?, val away: Boolean?, val briefing: String) {
    companion object {
        fun of(j: JSONObject): Info {
            fun num(o: JSONObject, k: String) = if (o.isNull(k)) null else o.optInt(k)
            return Info(
                j.optJSONObject("weather")?.let { Weather(it.optInt("temp"), it.optInt("code"), it.optBoolean("day", true), it.optString("text"), num(it, "high")) },
                j.optJSONObject("next")?.let { n -> runCatching { Next(n.optString("title"), LocalDateTime.parse(n.optString("start"))) }.getOrNull() },
                j.optJSONObject("door")?.let { d -> Door(d.optString("id"), d.optString("state"), runCatching { OffsetDateTime.parse(d.optString("since")).toInstant().toEpochMilli() }.getOrNull()) },
                if (j.isNull("away")) null else j.optBoolean("away"),
                j.optString("briefing"),
            )
        }
    }
}

data class Briefing(val text: String, val kind: String, val at: String, val date: String)

/** Talks to the TARS worker. Call off the main thread. */
class Uplink(private val prefs: Prefs) {

    private fun open(path: String, body: JSONObject?, readMs: Int): HttpURLConnection {
        var wait = 700L
        for (attempt in 1..4) {
            val c = URL(prefs.uplink + path).openConnection() as HttpURLConnection
            c.connectTimeout = 6_000
            c.readTimeout = readMs
            c.setRequestProperty("X-Access-Code", prefs.code)
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
            }
            try {
                c.connect()
            } catch (e: IOException) {
                c.disconnect()
                if (attempt == 4) throw NoSignal(e)
                Thread.sleep(wait); wait *= 2
                continue
            }
            // From here on something may have reached the uplink, so it's never sent twice.
            if (body != null) c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) {
                val txt = runCatching { c.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                val code = c.responseCode
                c.disconnect()
                throw UplinkError(when (code) {
                    401 -> "Access code rejected"
                    403 -> "That's the House Lights code"
                    else -> runCatching { JSONObject(txt).optString("error") }.getOrNull().orEmpty().ifBlank { "Uplink error $code" }
                })
            }
            return c
        }
        throw NoSignal(IOException())
    }

    private fun json(path: String, body: JSONObject? = null, readMs: Int = 30_000): JSONObject {
        val c = open(path, body, readMs)
        try { return JSONObject(c.inputStream.bufferedReader().readText()) } finally { c.disconnect() }
    }

    fun ping(): String {
        val j = json("/ping")
        if (j.optString("role") == "lights") throw UplinkError("That's the House Lights code; use the full TARS code")
        return j.optString("version")
    }

    private fun briefing(j: JSONObject) = Briefing(j.optString("text"), j.optString("kind"), j.optString("at"), j.optString("date"))
    fun latestBriefing() = briefing(json("/briefing"))
    fun newBriefing(kind: String) = briefing(json("/briefing", JSONObject().put("kind", kind), 60_000))

    /** What the tiles show. */
    fun car(): Info = Info.of(json("/car", null, 15_000))

    /** How many things are waiting in the Raven Band Hub, or null if the Hub isn't saying. Slow: it's an Apps Script. */
    fun hubCount(): Int? = Regex("Needs Mat \\((\\d+)\\)").find(json("/hub/needs").optString("text"))?.groupValues?.get(1)?.toIntOrNull()

    /** Sent once, never retried after connecting: a second command could stop a moving door. */
    fun moveDoor(id: String, open: Boolean) { json("/home", JSONObject().put("door", id).put("action", if (open) "open" else "close"), 20_000) }

    fun log(detail: String) { json("/log", JSONObject().put("kind", "car").put("detail", detail.take(300))) }

    /** TARS's voice for [text] as MP3, handed on as it arrives. */
    fun speech(text: String, sink: (ByteArray, Int) -> Unit) {
        val c = open("/tts", JSONObject().put("text", text.take(1500)), 30_000)
        try {
            val buf = ByteArray(8192)
            c.inputStream.use { s -> while (true) { val n = s.read(buf); if (n < 0) break; sink(buf, n) } }
        } finally { c.disconnect() }
    }

    /** What an answer came to. whole: all of his streamed voice arrived. */
    data class Answer(val text: String, val whole: Boolean)

    /**
     * Asks TARS. His voice streams back in the same answer as 16-bit mono audio. If the connection drops, the
     * finished answer is fetched by its id; the question is never asked again.
     */
    fun ask(text: String, rid: String, audio: (rate: Int, pcm: ByteArray) -> Unit): Answer {
        val body = JSONObject().put("text", text).put("device", "car").put("stream", true).put("voice", "live").put("rid", rid)
        val c = open("/ask", body, 45_000)
        var answer: String? = null
        var ended = false
        var failed: UplinkError? = null
        try {
            c.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (line.isBlank()) continue
                    val j = JSONObject(line)
                    when (j.optString("type")) {
                        "audio" -> audio(j.optInt("rate", 24000), Base64.decode(j.optString("pcm"), Base64.DEFAULT))
                        "done" -> answer = j.optString("text")
                        "voice" -> if (j.optString("state") == "end") ended = true
                        "error" -> failed = UplinkError(j.optString("error", "Uplink error"))
                    }
                }
            }
        } catch (e: IOException) {
            // Dropped partway: fall through to the saved answer.
        } finally { c.disconnect() }
        failed?.let { throw it }
        answer?.let { return Answer(it, ended) }
        val r = json("/ask/result?rid=" + URLEncoder.encode(rid, "UTF-8"), null, 35_000)
        val saved = r.optJSONObject("answer")?.optString("text").orEmpty()
        if (saved.isBlank()) throw UplinkError("The connection dropped")
        return Answer(saved, false)
    }
}
