package com.boox.day.export

import com.boox.day.today.DayDigest
import com.boox.day.today.DigestEvent
import com.boox.day.today.DigestMemoPage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/**
 * The Markdown daily note (Oct 2026, idea from CrossInk's "My Clippings.txt"): one file per day
 * with the schedule, the tasks and the text of the memo pages, for Obsidian and other notes apps.
 *
 * BooxDay's part sits between [START] and [END]. Writing the note again replaces only that part,
 * so whatever the user added around it in their notes app stays. Front matter (date, source) is
 * written once, when the file is new.
 */
object DailyNoteMarkdown {
    const val START = "<!-- booxday:start -->"
    const val END = "<!-- booxday:end -->"

    fun fileName(digest: DayDigest): String = "${digest.date}.md"

    /** The note's front matter, for a new file. */
    fun frontMatter(digest: DayDigest): String = "---\ndate: ${digest.date}\nsource: BooxDay\n---\n"

    /**
     * BooxDay's part of the note, markers included. [memoWaitReason]: why handwriting is not read
     * yet, if reading is waiting (e.g. "no internet (Wi-Fi is off)", `IndexingStatus`).
     * [pageImages]: page number (from 1) to the page's picture, from an export ([imagesIn] keeps them
     * when the note is written again). A page with its picture needs no "not read yet" line.
     *
     * [inVault] (Dec 2026): the part sits in the user's own Obsidian daily note, which shows the date
     * already, so it has no title and leaves out empty lists. The pages in [pagesInNotes] are in the
     * note's Notes section instead ([com.boox.day.vault]), and are left out here (keeping the numbers).
     * The task list is headed [tasksHeading], and left out when [tasksInSection] (the note's own
     * section has the tasks).
     */
    fun block(
        digest: DayDigest,
        use24Hour: Boolean,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
        memoWaitReason: String? = null,
        pageImages: Map<Int, String> = emptyMap(),
        inVault: Boolean = false,
        pagesInNotes: Set<String> = emptySet(),
        tasksHeading: String = "Tasks",
        tasksInSection: Boolean = false
    ): String =
        buildString {
            appendLine(START)
            val date = digest.date
            if (!inVault) {
                appendLine("# ${date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)}, ${date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))}")
                appendLine()
            }

            if (!inVault || digest.events.isNotEmpty()) {
                appendLine("## Schedule")
                if (digest.events.isEmpty()) appendLine("No events.")
                digest.events.forEach { event ->
                    // Places can be several lines (Google sends postal addresses that way)
                    val place = event.location?.let { oneLine(it) }?.takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty()
                    appendLine("- ${whenText(event, use24Hour, zone, locale)}: ${oneLine(event.title)}$place")
                    event.booxNoteTitles.forEach { appendLine("  - BOOX Note: ${oneLine(it)}") }
                }
                appendLine()
            }

            if (!tasksInSection) {
                if (!inVault || digest.tasks.isNotEmpty()) appendLine("## ${tasksHeading.trimStart('#').trim()}")
                if (digest.tasks.isEmpty() && !inVault) appendLine("No tasks.")
                taskLines(digest, inVault).forEach(::appendLine)
            }

            val pages = shownPages(digest)
            val listed = pages.withIndex().filter { it.value.pageId !in pagesInNotes }
            if (listed.isNotEmpty()) {
                appendLine()
                appendLine("## Memos")
                listed.forEach { (i, page) ->
                    if (pages.size > 1) {
                        appendLine()
                        appendLine("### Page ${i + 1}")
                    }
                    val image = pageImages[i + 1]
                    if (image != null) {
                        appendLine()
                        appendLine("![Page ${i + 1}]($image)")
                    }
                    val text = page.text?.trim()
                    when {
                        text != null -> {
                            appendLine()
                            appendLine(text)
                        }
                        page.hasInk && image == null -> {
                            appendLine()
                            appendLine(
                                if (memoWaitReason != null) "_Handwriting not read yet: ${memoWaitReason}._"
                                else "_Handwriting not read yet._"
                            )
                        }
                    }
                    page.textBoxes.forEach { box ->
                        appendLine()
                        box.trim().lines().forEach { appendLine("> $it") }
                    }
                }
            }
            appendLine()
            append(END)
        }

    /**
     * [digest]'s tasks as list items. [inVault] (Dec 2026): each with its hidden id (so a box ticked in
     * Obsidian goes back, [com.boox.day.vault.TaskTicks]) and its due day as the Tasks plugin writes it
     * (`📅 2026-12-23`, after the id), and the picture of its handwriting ([pictures], task id to picture)
     * before its words.
     */
    fun taskLines(
        digest: DayDigest,
        inVault: Boolean,
        pictures: Map<String, com.boox.day.vault.PagePicture> = emptyMap()
    ): List<String> = buildList {
        digest.tasks.forEach { task ->
            val indent = if (task.isSubtask) "  " else ""
            val box = if (task.completed) "[x]" else "[ ]"
            val priority = if (task.priority.isNotEmpty()) "(${task.priority}) " else ""
            val lines = (task.fullText ?: task.title)?.lines()?.map { it.trimEnd() }?.filter { it.isNotBlank() }
            val picture = pictures[task.id]?.let { "${it.embed()} " }.orEmpty()
            val mark = if (inVault) " ${com.boox.day.vault.TaskTicks.mark(task.id)}" else ""
            val due = if (inVault) task.dueDay?.let { " 📅 $it" }.orEmpty() else ""
            when {
                !lines.isNullOrEmpty() -> {
                    add("$indent- $box $priority$picture${lines.first()}$mark$due")
                    lines.drop(1).forEach { add("$indent  $it") }
                }
                picture.isNotEmpty() -> add("$indent- $box $priority${picture.trimEnd()}$mark$due")
                else -> add("$indent- $box ${priority}_Handwritten task (not read yet)_$mark$due")
            }
        }
    }

    /** The memo pages a note lists; [block] numbers them in this order. */
    fun shownPages(digest: DayDigest): List<DigestMemoPage> =
        digest.memoPages.filter { it.text != null || it.textBoxes.isNotEmpty() || it.hasInk || it.hasPicture }

    /** The page pictures [note] links to, by page number, so writing it again keeps them. */
    fun imagesIn(note: String?): Map<Int, String> {
        if (note == null) return emptyMap()
        return PAGE_IMAGE.findAll(note).associate { it.groupValues[1].toInt() to it.groupValues[2] }
    }

    private val PAGE_IMAGE = Regex("""!\[Page (\d+)]\((attachments/[^)]+)\)""")

    /**
     * The file's new content: [block] in place of the old BooxDay part, or added at the end of a
     * file that has none, or a new file with front matter.
     */
    fun merge(note: String?, block: String, frontMatter: String): String {
        if (note.isNullOrBlank()) return frontMatter + "\n" + block + "\n"
        val existing = withoutStrayMarkers(note)
        val start = existing.indexOf(START)
        val end = if (start >= 0) existing.indexOf(END, start) else -1
        if (start >= 0 && end > start) {
            return existing.substring(0, start) + block + existing.substring(end + END.length)
        }
        return existing.trimEnd() + "\n\n" + block + "\n"
    }

    /** True when [block] holds nothing but its markers (Dec 2026: a vault note then needs no BooxDay part). */
    fun isEmpty(block: String): Boolean =
        block.replace(START, "").replace(END, "").isBlank()

    /** [note] without BooxDay's part (Dec 2026), and without the blank lines it leaves. */
    fun withoutBlock(withStray: String): String {
        val note = withoutStrayMarkers(withStray)
        val start = note.indexOf(START)
        val end = if (start >= 0) note.indexOf(END, start) else -1
        if (start < 0 || end < 0) return note
        val before = note.substring(0, start).trimEnd()
        val after = note.substring(end + END.length).trimStart('\n', '\r')
        return if (after.isBlank()) "$before\n" else "$before\n\n$after"
    }

    /**
     * [note] with one BooxDay part at most (Dec 2026): marker lines besides the first start and the
     * first end after it (left by a sync merging two versions) are taken out, the lines between kept.
     */
    internal fun withoutStrayMarkers(note: String): String {
        val lines = note.lines()
        val start = lines.indexOfFirst { it.trim() == START }
        val end = if (start >= 0) (start + 1 until lines.size).firstOrNull { lines[it].trim() == END } ?: -1 else -1
        val stray = lines.indices.filter { i ->
            (lines[i].trim() == START || lines[i].trim() == END) && !(end >= 0 && (i == start || i == end))
        }
        if (stray.isEmpty()) return note
        return lines.filterIndexed { i, _ -> i !in stray }.joinToString("\n")
    }

    private fun whenText(event: DigestEvent, use24Hour: Boolean, zone: ZoneId, locale: Locale): String {
        if (event.allDay) return "All day"
        val time = DateTimeFormatter.ofPattern(if (use24Hour) "H:mm" else "h:mm a", locale)
        val start = Instant.ofEpochMilli(event.startMs).atZone(zone).format(time)
        val end = event.endMs?.takeIf { it > event.startMs }?.let { Instant.ofEpochMilli(it).atZone(zone).format(time) }
        return if (end != null) "$start–$end" else start
    }

    private fun oneLine(text: String) = text.replace(Regex("\\s*\\n\\s*"), " ").trim()
}
