package com.artificialfear.tars.watch

/**
 * Things the watch answers by itself, before (or without) the uplink (build 23): the metronome and tuner start
 * instantly and work with no signal, and a plain timer still gets set on the watch when the uplink can't be reached.
 */
object Local {
    sealed class Cmd {
        data class Metronome(val bpm: Int, val beats: Int) : Cmd()
        object Tuner : Cmd()
        object StopTool : Cmd()
    }

    private val WORDS = mapOf(
        "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
    )

    /** A metronome / tuner request, or null (anything else goes to TARS as usual). */
    fun parse(raw: String): Cmd? {
        val t = raw.lowercase().replace(Regex("[^a-z0-9/ ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (Regex("\\b(stop|end|kill|turn off|close|cancel) (the )?(metronome|click|tuner|beat)\\b").containsMatchIn(t)) return Cmd.StopTool
        if (Regex("\\b(tuner|tuning)\\b").containsMatchIn(t) && !Regex("\\btuning (in|into)\\b").containsMatchIn(t)) return Cmd.Tuner
        val mentions = Regex("\\b(metronome|tempo|bpm|beats per minute|click track|quarter (note )?(equals|=))\\b").containsMatchIn(t)
        val giveMe = Regex("\\b(give me|set it to|set the metronome to|metronome (at|to|on)) (\\d{2,3})\\b").find(t)
        val num = giveMe?.groupValues?.get(3)?.toIntOrNull()
            ?: if (mentions) Regex("\\b(\\d{2,3})\\b").find(t)?.groupValues?.get(1)?.toIntOrNull() else null
        // "give me 92" alone counts only when the number is a sensible tempo; "give me 5 minutes" is not one.
        if (num == null && !mentions) return null
        if (num == null && !t.contains("metronome")) return null      // "what's the tempo of this song?" is a question for TARS
        if (giveMe != null && Regex("\\b(minutes?|seconds?|hours?|percent|dollars?)\\b").containsMatchIn(t)) return null
        val bpm = num?.takeIf { it in 30..300 } ?: if (mentions) 0 else return null
        val beats = Regex("\\b(in|beats? per bar|meter of) (\\d|two|three|four|five|six|seven)\\b").find(t)?.groupValues?.get(2)
            ?.let { it.toIntOrNull() ?: WORDS[it] }
            ?: Regex("\\b(\\d)/(4|8)\\b").find(t)?.groupValues?.get(1)?.toIntOrNull()
            ?: 0
        return Cmd.Metronome(bpm, beats)
    }

    /** "set a timer for 10 minutes (for pasta)" → (seconds, label), for when the uplink can't be reached. */
    fun timer(raw: String): Pair<Long, String>? {
        val t = raw.lowercase()
        val m = Regex("timer (for )?(\\d+) ?(seconds?|secs?|minutes?|mins?|hours?|hrs?)").find(t) ?: return null
        val n = m.groupValues[2].toLongOrNull() ?: return null
        val unit = m.groupValues[3]
        val secs = when { unit.startsWith("s") -> n; unit.startsWith("h") -> n * 3600; else -> n * 60 }
        if (secs !in 1..(24 * 3600)) return null
        val label = Regex("timer (for )?\\d+ ?\\w+ (for|called) ([a-z ]{2,30})$").find(t)?.groupValues?.get(3)?.trim() ?: ""
        return secs to label
    }
}
