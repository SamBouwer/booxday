package com.boox.day.vault

/**
 * Tasks ticked in Obsidian (Dec 2026): each task line BooxDay writes ends in a hidden
 * `%%booxday-task:<id>%%`. BooxDay remembers how it wrote each task ([TaskBox]); a box that reads
 * otherwise in the note was ticked or unticked in Obsidian, and goes back to the task
 * ([changedInObsidian]). [TaskBox] is also a task as it is in BooxDay now, with its revision.
 * Text and priority: [NoteTasks].
 */
data class TaskBox(
    val done: Boolean,
    val revision: String,
    /** "", "A", "B" or "C" */
    val priority: String = "",
    /** The task's words as [NoteTasks.normalize] gives them; null for handwriting not read yet. */
    val text: String? = null,
    /** Dec 2026: the day it is due (ISO), null when undated. */
    val due: String? = null,
) {
    /** One line: done, revision, priority, text and due day, tab-separated (the text's line breaks escaped). */
    fun serialize() = listOf(if (done) "1" else "0", revision, priority, text?.let { "=" + escape(it) } ?: "", due.orEmpty())
        .joinToString("\t")

    companion object {
        fun parse(stored: String): TaskBox? {
            // Written before text was kept (9a): "1|<revision>"
            if ('\t' !in stored) {
                if (stored.indexOf('|') != 1) return null
                return done(stored[0])?.let { TaskBox(it, stored.substring(2)) }
            }
            // Four parts before due days were kept (Dec 2026)
            val parts = stored.split('\t', limit = 5)
            if (parts.size !in 4..5) return null
            return done(parts[0].singleOrNull() ?: return null)?.let {
                TaskBox(
                    it, parts[1], parts[2], parts[3].takeIf { t -> t.startsWith("=") }?.let { t -> unescape(t.substring(1)) },
                    parts.getOrNull(4)?.ifEmpty { null }
                )
            }
        }

        private fun done(c: Char) = when (c) { '1' -> true; '0' -> false; else -> null }

        private fun escape(text: String) = text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", " ")

        private fun unescape(text: String) = buildString {
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (c == '\\' && i + 1 < text.length) {
                    append(if (text[i + 1] == 'n') '\n' else text[i + 1])
                    i += 2
                } else {
                    append(c)
                    i++
                }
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
     * The tasks to tick or untick: in [note] their box differs from how BooxDay [written] it, while
     * the task's [current] box (in BooxDay) still is as written. Had the box changed in BooxDay too,
     * both sides moved the same box the same way: nothing to do. So no clock is needed (the task's
     * update time also moves when nothing visible changes, e.g. when its ink is laid out again).
     * Each with the task's current revision, to guard the change.
     */
    fun changedInObsidian(
        note: String,
        written: Map<String, TaskBox>,
        current: Map<String, TaskBox>
    ): Map<String, TaskBox> = buildMap {
        ticksIn(note).forEach { (id, done) ->
            val was = written[id] ?: return@forEach
            val now = current[id] ?: return@forEach  // deleted in BooxDay, or no revision
            if (done != was.done && now.done == was.done) put(id, was.copy(done = done, revision = now.revision))
        }
    }
}
