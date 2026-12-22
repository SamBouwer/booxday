package com.boox.day.vault

import com.boox.day.export.DailyNoteMarkdown

/**
 * Finding a section of the user's daily note by its heading (Dec 2026, from obsidian-calendar-memo).
 * People write headings differently, so the match ignores what doesn't change the meaning:
 * - the number of `#` (`#`, `##`, `###` all match)
 * - spaces around the text
 * - upper and lower case
 *
 * The words themselves (and any emoji) must match: a configured `Meetings` does not find
 * `# 👥 Meetings`. That keeps the match predictable instead of guessing.
 */
object SectionHeading {

    /** Without the `#` and the spaces, in lower case: the part that is compared. */
    fun normalize(raw: String): String =
        raw.trim().trimStart('#').trim().lowercase()

    /**
     * The text of [line] when it is a Markdown heading (`#`s, a space, text), else null.
     * `#tag` (no space after the `#`) is a tag, not a heading.
     */
    fun headingText(line: String): String? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("#")) return null
        val afterHashes = trimmed.trimStart('#')
        if (afterHashes.isEmpty() || !afterHashes.first().isWhitespace()) return null
        return afterHashes.trim()
    }

    /** True when [line] is the heading the user set as [configured]. */
    fun matches(line: String, configured: String): Boolean {
        val target = normalize(configured)
        if (target.isEmpty()) return false
        val text = headingText(line) ?: return false
        return text.lowercase() == target
    }

    /**
     * True when [line] ends a section: any heading, a `---` rule, or the start or end of BooxDay's own
     * part of the note (so lines added at the end of a section never land inside that part).
     */
    fun isSectionBoundary(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed == "---" || trimmed == DailyNoteMarkdown.START || trimmed == DailyNoteMarkdown.END ||
            headingText(line) != null
    }

    /**
     * The lines under [heading] in [lines], as `[start, end)`: from the line after the heading to
     * the next heading or `---`. Null when the note has no such heading. Headings in BooxDay's own
     * part are not the user's sections (Dec 2026: it has "## Tasks" and "## Memos" too).
     */
    fun bodyRange(lines: List<String>, heading: String): IntRange? {
        var inBlock = false
        val headingIndex = lines.indexOfFirst { line ->
            when (line.trim()) {
                DailyNoteMarkdown.START -> inBlock = true
                DailyNoteMarkdown.END -> inBlock = false
            }
            !inBlock && matches(line, heading)
        }
        if (headingIndex == -1) return null
        val end = (headingIndex + 1 until lines.size).firstOrNull { isSectionBoundary(lines[it]) } ?: lines.size
        return headingIndex + 1 until end
    }

    /**
     * [lines] with a section for [heading] (Dec 2026): as they are when the note has it, else with the
     * heading added above BooxDay's own part (or at the end when there is none), after a blank line.
     */
    fun withSection(lines: List<String>, heading: String): List<String> {
        if (bodyRange(lines, heading) != null) return lines
        val block = lines.indexOfFirst { it.trim() == DailyNoteMarkdown.START }
        val at = backOverBlankLines(lines, if (block >= 0) block else lines.size, 0)
        // A blank line before the heading, and between it and BooxDay's part (when there isn't one yet)
        val added = (if (at > 0) listOf("") else emptyList()) + asHeading(heading) +
            (if (block >= 0 && lines[at].isNotBlank()) listOf("") else emptyList())
        return lines.subList(0, at) + added + lines.subList(at, lines.size)
    }

    /** [title] as a Markdown heading, for writing it: `Meetings` becomes `# Meetings`. */
    fun asHeading(title: String): String =
        if (title.trimStart().startsWith("#")) title.trim() else "# ${title.trim()}"
}

/**
 * Moves [index] back over blank lines (and the empty last line a final "\n" gives), no further
 * than [floor], so lines added at the end of a section go right under its last line.
 */
internal fun backOverBlankLines(lines: List<String>, index: Int, floor: Int): Int {
    var i = index
    while (i > floor && lines[i - 1].isBlank()) i--
    return i
}
