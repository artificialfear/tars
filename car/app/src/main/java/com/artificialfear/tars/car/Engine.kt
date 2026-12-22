package com.artificialfear.tars.car

import android.content.Context
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executors

/** Something to play: a tap in the car, a voice request, or a replay. */
sealed interface Want {
    data class Brief(val kind: String) : Want
    data class Ask(val text: String) : Want
    data class Replay(val id: String) : Want
    data object Talk : Want
}

/** Turns a [Want] into a [Clip] on its own thread: gets the words from the uplink, then his voice. */
class Engine(private val context: Context, private val onTitle: (id: String, title: String) -> Unit, private val onSaved: () -> Unit) {
    val prefs = Prefs(context)
    val store = Store(context)
    private val uplink = Uplink(prefs)
    private val lines = Lines(context, uplink)
    private val pool = Executors.newCachedThreadPool()
    private val clips = object : LinkedHashMap<String, Clip>() {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Clip>) = size > 3
    }

    fun clip(id: String): Clip? = synchronized(clips) { clips[id] }

    /** Starts it and returns the clip's id. */
    fun start(want: Want): String {
        val clip = Clip(UUID.randomUUID().toString().replace("-", "").take(16))
        synchronized(clips) { clips[clip.id] = clip }
        pool.execute {
            try {
                run(clip, want)
                clip.finish()
            } catch (e: Exception) {
                fail(clip, e)
            }
        }
        return clip.id
    }

    private fun run(clip: Clip, want: Want) {
        when (want) {
            is Want.Replay -> {
                val item = store.get(want.id) ?: throw IOException("That one's gone")
                playSaved(clip, item)
            }
            is Want.Brief -> {
                val title = if (want.kind == "evening") "Evening wrap-up" else "Morning briefing"
                val last = uplink.latestBriefing()
                // Today's briefing is already written: read that one out instead of paying for another.
                val b = if (last.kind == want.kind && last.date == LocalDate.now().toString() && last.text.isNotBlank()) last else uplink.newBriefing(want.kind)
                if (b.text.isBlank()) throw UplinkError("No briefing came back")
                val key = b.kind + b.at
                store.byKey(key)?.let { playSaved(clip, it); return }
                save(Store.Item(clip.id, key, title, b.text, System.currentTimeMillis()))
                speak(clip, clip.id, b.text)
            }
            is Want.Ask -> ask(clip, want.text)
            is Want.Talk -> {
                onTitle(clip.id, "Listening…")
                val from = System.currentTimeMillis()
                val heard = try { Listen.hear(context) } catch (e: Listen.Failed) {
                    note("${e.way}: ${e.message}")
                    onTitle(clip.id, if (e.quiet) "Didn't catch that" else e.message.orEmpty())
                    lines.play(if (e.quiet) Lines.MISSED else Lines.NO_MIC, clip)
                    return
                }
                note("${heard.way}: worked, ${(System.currentTimeMillis() - from) / 1000} s")
                ask(clip, heard.text)
            }
        }
    }

    private fun ask(clip: Clip, text: String) {
        val title = text.replaceFirstChar { it.uppercase() }.take(60)
        onTitle(clip.id, title)
        var started = false
        val a = uplink.ask(text, clip.id) { rate, pcm ->
            if (!started) { started = true; clip.add(PcmExtractor.header(rate)) }
            clip.add(pcm)
        }
        save(Store.Item(clip.id, "", title, a.text, System.currentTimeMillis()))
        if (!started) speak(clip, clip.id, a.text)
        else if (a.whole) keep(clip.id, clip)
        else onTitle(clip.id, "Cut off. Use Replay to hear it all.")
    }

    private fun playSaved(clip: Clip, item: Store.Item) {
        onTitle(clip.id, item.title)
        val b = store.audio(item.id)
        if (b != null) clip.add(b) else speak(clip, item.id, item.text)
    }

    private fun speak(clip: Clip, saveAs: String, text: String) {
        uplink.speech(text) { b, n -> clip.add(b, n) }
        if (clip.bytes == 0) throw UplinkError("No voice came back")
        keep(saveAs, clip)
    }

    // A full phone mustn't cost him the answer: he still says it, it just isn't kept.
    private fun save(item: Store.Item) { runCatching { store.add(item); onSaved() } }
    private fun keep(id: String, clip: Clip) { runCatching { store.saveAudio(id, clip.copy()) } }

    private fun fail(clip: Clip, e: Exception) {
        onTitle(clip.id, if (e is NoSignal) "No signal. Try again in a minute." else e.message ?: "Something went wrong")
        if (clip.bytes == 0 && lines.play(Lines.NO_UPLINK, clip)) clip.finish()
        else clip.fail(e as? IOException ?: IOException(e))
    }

    private fun note(s: String) {
        prefs.lastTalk = s
        pool.execute { runCatching { uplink.log("talk: $s") } }
    }

    fun ping() = uplink.ping()
    fun prepareLines() = lines.fetch()
    fun close() { pool.shutdown() }
}

/** A few fixed lines in his voice, saved at setup so they play with no signal. */
class Lines(context: Context, private val uplink: Uplink) {
    private val root = java.io.File(context.filesDir, "lines")
    private val dir get() = root.apply { mkdirs() }
    private fun file(name: String) = java.io.File(dir, "$name.mp3")

    fun fetch() {
        for ((name, text) in TEXT) {
            if (file(name).exists()) continue
            val out = java.io.ByteArrayOutputStream()
            uplink.speech(text) { b, n -> out.write(b, 0, n) }
            if (out.size() > 0) file(name).writeBytes(out.toByteArray())
        }
    }
    fun play(name: String, clip: Clip): Boolean {
        if (!file(name).exists()) runCatching { fetch() }
        val f = file(name).takeIf { it.exists() } ?: return false
        clip.add(f.readBytes())
        return true
    }
    companion object {
        const val MISSED = "missed"; const val NO_MIC = "nomic"; const val NO_UPLINK = "nouplink"
        val TEXT = mapOf(
            MISSED to "I didn't catch that. Try me again.",
            NO_MIC to "The microphone wouldn't open from the car. Ask through Google instead.",
            NO_UPLINK to "I can't reach the uplink. Try again in a minute.",
        )
    }
}

/** What a spoken request means: his briefings, a replay, or a question for TARS. */
object Spoken {
    fun want(query: String?, latest: String?): Want {
        val q = query.orEmpty().trim().replace(Regex("\\s+(on|from|with|using)\\s+tars$", RegexOption.IGNORE_CASE), "").trim()
        val s = q.lowercase()
        return when {
            s.isEmpty() || s == "tars" || s == "something" || s == "some music" || s == "music" -> Want.Brief("morning")
            Regex("^(my |the |today'?s )?(evening )?wrap[- ]?up$|^(my |the )?evening briefing$").matches(s) -> Want.Brief("evening")
            Regex("^(my |the |today'?s )?(morning )?(briefing|brief|rundown)$").matches(s) -> Want.Brief("morning")
            latest != null && Regex("^(that again|it again|(the |my )?last (one|answer))$").matches(s) -> Want.Replay(latest)
            else -> Want.Ask(q)
        }
    }
}
