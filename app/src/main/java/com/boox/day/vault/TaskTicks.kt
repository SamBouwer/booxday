package com.boox.day.vault

/**
 * Tasks ticked in Obsidian (Dec 2026): each task line BooxDay writes ends in a hidden
 * `%%booxday-task:<id>%%`. BooxDay remembers how it wrote each box ([WrittenTick]); a box that reads
 * otherwise in the note was ticked or unticked in Obsidian, and goes back to the task, unless the
 * task changed in BooxDay since (its revision moved on), when BooxDay's state wins.
 */
data class WrittenTick(val done: Boolean, val revision: String) {
    fun serialize() = "${if (done) 1 else 0}|$revision"

    companion object {
        fun parse(text: String): WrittenTick? {
            val bar = text.indexOf('|').takeIf { it == 1 } ?: return null
            return when (text[0]) {
                '1' -> WrittenTick(true, text.substring(bar + 1))
                '0' -> WrittenTick(false, text.substring(bar + 1))
                else -> null
            }
        }
    }
}

object TaskTicks {
    /** "- [x] Title … %%booxday-task:<id>%%": the box and the id (other text, as Tasks' "✅ date", may follow). */
    private val TICK_LINE = Regex("""^\s*[-*+]\s+\[(.)]\s.*%%booxday-task:([^%\s]+)%%""")

    fun mark(taskId: String) = "%%booxday-task:$taskId%%"

    /** Each marked task's box in [note]: true ticked ("x"), false open (" "). Other boxes (Tasks' "-", "/") are left out. */
    fun ticksIn(note: String): Map<String, Boolean> = buildMap {
        note.lineSequence().forEach { line ->
            val match = TICK_LINE.find(line) ?: return@forEach
            when (match.groupValues[1]) {
                "x", "X" -> put(match.groupValues[2], true)
                " " -> put(match.groupValues[2], false)
            }
        }
    }

    /**
     * The tasks to tick or untick: in [note] their box differs from how BooxDay [written] it, and
     * their [current] revision is still the written one. Each with the revision to guard the change.
     */
    fun changedInObsidian(
        note: String,
        written: Map<String, WrittenTick>,
        current: Map<String, String?>
    ): Map<String, WrittenTick> = buildMap {
        ticksIn(note).forEach { (id, done) ->
            val was = written[id] ?: return@forEach
            if (done != was.done && current[id] == was.revision) put(id, WrittenTick(done, was.revision))
        }
    }
}
