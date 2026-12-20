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
    /** Band tools (build 23): last metronome tempo / beats per bar, tuner key (C, B♭, E♭, F). */
    var metronomeBpm: Int
        get() = p.getInt("metBpm", 92)
        set(v) = p.edit().putInt("metBpm", v).apply()
    var metronomeBeats: Int
        get() = p.getInt("metBeats", 4)
        set(v) = p.edit().putInt("metBeats", v).apply()
    /** Student names from the Hub (build 23): speech hints so "Lela" isn't heard as "Lila". Newline-separated. */
    var rosterNames: String
        get() = p.getString("roster", "") ?: ""
        set(v) = p.edit().putString("roster", v).apply()
    var rosterAt: Long
        get() = p.getLong("rosterAt", 0L)
        set(v) = p.edit().putLong("rosterAt", v).apply()
    /** Metronome buzz style (build 29): "click" (system haptic clicks, timed by the watch), "pulse" (one repeating
     *  pattern), "tick" (TARS's own timer, one click per beat). Mat compares them on his wrist. */
    var metronomeStyle: String
        get() = p.getString("metStyle", "") ?: ""
        set(v) = p.edit().putString("metStyle", v).apply()
    /** Tries that never reached the uplink (build 39), sent to the problem log at the next good answer: [line, …]. */
    var missesJson: String
        get() = p.getString("misses", "[]") ?: "[]"
        set(v) = p.edit().putString("misses", v).apply()
    @Synchronized fun addMiss(what: String) {
        val a = runCatching { JSONArray(missesJson) }.getOrDefault(JSONArray())
        val at = java.text.SimpleDateFormat("M/d h:mm:ss a", java.util.Locale.US).format(java.util.Date())
        a.put("$at $what".take(160))
        while (a.length() > 12) a.remove(0)
        missesJson = a.toString()
    }
    /** Takes the kept misses (and empties the list). */
    @Synchronized fun takeMisses(): JSONArray {
        val a = runCatching { JSONArray(missesJson) }.getOrDefault(JSONArray())
        if (a.length() > 0) missesJson = "[]"
        return a
    }
    var tunerKey: String
        get() = p.getString("tunerKey", "C") ?: "C"
        set(v) = p.edit().putString("tunerKey", v).apply()
    var uplink: String
        get() = p.getString("uplink", DEFAULT_UPLINK) ?: DEFAULT_UPLINK
        set(v) = p.edit().putString("uplink", v.trim().trimEnd('/')).apply()
    var code: String
        get() = p.getString("code", "") ?: ""
        set(v) = p.edit().putString("code", v.trim()).apply()
    var speak: Boolean
        get() = p.getBoolean("speak", true)
        set(v) = p.edit().putBoolean("speak", v).apply()
    /** Start listening when TARS is opened from the app list or the double-press. */
    var listenOnOpen: Boolean
        get() = p.getBoolean("listenOnOpen", true)
        set(v) = p.edit().putBoolean("listenOnOpen", v).apply()
    /** Listen again when TARS ends on a question. */
    var followUp: Boolean
        get() = p.getBoolean("followUp", true)
        set(v) = p.edit().putBoolean("followUp", v).apply()
    /** After every answer, listen for a few seconds in case Mat has more to say. */
    var listenWindow: Boolean
        get() = p.getBoolean("listenWindow", true)
        set(v) = p.edit().putBoolean("listenWindow", v).apply()
    /** Say the greeting out loud when TARS is opened (then listen). */
    var speakGreeting: Boolean
        get() = p.getBoolean("speakGreeting", false)
        set(v) = p.edit().putBoolean("speakGreeting", v).apply()
    /** Cue sounds (listening / heard you / something failed). Buzzes happen either way. */
    var sounds: Boolean
        get() = p.getBoolean("sounds", true)
        set(v) = p.edit().putBoolean("sounds", v).apply()
    /** Build 21: his voice streams inside the answer (faster). Off = one MP3 per sentence, as before. */
    var liveVoice: Boolean
        get() = p.getBoolean("liveVoice", true)
        set(v) = p.edit().putBoolean("liveVoice", v).apply()
    /** Beta: start talking while TARS answers and he stops and listens. */
    var barge: Boolean
        get() = p.getBoolean("barge", false)
        set(v) = p.edit().putBoolean("barge", v).apply()
    var updateCheckedAt: Long
        get() = p.getLong("updateCheckedAt", 0)
        set(v) = p.edit().putLong("updateCheckedAt", v).apply()
    var latestBuild: Int
        get() = p.getInt("latestBuild", 0)
        set(v) = p.edit().putInt("latestBuild", v).apply()
    var scenesJson: String
        get() = p.getString("scenes", "") ?: ""
        set(v) = p.edit().putString("scenes", v).apply()
    var scenesAt: Long
        get() = p.getLong("scenesAt", 0)
        set(v) = p.edit().putLong("scenesAt", v).apply()
    /** Garage doors (build 45), cached for the Garage tile: JSON [{id, name, state, since}]. */
    var doorsJson: String
        get() = p.getString("doors", "[]") ?: "[]"
        set(v) = p.edit().putString("doors", v).apply()
    var doorsAt: Long
        get() = p.getLong("doorsAt", 0)
        set(v) = p.edit().putLong("doorsAt", v).apply()
    /** The next couple of days' calendar events for the TARS tile, as JSON [{title, start, allDay}], and when fetched. */
    var eventsJson: String
        get() = p.getString("events", "") ?: ""
        set(v) = p.edit().putString("events", v).apply()
    var eventsAt: Long
        get() = p.getLong("eventsAt", 0)
        set(v) = p.edit().putLong("eventsAt", v).apply()
    /** Timers running (set here or on the phone), as JSON [{id, at, label}], for the countdown. */
    var timersJson: String
        get() = p.getString("timers", "[]") ?: "[]"
        set(v) = p.edit().putString("timers", v).apply()
    val ready get() = uplink.startsWith("https://") && code.isNotBlank()
}

class UplinkError(message: String) : Exception(message)

/** The watch never got a connection, so nothing was sent: asking again can't do anything twice (build 39). */
class NoSignal(cause: Throwable) : java.io.IOException("No signal", cause)

/** A routine's song for the watch to play itself (the Movie Room TV was off), then run [standDown]. */
data class Song(val url: String, val name: String, val standDown: String?) {
    companion object {
        fun of(o: JSONObject?): Song? {
            val url = o?.optString("url").orEmpty()
            if (!url.startsWith("https://")) return null
            return Song(url, o!!.optString("name", "Song"), o.optString("standDown").ifBlank { null })
        }
    }
}

/** A timer the uplink started for the watch: it rings here at [at] (ms since 1970). */
/** A running timer. from: when it was set (ms), so the tile's ring can drain; 0 if unknown. */
data class WatchTimer(val id: String, val at: Long, val label: String, val from: Long = 0L)

data class Answer(
    val text: String, val joke: Boolean, val actions: List<String>, val tail: String = "",
    val song: Song? = null, val standDown: Boolean = false,
    val timers: List<WatchTimer> = emptyList(), val timerCancel: List<String> = emptyList(),
    val timing: JSONObject? = null, val kind: String = "plain",
    /** "live" when the uplink is streaming his voice in this answer, "fail" if it couldn't, "" from older uplinks. */
    val voice: String = "",
    /** A band tool TARS opened by tag (build 23): {kind: metronome|tuner|stop, bpm, beats}. */
    val tool: JSONObject? = null,
)

/** Talks to the TARS worker: POST /ask for the answer, POST /tts for his voice. Call off the main thread. */
class Uplink(private val prefs: Prefs) {

    private fun post(path: String, body: JSONObject, timeoutMs: Int, connectMs: Int = 10_000): HttpURLConnection {
        val c = URL(prefs.uplink + path).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = connectMs
        c.readTimeout = timeoutMs
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("X-Access-Code", prefs.code)
        // Connecting is its own step, so "never got through" can be told from "cut off partway".
        try { c.connect() } catch (e: java.io.IOException) { c.disconnect(); throw NoSignal(e) }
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

    private fun answerOf(j: JSONObject): Answer {
        val acts = mutableListOf<String>()
        val a = j.optJSONArray("actions") ?: JSONArray()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            acts.add((if (o.optBoolean("ok")) "" else "✗ ") + o.optString("type") + " " + o.optString("detail"))
        }
        var song: Song? = null
        var standDown = false
        val timers = mutableListOf<WatchTimer>()
        val cancels = mutableListOf<String>()
        var tool: JSONObject? = null
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            tool = tool ?: o.optJSONObject("tool")
            song = song ?: Song.of(o.optJSONObject("song"))
            if (o.optBoolean("standDown")) standDown = true
            o.optJSONObject("timer")?.let { t -> if (t.optLong("at") > 0) timers.add(WatchTimer(t.optString("id"), t.optLong("at"), t.optString("label"), System.currentTimeMillis())) }
            o.optJSONArray("timerCancel")?.let { c -> for (k in 0 until c.length()) cancels.add(c.optString(k)) }
        }
        return Answer(j.optString("text", "…"), j.optBoolean("joke"), acts, j.optString("tail", ""), song, standDown, timers, cancels,
            j.optJSONObject("timing"), j.optString("kind", "plain"), j.optString("voice", ""), tool)
    }

    /** What the answer stream sends besides the final answer (build 21). Called on the network thread. */
    interface Stream {
        fun sentence(text: String)
        /** His streamed voice: 16-bit mono audio at [rate] Hz. */
        fun audio(rate: Int, pcm: ByteArray) {}
        /** He's looking something up (band, email, quests) and hasn't said anything yet. */
        fun lookup(what: String) {}
        /** No connection yet: trying again (build 39). */
        fun retrying() {}
        /** False once Mat has stopped or replaced this question: don't send it late. */
        fun wanted(): Boolean = true
        /** The answer is complete (his voice may still be coming). */
        fun done(a: Answer)
        /** state "end": all of his voice has been sent; "fail": the streamed voice broke, speak the rest by sentence. */
        fun voice(state: String, hadAudio: Boolean) {}
    }

    /**
     * Opens /ask, trying again for a while when the watch has no connection yet (stepping outside: it's swapping Wi-Fi
     * for Bluetooth). Only a try that never connected is repeated, so nothing is ever asked twice (build 39).
     */
    private fun connectAsk(body: JSONObject, s: Stream): HttpURLConnection {
        val until = android.os.SystemClock.elapsedRealtime() + 15_000
        var wait = 700L
        while (true) {
            try { return post("/ask", body, 45_000, 6_000) } catch (e: NoSignal) {
                if (android.os.SystemClock.elapsedRealtime() + wait > until) throw e
                s.retrying()
                Thread.sleep(wait)
                if (!s.wanted()) throw e
                wait = (wait * 2).coerceAtMost(3_000L)
            }
        }
    }

    /** Sends the tries that never got through to the problem log; kept for next time if this fails too. */
    fun postMisses() {
        val a = prefs.takeMisses()
        if (a.length() == 0) return
        try {
            val c = post("/log", JSONObject().put("kind", "watch").put("detail", (0 until a.length()).joinToString(" | ") { a.optString(it) }), 10_000)
            try { if (c.responseCode != 200) throw errorOf(c) } finally { c.disconnect() }
        } catch (e: Exception) {
            if (prefs.missesJson == "[]") prefs.missesJson = a.toString()
        }
    }

    /**
     * Streamed answer: each sentence as TARS writes it, then the answer; with [live], his voice comes in the same
     * stream (worker 2.25). Returns when the stream ends. Throws if it breaks before the answer is complete.
     */
    fun askStream(text: String, history: List<Pair<String, String>>, live: Boolean, s: Stream, rid: String = "") {
        val hist = JSONArray()
        for ((role, t) in history.takeLast(8)) hist.put(JSONObject().put("role", role).put("text", t))
        val body = JSONObject().put("text", text).put("history", hist).put("device", "watch").put("stream", true)
        if (live) body.put("voice", "live")
        if (rid.isNotEmpty()) body.put("rid", rid)
        val c = connectAsk(body, s)
        var answered = false
        var voiceSaid = false
        try {
            if (c.responseCode != 200) throw errorOf(c)
            c.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (line.isBlank()) continue
                    val j = JSONObject(line)
                    when (j.optString("type")) {
                        "sentence" -> s.sentence(j.optString("text"))
                        "audio" -> runCatching { android.util.Base64.decode(j.optString("pcm"), android.util.Base64.DEFAULT) }
                            .getOrNull()?.let { s.audio(j.optInt("rate", 22050), it) }
                        "lookup" -> s.lookup(j.optString("what"))
                        "done" -> { answered = true; s.done(answerOf(j)); if (!live) return }
                        "voice" -> { voiceSaid = true; s.voice(j.optString("state"), j.optBoolean("audio", true)) }
                        "error" -> throw UplinkError(j.optString("error", "Uplink error"))
                    }
                }
            }
            if (!answered) throw UplinkError("The uplink stopped mid-answer")
        } catch (e: Exception) {
            if (!answered) throw e
        } finally {
            if (answered && live && !voiceSaid) s.voice("end", true)        // stream cut after the answer: play what came
            c.disconnect()
        }
    }

    /**
     * The answer of an /ask whose connection dropped (worker 2.29, build 22): the uplink keeps finishing it and saves
     * it under [rid]. Waits up to ~20 s on the uplink's side. Null if it never finished. Never re-runs anything.
     */
    fun askResult(rid: String): Answer? {
        val c = URL(prefs.uplink + "/ask/result?rid=" + java.net.URLEncoder.encode(rid, "UTF-8")).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 30_000
        c.setRequestProperty("X-Access-Code", prefs.code)
        try {
            if (c.responseCode != 200) return null
            val j = JSONObject(c.inputStream.bufferedReader().readText())
            return if (j.optBoolean("ok")) j.optJSONObject("answer")?.let { answerOf(it) } else null
        } finally { c.disconnect() }
    }

    /** The mic just opened: the uplink gathers the slow context while Mat talks (worker 2.25). */
    fun warm() {
        val c = post("/warm", JSONObject().put("device", "watch"), 5_000)
        try { c.responseCode } finally { c.disconnect() }
    }

    /** One response-speed trace for /perf (build 15). */
    fun postPerf(body: JSONObject) {
        val c = post("/perf", body, 10_000)
        try { c.responseCode } finally { c.disconnect() }
    }

    /** Scenes and routines from the house: (entity id, name). */
    fun scenes(): List<Pair<String, String>> {
        val c = URL(prefs.uplink + "/home").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("X-Access-Code", prefs.code)
        try {
            if (c.responseCode != 200) throw errorOf(c)
            val a = JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("scenes") ?: JSONArray()
            return (0 until a.length()).map { a.getJSONObject(it) }.map { it.optString("id") to it.optString("name") }
        } finally { c.disconnect() }
    }

    /**
     * Runs a scene; a routine with a song plays it on the Movie Room TV, Stand Down stops it.
     * Returns the song for the watch to play itself when the TV is off (else null).
     */
    fun runScene(id: String): Song? {
        val c = post("/home", JSONObject().put("scene", id).put("song", true), 20_000)
        try {
            if (c.responseCode != 200) throw errorOf(c)
            return Song.of(JSONObject(c.inputStream.bufferedReader().readText()).optJSONObject("local"))
        } finally { c.disconnect() }
    }

    /** Garage doors from Home Assistant (build 45): the uplink's GET /home `doors`. */
    fun doors(): List<Door> {
        val c = URL(prefs.uplink + "/home").openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 12_000
        c.setRequestProperty("X-Access-Code", prefs.code)
        try {
            if (c.responseCode != 200) throw errorOf(c)
            return Door.list(JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("doors"))
        } finally { c.disconnect() }
    }

    /** Opens or closes a garage door; returns the doors as Home Assistant reports them just after. */
    fun moveDoor(id: String, open: Boolean): List<Door> {
        val c = post("/home", JSONObject().put("door", id).put("action", if (open) "open" else "close"), 20_000)
        try {
            if (c.responseCode != 200) throw errorOf(c)
            return Door.list(JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("doors"))
        } finally { c.disconnect() }
    }

    /** Today's and tomorrow's calendar events (for the tile): JSON [{title, start "YYYY-MM-DDTHH:MM", allDay}]. */
    fun events(): JSONArray {
        val c = URL(prefs.uplink + "/calendar?days=2").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("X-Access-Code", prefs.code)
        try {
            if (c.responseCode != 200) throw errorOf(c)
            val a = JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("events") ?: JSONArray()
            val out = JSONArray()
            for (i in 0 until a.length()) a.getJSONObject(i).let { e ->
                out.put(JSONObject().put("title", e.optString("title")).put("start", e.optString("start")).put("allDay", e.optBoolean("allDay")))
            }
            return out
        } finally { c.disconnect() }
    }

    /** Every timer the uplink is running (phone and watch), soonest first. */
    /** Student names the uplink keeps from the Hub (worker 2.30), for speech hints. Empty when the Hub isn't connected. */
    fun roster(): List<String> {
        val c = URL(prefs.uplink + "/hub/roster").openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 10_000
        c.setRequestProperty("X-Access-Code", prefs.code)
        try {
            if (c.responseCode != 200) return emptyList()
            val a = JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("names") ?: return emptyList()
            return (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }
        } finally { c.disconnect() }
    }

    fun timers(): List<WatchTimer> {
        val c = URL(prefs.uplink + "/alarms").openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 10_000
        c.setRequestProperty("X-Access-Code", prefs.code)
        try {
            if (c.responseCode != 200) throw errorOf(c)
            val a = JSONObject(c.inputStream.bufferedReader().readText()).optJSONArray("items") ?: JSONArray()
            val now = System.currentTimeMillis()
            return (0 until a.length()).map { a.getJSONObject(it) }
                .filter { it.optString("kind") == "timer" && it.optLong("at") > now }
                .map { WatchTimer(it.optString("id"), it.optLong("at"), it.optString("text"), it.optLong("set")) }
                .sortedBy { it.at }
        } finally { c.disconnect() }
    }

    fun cancelTimer(id: String) {
        val c = post("/alarms", JSONObject().put("cancel", id), 10_000)
        try { if (c.responseCode != 200) throw errorOf(c) } finally { c.disconnect() }
    }

    /** The newest build on the watch-latest release (0 if unknown). */
    fun latestBuild(): Int {
        val c = URL("https://api.github.com/repos/artificialfear/tars/releases/tags/watch-latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 8_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (c.responseCode != 200) return 0
            val name = JSONObject(c.inputStream.bufferedReader().readText()).optString("name")
            return Regex("build (\\d+)").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0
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

    /** TARS's voice for [text], saved to [f] (written to a temp file first so a cut-off download is never kept). */
    fun speechTo(text: String, f: File) {
        val c = post("/tts", JSONObject().put("text", text), 30_000)
        try {
            if (c.responseCode != 200) throw errorOf(c)
            val tmp = File(f.parentFile, f.name + ".part")
            c.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (tmp.length() > 1000) tmp.renameTo(f) else tmp.delete()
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


/** A garage door as the uplink reports it (build 45). state: open, closed, opening, closing, unavailable. */
data class Door(val id: String, val name: String, val state: String, val since: String) {
    val isOpen get() = state == "open" || state == "opening"
    val offline get() = state.isBlank() || state == "unavailable" || state == "unknown"
    val moving get() = state == "opening" || state == "closing"

    /** "CLOSED", "OPEN · 12 MIN", "OPENING", "OFFLINE". */
    fun word(now: Long = System.currentTimeMillis()): String {
        if (offline) return "OFFLINE"
        if (state == "open") {
            val t = runCatching { java.time.OffsetDateTime.parse(since).toInstant().toEpochMilli() }.getOrNull()
            if (t != null) {
                val m = ((now - t) / 60_000).toInt()
                if (m >= 1) return "OPEN · " + if (m < 60) "$m MIN" else "${m / 60} H ${m % 60} MIN"
            }
            return "OPEN"
        }
        return state.uppercase()
    }

    /** When the door last changed (open → closed or back), or null. */
    fun sinceMs(): Long? = runCatching { java.time.OffsetDateTime.parse(since).toInstant().toEpochMilli() }.getOrNull()

    /** "OPEN", "CLOSED", "OPENING", "OFFLINE": the state alone, without the time. */
    fun label(): String = if (offline) "OFFLINE" else state.uppercase()

    /** "for 2 h 5 min", "for 12 min", "just now" (build 54: the tile shows this for open and closed). */
    fun forText(now: Long = System.currentTimeMillis()): String {
        val t = sinceMs() ?: return ""
        val m = ((now - t) / 60_000).toInt()
        return when {
            m < 1 -> "just now"
            m < 60 -> "for $m min"
            m < 48 * 60 -> "for ${m / 60} h" + if (m % 60 > 0) " ${m % 60} min" else ""
            else -> "for ${m / 1440} days"
        }
    }

    /** "since 11:25 AM", or "since Dec 18" when it was before today. */
    fun sinceText(now: Long = System.currentTimeMillis()): String {
        val t = sinceMs() ?: return ""
        val z = java.time.ZoneId.systemDefault()
        val at = java.time.Instant.ofEpochMilli(t).atZone(z)
        val today = java.time.Instant.ofEpochMilli(now).atZone(z).toLocalDate()
        val f = if (at.toLocalDate() == today) "h:mm a" else "MMM d"
        return "since " + at.format(java.time.format.DateTimeFormatter.ofPattern(f, java.util.Locale.US))
    }

    fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("state", state).put("since", since)

    companion object {
        fun list(a: JSONArray?): List<Door> {
            if (a == null) return emptyList()
            return (0 until a.length()).map { a.getJSONObject(it) }
                .map { Door(it.optString("id"), it.optString("name"), it.optString("state"), it.optString("since")) }
        }
        fun saved(prefs: Prefs): List<Door> = runCatching { list(JSONArray(prefs.doorsJson)) }.getOrDefault(emptyList())
        fun save(prefs: Prefs, doors: List<Door>) {
            val a = JSONArray(); doors.forEach { a.put(it.json()) }
            prefs.doorsJson = a.toString(); prefs.doorsAt = System.currentTimeMillis()
        }
    }
}
