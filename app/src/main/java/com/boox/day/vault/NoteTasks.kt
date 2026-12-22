package com.boox.day.vault

/**
 * The task list of a daily note (its own section, or BooxDay's part), read back (Dec 2026, phase 9b): text and
 * priority edited in Obsidian go to the task, and a line typed there without BooxDay's id becomes a
 * new task. Ticks: [TaskTicks]. A task line deleted in Obsidian deletes the task ([deleted], decided
 * 2026-12-22; 2026-12-21 it was brought back).
 */
object NoteTasks {
    private const val START = "<!-- booxday:start -->"
    private const val END = "<!-- booxday:end -->"
    /** What BooxDay writes for a handwritten task not read yet (DailyNoteMarkdown) */
    private const val NOT_READ = "_Handwritten task (not read yet)_"

    private val ITEM = Regex("""^(\s*)[-*+]\s+\[(.)](?:\s+(.*))?$""")
    private val MARK = Regex("""%%booxday-task:([^%\s]+)%%""")
    private val PRIORITY = Regex("""^\(([ABC])\)\s+""")
    /** The Tasks plugin's due date */
    private val DUE = Regex("""📅\s*(\d{4}-\d{2}-\d{2})""")
    /** A picture of the task's handwriting (Dec 2026), not part of its words */
    private val EMBED = Regex("""!\[\[[^\]]*]]""")

    /** A task line in the note: its id (null for one typed in Obsidian), box, priority and words. */
    data class Line(val id: String?, val done: Boolean?, val priority: String, val text: String?, val due: String? = null)

    sealed interface Change {
        data class SetText(val id: String, val text: String) : Change
        data class SetPriority(val id: String, val priority: String) : Change
        data class SetDue(val id: String, val due: String?) : Change
        data class Add(val text: String, val done: Boolean, val priority: String, val due: String? = null) : Change
    }

    /** Words as compared and kept: each line trimmed, blank lines left out; null when none. */
    fun normalize(text: String?): String? =
        text?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }?.joinToString("\n")?.ifEmpty { null }

    /**
     * The task lines of the note's task list: the user's own section with [heading] when the note
     * has one (Dec 2026), else the list in BooxDay's part. With the lines BooxDay indents under a
     * task (the rest of its words). Empty when the note has no such list.
     */
    fun lines(note: String, heading: String = VaultSettings.DEFAULT_TASKS_HEADING): List<Line> =
        listLines(note, heading).orEmpty()

    /** [lines], or null when the note has no task list at all (not even an empty one). */
    private fun listLines(note: String, heading: String): List<Line>? {
        val all = note.lines()
        return linesIn(all, SectionHeading.bodyRange(all, heading) ?: blockRange(all, heading) ?: return null)
    }

    private fun linesIn(all: List<String>, range: IntRange): List<Line> {
        val found = mutableListOf<Line>()
        val more = mutableListOf<String>()
        var current: Line? = null
        fun finish() {
            current?.let { line ->
                found += if (more.isEmpty()) line
                else line.copy(text = normalize(listOfNotNull(line.text).plus(more).joinToString("\n")))
            }
            current = null
            more.clear()
        }
        for (i in range) {
            val line = all[i]
            val item = ITEM.find(line)
            when {
                item != null -> {
                    finish()
                    current = parseItem(item.groupValues[2], item.groupValues[3])
                }
                line.isNotBlank() && line.first().isWhitespace() && current != null -> more += line.trim()
                else -> finish()
            }
        }
        finish()
        return found
    }

    /** The task list in BooxDay's part of [all], under [heading] or "## Tasks". */
    private fun blockRange(all: List<String>, heading: String): IntRange? {
        val start = all.indexOfFirst { it.trim() == START }
        if (start < 0) return null
        val end = all.withIndex().indexOfFirst { (i, line) -> i > start && line.trim() == END }.takeIf { it >= 0 } ?: all.size
        // "## Tasks" before the heading could be chosen (Dec 2026)
        val list = (start + 1 until end).firstOrNull {
            SectionHeading.matches(all[it], heading) || all[it].trim().equals("## Tasks", ignoreCase = true)
        } ?: return null
        val stop = (list + 1 until end).firstOrNull { all[it].startsWith("#") } ?: end
        return list + 1 until stop
    }

    /**
     * [taskLines] (as [com.boox.day.export.DailyNoteMarkdown.taskLines] writes them) as the task list
     * of the user's section with [heading] (Dec 2026): in place of the task items there (each one the
     * user typed has become a BooxDay task by then, [changes]), or at the section's end. The section's
     * other lines stay. Null when the note has no such section.
     */
    fun writeTaskSection(note: String, heading: String, taskLines: List<String>): String? {
        val lines = note.lines().toMutableList()
        val body = SectionHeading.bodyRange(lines, heading) ?: return null
        val items = mutableListOf<Int>()
        var inItem = false
        for (i in body) {
            val line = lines[i]
            inItem = when {
                ITEM.matches(line) -> true
                inItem && line.isNotBlank() && line.first().isWhitespace() -> true
                else -> false
            }
            if (inItem) items += i
        }
        if (items.map { lines[it] } == taskLines) return note
        val at = items.firstOrNull() ?: backOverBlankLines(lines, body.last + 1, body.first)
        items.asReversed().forEach { lines.removeAt(it) }
        lines.addAll(at, taskLines)
        return lines.joinToString("\n")
    }

    private fun parseItem(box: String, rest: String): Line {
        val mark = MARK.find(rest)
        // Words before BooxDay's id; what follows it (Tasks' "✅ 2026-12-21") isn't the task's, but its due date is
        val due = DUE.find(rest)?.groupValues?.get(1)
        var words = (if (mark != null) rest.substring(0, mark.range.first) else rest)
            .replace(DUE, "").replace(EMBED, "").trim()
        val priority = PRIORITY.find(words)?.let { match ->
            words = words.substring(match.range.last + 1)
            match.groupValues[1]
        }.orEmpty()
        val done = when (box) { "x", "X" -> true; " " -> false; else -> null }
        return Line(mark?.groupValues?.get(1), done, priority, normalize(words.takeUnless { it.trim() == NOT_READ }), due)
    }

    /**
     * What to change in BooxDay for the note's [lines]: words and priority edited in Obsidian (the
     * note's differs from how BooxDay [written] it), and lines without an id (new tasks, once). When the
     * task changed in BooxDay too ([current] differs from written as well), the newer change wins
     * (decided 2026-12-21): the note's, saved at [noteModifiedMs], when it is newer than the task's
     * last change. That time also moves when nothing visible changed, so it is only asked then.
     */
    fun changes(
        lines: List<Line>,
        written: Map<String, TaskBox>,
        current: Map<String, TaskBox>,
        noteModifiedMs: Long
    ): List<Change> = buildList {
        // A task BooxDay made from a line has no id in the note until the next write: a task with the
        // same words that the note doesn't list by id is that one, not a reason to make another
        val listed = lines.mapNotNull { it.id }.toSet()
        val unlisted = current.filterKeys { it !in listed }.values.mapNotNull { it.text }.toMutableList()
        for (line in lines) {
            if (line.id == null) {
                val text = line.text ?: continue
                if (!unlisted.remove(text)) add(Change.Add(text, line.done == true, line.priority, line.due))
                continue
            }
            val was = written[line.id] ?: continue
            val now = current[line.id] ?: continue  // deleted in BooxDay
            fun noteWins(noteValue: Any?, writtenValue: Any?, nowValue: Any?) =
                noteValue != writtenValue && noteValue != nowValue &&
                    (nowValue == writtenValue || noteModifiedMs > changedAtMs(now.revision))
            if (line.text != null && noteWins(line.text, was.text, now.text)) add(Change.SetText(line.id, line.text))
            if (noteWins(line.priority, was.priority, now.priority)) add(Change.SetPriority(line.id, line.priority))
            if (noteWins(line.due, was.due, now.due)) add(Change.SetDue(line.id, line.due))
        }
    }

    /**
     * The tasks whose line was deleted in Obsidian (Dec 2026, decided 2026-12-22): written to the
     * note, no longer a task line of its list (deleted, or its syntax broken), and not changed in
     * BooxDay since (or before the note was saved, at [noteModifiedMs]). None for a note emptied
     * completely, or without a task list at all: that may be a sync gone wrong, or a renamed heading.
     */
    fun deleted(
        note: String,
        heading: String,
        written: Map<String, TaskBox>,
        current: Map<String, TaskBox>,
        noteModifiedMs: Long
    ): Set<String> {
        val inNote = listedIds(note, heading) ?: return emptySet()
        return written.keys.filterTo(LinkedHashSet()) { id ->
            val was = written.getValue(id)
            val now = current[id] ?: return@filterTo false  // gone in BooxDay too
            id !in inNote && (sameShown(now, was) || noteModifiedMs > changedAtMs(now.revision))
        }
    }

    /**
     * The ids of the task lines in [note]'s task lists (its own section, and BooxDay's part, as when the
     * section was just added); null when it has neither (or the note is empty).
     */
    fun listedIds(note: String, heading: String): Set<String>? {
        if (note.isBlank()) return null
        val all = note.lines()
        val ranges = listOfNotNull(SectionHeading.bodyRange(all, heading), blockRange(all, heading))
        if (ranges.isEmpty()) return null
        return ranges.flatMap { linesIn(all, it) }.mapNotNullTo(HashSet()) { it.id }
    }

    /** Box, priority and words alike (the revision moves without a visible change). */
    private fun sameShown(a: TaskBox, b: TaskBox) = a.done == b.done && a.priority == b.priority && a.text == b.text && a.due == b.due

    /** When the task last changed: its revision is "<updatedAt ms>/<sync id>". */
    internal fun changedAtMs(revision: String): Long = revision.substringBefore('/').toLongOrNull() ?: Long.MAX_VALUE
}
