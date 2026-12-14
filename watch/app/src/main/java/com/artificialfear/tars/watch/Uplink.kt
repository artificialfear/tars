package com.artificialfear.tars.watch

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

const val DEFAULT_UPLINK = "https://tars-uplink.mathew-t-graham.workers.dev"

/** Where the uplink is and the access code, kept on the watch only. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("tars", Context.MODE_PRIVATE)
    var uplink: String
        get() = p.getString("uplink", DEFAULT_UPLINK) ?: DEFAULT_UPLINK
        set(v) = p.edit().putString("uplink", v.trim().trimEnd('/')).apply()
    var code: String
        get() = p.getString("code", "") ?: ""
        set(v) = p.edit().putString("code", v.trim()).apply()
    var speak: Boolean
        get() = p.getBoolean("speak", true)
        set(v) = p.edit().putBoolean("speak", v).apply()
    val ready get() = uplink.startsWith("https://") && code.isNotBlank()
}

class UplinkError(message: String) : Exception(message)

data class Answer(val text: String, val joke: Boolean, val actions: List<String>)

/** Talks to the TARS worker: POST /ask for the answer, POST /tts for his voice. Call off the main thread. */
class Uplink(private val prefs: Prefs) {

    private fun post(path: String, body: JSONObject, timeoutMs: Int): HttpURLConnection {
        val c = URL(prefs.uplink + path).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 10_000
        c.readTimeout = timeoutMs
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("X-Access-Code", prefs.code)
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        return c
    }

    private fun errorOf(c: HttpURLConnection): UplinkError {
        val txt = runCatching { c.errorStream?.bufferedReader()?.readText() ?: "" }.getOrDefault("")
        val msg = runCatching { JSONObject(txt).optString("error") }.getOrDefault("")
        return when (c.responseCode) {
            401 -> UplinkError("Access code rejected")
            403 -> UplinkError("This code can't talk to TARS")
            else -> UplinkError(msg.ifBlank { "Uplink error " + c.responseCode })
        }
    }

    fun ask(text: String, history: List<Pair<String, String>>): Answer {
        val hist = JSONArray()
        for ((role, t) in history.takeLast(8)) hist.put(JSONObject().put("role", role).put("text", t))
        val body = JSONObject().put("text", text).put("history", hist).put("device", "watch")
        val c = post("/ask", body, 45_000)
        try {
            if (c.responseCode != 200) throw errorOf(c)
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            val acts = mutableListOf<String>()
            val a = j.optJSONArray("actions") ?: JSONArray()
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                acts.add((if (o.optBoolean("ok")) "" else "✗ ") + o.optString("type") + " " + o.optString("detail"))
            }
            return Answer(j.optString("text", "…"), j.optBoolean("joke"), acts)
        } finally { c.disconnect() }
    }

    /** TARS's voice for [text], saved as an mp3 in the cache. */
    fun speech(text: String, cacheDir: File): File {
        val c = post("/tts", JSONObject().put("text", text), 30_000)
        try {
            if (c.responseCode != 200) throw errorOf(c)
            val f = File(cacheDir, "reply.mp3")
            c.inputStream.use { input -> f.outputStream().use { input.copyTo(it) } }
            return f
        } finally { c.disconnect() }
    }

    fun ping(): String {
        val c = URL(prefs.uplink + "/ping").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        c.setRequestProperty("X-Access-Code", prefs.code)
        try {
            if (c.responseCode != 200) throw errorOf(c)
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            if (j.optString("role") == "lights") throw UplinkError("That's the House Lights code; use the full TARS code")
            return j.optString("version")
        } finally { c.disconnect() }
    }
}
