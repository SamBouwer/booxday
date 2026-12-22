package com.boox.day.vault

import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Where pictures of memo pages go in the vault (Dec 2026, from obsidian-calendar-memo):
 * attachments/Diagrams/<week-based year>/W<week>/, so a week's pictures sit together.
 */
object DiagramPaths {

    // Includes `#` and `^`: Obsidian reads them as heading and block links in `![[…]]`
    private val ILLEGAL = Regex("""[\\/:*?"<>|\[\]#^]""")
    private val WHITESPACE = Regex("""\s+""")

    /** [raw] without what a file name or an Obsidian embed can't hold: `1:1 with [[Bob]]` is `1 1 with Bob`. */
    fun sanitize(raw: String): String = raw.replace(ILLEGAL, " ").replace(WHITESPACE, " ").trim()

    /** The folders for [date]'s pictures (ISO weeks, as Periodic Notes counts them). */
    fun folder(date: LocalDate): List<String> = listOf(
        "attachments",
        "Diagrams",
        date.get(WeekFields.ISO.weekBasedYear()).toString(),
        // Locale.ROOT: digits stay 0-9 whatever the tablet's language
        "W%02d".format(Locale.ROOT, date.get(WeekFields.ISO.weekOfWeekBasedYear()))
    )

    /**
     * The picture of the memo page [pageId] on [date]: one file per page, written over when the page
     * changes. The page's id (not its number) keeps the name when pages are moved or deleted, and
     * makes it unique in the vault, which `![[name]]` embeds need.
     */
    fun memoPictureName(date: LocalDate, pageId: String, dark: Boolean = false): String =
        "$date Memo ${sanitize(pageId).take(8)}${if (dark) " dark" else ""}.png"

    /** Dec 2026: a handwritten task's picture, "2026-12-22 Task wS5R35zn.png" (and " dark"). */
    fun taskPictureName(date: LocalDate, taskId: String, dark: Boolean = false): String =
        "$date Task ${sanitize(taskId).take(8)}${if (dark) " dark" else ""}.png"
}
