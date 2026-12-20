package com.artificialfear.tars.watch

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Ember on the watch (build 46): Mat's people and their lanterns, from the uplink's /hearth (the phone's Ember page,
 * formerly Hearthside). The tile shows the three dimmest; EmberActivity shows everyone and logs a call, text or visit.
 * Emily's card is only in the activity (Mat: not on the tile, where anyone glancing at his wrist could see it).
 */
data class EmberPerson(
    val id: String, val name: String, val pid: String, val rel: String,
    val hearts: Int, val days: Int?, val overdue: Boolean, val how: String, val birthdayIn: Int?,
    /** Saved in Ember on the phone (build 51): CALL / TEXT on the watch. Blank when none. */
    val phone: String = "",
) {
    /** "today", "yesterday", "5 days ago", or "nothing logged yet". */
    fun ago(): String = agoText(days)

    companion object {
        fun from(o: JSONObject) = EmberPerson(
            id = o.optString("id"), name = o.optString("name"), pid = o.optString("pid").ifBlank { o.optString("id") },
            rel = o.optString("rel"), hearts = o.optInt("hearts", 0),
            days = if (o.isNull("days")) null else o.optInt("days"), overdue = o.optBoolean("overdue"),
            how = o.optString("how"), birthdayIn = if (o.isNull("birthdayIn") || !o.has("birthdayIn")) null else o.optInt("birthdayIn"),
            phone = if (o.isNull("phone")) "" else o.optString("phone"),
        )
    }
}

data class EmberMeter(val hearts: Int, val days: Int?, val overdue: Boolean, val every: Int) {
    companion object {
        fun from(o: JSONObject?) = EmberMeter(
            o?.optInt("hearts", 0) ?: 0, if (o == null || o.isNull("days")) null else o.optInt("days"),
            o?.optBoolean("overdue") ?: false, o?.optInt("every", 0) ?: 0,
        )
    }
}

data class EmberSpouse(val name: String, val pid: String, val date: EmberMeter, val surprise: EmberMeter, val birthdayIn: Int?, val anniversaryIn: Int?)

data class EmberBoard(val ready: Boolean, val people: List<EmberPerson>, val spouse: EmberSpouse?) {
    /** Dimmest first: fewest hearts, then longest since. */
    fun sorted(): List<EmberPerson> = people.sortedWith(compareBy<EmberPerson> { it.hearts }.thenByDescending { it.days ?: 9999 })
    val low get() = people.count { it.overdue }

    companion object {
        fun parse(txt: String): EmberBoard {
            val o = JSONObject(txt)
            val arr = o.optJSONArray("people") ?: JSONArray()
            val people = (0 until arr.length()).map { EmberPerson.from(arr.getJSONObject(it)) }
            val s = o.optJSONObject("spouse")
            val spouse = s?.let {
                EmberSpouse(it.optString("name"), it.optString("pid").ifBlank { "emily" }, EmberMeter.from(it.optJSONObject("date")),
                    EmberMeter.from(it.optJSONObject("surprise")),
                    if (it.isNull("birthdayIn") || !it.has("birthdayIn")) null else it.optInt("birthdayIn"),
                    if (it.isNull("anniversaryIn") || !it.has("anniversaryIn")) null else it.optInt("anniversaryIn"))
            }
            return EmberBoard(o.optBoolean("ready"), people, spouse)
        }
    }
}

fun agoText(days: Int?): String = when (days) {
    null -> "nothing logged yet"
    0 -> "today"
    1 -> "yesterday"
    else -> "$days days ago"
}

const val EMBER_RED = 0xFFE0475A.toInt()
const val EMBER_EMPTY = 0xFF4A3A52.toInt()
const val EMBER_GOLD = 0xFFE0A84A.toInt()
const val EMBER_INK = 0xFFF3E3C3.toInt()
const val EMBER_DIM = 0xFFA99278.toInt()

/** Five hearts as colored text: ♥ filled in red, the rest dim. */
fun heartsSpan(n: Int): CharSequence {
    val sb = SpannableStringBuilder()
    for (i in 0 until 5) {
        val start = sb.length
        sb.append("♥")
        sb.setSpan(ForegroundColorSpan(if (i < n) EMBER_RED else EMBER_EMPTY), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return sb
}

/** The portrait drawable for a person: ember_<pid>, or a silhouette for someone Claude hasn't drawn yet. */
fun emberPortrait(context: Context, pid: String): Int {
    val clean = pid.lowercase().replace(Regex("[^a-z0-9_]"), "")
    val id = if (clean.isBlank()) 0 else context.resources.getIdentifier("ember_$clean", "drawable", context.packageName)
    return if (id != 0) id else R.drawable.ember_none
}

/** The board, cached on the watch so the tile shows something right away. */
object EmberStore {
    private fun sp(c: Context) = c.getSharedPreferences("tars", Context.MODE_PRIVATE)
    fun saved(c: Context): EmberBoard? = sp(c).getString("ember", null)?.let { runCatching { EmberBoard.parse(it) }.getOrNull() }
    fun savedAt(c: Context): Long = sp(c).getLong("emberAt", 0L)
    fun save(c: Context, txt: String) { sp(c).edit().putString("ember", txt).putLong("emberAt", System.currentTimeMillis()).apply() }

    /** GET /hearth. Call off the main thread. */
    fun fetch(c: Context, prefs: Prefs): EmberBoard {
        val conn = URL(prefs.uplink + "/hearth").openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000; conn.readTimeout = 12_000
        conn.setRequestProperty("X-Access-Code", prefs.code)
        try {
            if (conn.responseCode == 401) throw UplinkError("Access code rejected")
            val txt = (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: ""
            if (conn.responseCode !in 200..299 && !txt.contains("\"people\"")) throw UplinkError("Ember error " + conn.responseCode)
            save(c, txt)
            return EmberBoard.parse(txt)
        } finally { conn.disconnect() }
    }

    /** POST /hearth {log:{who, how}}; returns the new board and the uplink's message (if it refused). */
    fun log(c: Context, prefs: Prefs, who: String, how: String): Pair<EmberBoard?, String?> {
        val conn = URL(prefs.uplink + "/hearth").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"; conn.connectTimeout = 8_000; conn.readTimeout = 12_000; conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("X-Access-Code", prefs.code)
        try {
            conn.outputStream.use { it.write(JSONObject().put("log", JSONObject().put("who", who).put("how", how)).toString().toByteArray()) }
            val ok = conn.responseCode in 200..299
            val txt = (if (ok) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: ""
            val o = runCatching { JSONObject(txt) }.getOrNull()
            if (ok && txt.contains("\"people\"")) save(c, txt)
            val board = if (txt.contains("\"people\"")) runCatching { EmberBoard.parse(txt) }.getOrNull() else null
            val say = if (ok && o?.optBoolean("ok") == true) null else (o?.optString("say")?.ifBlank { null } ?: o?.optString("error")?.ifBlank { null } ?: "Ember error " + conn.responseCode)
            return board to say
        } finally { conn.disconnect() }
    }
}
