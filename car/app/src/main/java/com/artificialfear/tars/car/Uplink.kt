package com.artificialfear.tars.car

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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
    val ready get() = code.isNotBlank()
}

class UplinkError(message: String) : IOException(message)

/** Never connected, so nothing was sent: safe to try again. */
class NoSignal(cause: Throwable) : IOException("No signal", cause)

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
