package com.artificialfear.tars.car

import android.content.Context
import android.os.SystemClock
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
    /** sure: he confirmed it from the "away from home" page. */
    data class Garage(val open: Boolean, val sure: Boolean = false) : Want
    data object GarageState : Want
}

/** Turns a [Want] into a [Clip] on its own thread: gets the words from the uplink, then his voice. */
class Engine(
    private val context: Context,
    private val onTitle: (id: String, title: String) -> Unit,
    private val onSaved: () -> Unit,
    /** Queue [id] right after [after]: what he says once the door has finished. */
    private val onFollow: (after: String, id: String, title: String) -> Unit = { _, _, _ -> },
    private val onInfo: () -> Unit = {},
) {
    @Volatile var info: Info? = null; private set
    @Volatile var infoAt = 0L; private set
    @Volatile var hub: Int? = null; private set
    private var askedAt = 0L
    private var hubAt = 0L
    @Volatile private var movedAt = 0L

    val prefs = Prefs(context)
    val store = Store(context)
    private val uplink = Uplink(prefs)
    private val lines = Lines(context, uplink)
    private val pool = Executors.newCachedThreadPool()
    private val clips = object : LinkedHashMap<String, Clip>() {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Clip>) = size > 5
    }

    fun clip(id: String): Clip? = synchronized(clips) { clips[id] }

    private fun newClip() = Clip(UUID.randomUUID().toString().replace("-", "").take(16)).also { synchronized(clips) { clips[it.id] = it } }

    /** Reads the tiles again if they're older than [olderThan] ms. Asking counts even if it fails, so a dead signal isn't hammered. */
    @Synchronized fun refresh(olderThan: Long) {
        val now = SystemClock.elapsedRealtime()
        if (!prefs.ready || (askedAt > 0 && now - askedAt < olderThan)) return
        askedAt = now
        pool.execute { runCatching { take(uplink.car()) }.onFailure { onInfo() } }
        if (hubAt == 0L || now - hubAt > 10 * 60_000) {
            hubAt = now
            pool.execute { runCatching { hub = uplink.hubCount() }.onSuccess { onInfo() } }
        }
    }
    private fun take(i: Info): Info { info = i; infoAt = SystemClock.elapsedRealtime(); onInfo(); return i }

    /** Starts it and returns the clip's id. */
    fun start(want: Want): String {
        val clip = newClip()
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
            is Want.GarageState -> {
                val d = take(uplink.car()).door
                garageSay(clip, when { d == null || d.offline -> Lines.G_GONE; d.state == "open" -> Lines.G_OPEN; d.state == "closed" -> Lines.G_CLOSED; d.state == "opening" -> Lines.G_OPENING; else -> Lines.G_CLOSING })
            }
            is Want.Garage -> garage(clip, want)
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

    private fun garageSay(clip: Clip, line: String) {
        onTitle(clip.id, Lines.TITLES[line].orEmpty())
        if (!lines.play(line, clip)) throw UplinkError(Lines.TITLES[line].orEmpty())
    }

    /**
     * Opens or closes the garage, then says how it ended. The door is read again first, so an old screen can't act on a
     * door that has already moved, and a second tap while it's moving sends nothing.
     */
    private fun garage(clip: Clip, w: Want.Garage) {
        val now = try { take(uplink.car()) } catch (e: IOException) { garageSay(clip, Lines.G_FAIL); return }
        val d = now.door
        val go = if (w.open) Lines.G_OPENING else Lines.G_CLOSING
        if (d == null || d.offline) { garageSay(clip, Lines.G_GONE); return }
        if (d.state == (if (w.open) "open" else "closed")) { garageSay(clip, if (w.open) Lines.G_OPEN else Lines.G_CLOSED); return }
        if (w.open && now.away != false && !w.sure) { garageSay(clip, Lines.G_AWAY); return }
        val mine = synchronized(this) {
            val t = SystemClock.elapsedRealtime()
            if (d.moving || (movedAt > 0 && t - movedAt < stallMs)) false else { movedAt = t; true }
        }
        if (!mine) { garageSay(clip, Lines.G_BUSY); return }
        try { uplink.moveDoor(d.id, w.open) } catch (e: IOException) {
            log("garage ${if (w.open) "open" else "close"}: ${e.message}")
            garageSay(clip, Lines.G_FAIL); return
        }
        val end = newClip()
        pool.execute {
            try { val how = watchDoor(w.open); movedAt = 0L; garageSay(end, how); end.finish() } catch (e: Exception) { movedAt = 0L; fail(end, e) }
        }
        onFollow(clip.id, end.id, "Waiting for the door…")
        garageSay(clip, go)
    }

    /** MyQ says "opening" whether or not the door moves; the uplink corrects that from the door's own sensor after 18 s. */
    private fun watchDoor(open: Boolean): String {
        val began = SystemClock.elapsedRealtime()
        val want = if (open) "open" else "closed"
        while (true) {
            Thread.sleep(pollMs)
            val asked = SystemClock.elapsedRealtime() - began
            val s = runCatching { take(uplink.car()) }.getOrNull()?.door?.state
            if (s == want) return if (open) Lines.G_OPEN else Lines.G_CLOSED
            if (asked >= stallMs && open && s == "closed") { log("garage open: sent, but the door hasn't moved"); return Lines.G_STUCK }
            if (asked >= stallMs * 5 / 2) { log("garage $want: sent, but the door still reads ${s ?: "nothing"}"); return Lines.G_UNSURE }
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
        log("talk: $s")
    }
    private fun log(s: String) { pool.execute { runCatching { uplink.log(s) } } }

    fun ping() = uplink.ping()
    /** His fixed lines, made once and kept, so the garage never waits on them. */
    fun prepareLines() { if (prefs.ready) pool.execute { runCatching { lines.fetch() } } }
    fun close() { pool.shutdown() }

    companion object {
        /** Tests shorten these. */
        @Volatile var stallMs = 20_000L
        @Volatile var pollMs = 2_500L
    }
}

/** A few fixed lines in his voice, saved at setup so they play with no signal. */
class Lines(context: Context, private val uplink: Uplink) {
    private val root = java.io.File(context.filesDir, "lines")
    private val dir get() = root.apply { mkdirs() }
    private fun file(name: String) = java.io.File(dir, "$name.mp3")

    fun fetch() {
        for (name in TEXT.keys) make(name)
    }
    private fun make(name: String) {
        if (file(name).exists()) return
        val out = java.io.ByteArrayOutputStream()
        uplink.speech(TEXT.getValue(name)) { b, n -> out.write(b, 0, n) }
        if (out.size() == 0) return
        val tmp = java.io.File(dir, "$name.${Thread.currentThread().id}.part")
        tmp.writeBytes(out.toByteArray()); tmp.renameTo(file(name))
    }
    fun play(name: String, clip: Clip): Boolean {
        if (!file(name).exists()) runCatching { make(name) }
        val f = file(name).takeIf { it.exists() } ?: return false
        clip.add(f.readBytes())
        return true
    }
    companion object {
        const val MISSED = "missed"; const val NO_MIC = "nomic"; const val NO_UPLINK = "nouplink"
        const val G_OPENING = "g_opening"; const val G_CLOSING = "g_closing"; const val G_OPEN = "g_open"; const val G_CLOSED = "g_closed"
        const val G_STUCK = "g_stuck"; const val G_UNSURE = "g_unsure"; const val G_AWAY = "g_away"; const val G_GONE = "g_gone"
        const val G_FAIL = "g_fail"; const val G_BUSY = "g_busy"
        /** What the car screen says while he speaks a garage line. */
        val TITLES = mapOf(
            G_OPENING to "Opening the garage", G_CLOSING to "Closing the garage", G_OPEN to "Garage is open", G_CLOSED to "Garage is closed",
            G_STUCK to "Door hasn't moved", G_UNSURE to "Not confirmed. Check the door.", G_AWAY to "Away from home: not opened",
            G_GONE to "Can't see the garage", G_FAIL to "The garage didn't answer", G_BUSY to "The door is already moving",
        )
        val TEXT = mapOf(
            MISSED to "I didn't catch that. Try me again.",
            NO_MIC to "The microphone wouldn't open from the car. Ask through Google instead.",
            NO_UPLINK to "I can't reach the uplink. Try again in a minute.",
            G_OPENING to "Opening the garage.",
            G_CLOSING to "Closing the garage.",
            G_OPEN to "The garage is open.",
            G_CLOSED to "The garage is closed.",
            G_STUCK to "The door hasn't moved. Check it, then try again.",
            G_UNSURE to "I can't confirm the door finished. Check it yourself.",
            G_AWAY to "I don't have you at home, so I left it shut. If you mean it, use open anyway in the garage tab.",
            G_GONE to "I can't see the garage right now.",
            G_FAIL to "The garage didn't answer. Check the door.",
            G_BUSY to "The door is already moving.",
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
