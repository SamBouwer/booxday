package com.boox.day.vault

/**
 * The lines under the daily note's Notes [heading] (Dec 2026, from obsidian-calendar-memo), blank
 * lines left out. Empty when the note has no such heading.
 */
fun parseNotesSection(noteContent: String, heading: String): List<String> {
    val lines = noteContent.lines()
    val body = SectionHeading.bodyRange(lines, heading) ?: return emptyList()
    return body.map { lines[it] }.filter { it.isNotBlank() }
}

/**
 * Adds [newLines] (already bullets) at the end of the Notes section, right under its last line.
 * Null when the note has no such heading.
 */
fun appendNoteLines(noteContent: String, newLines: List<String>, heading: String): String? {
    val lines = noteContent.lines().toMutableList()
    val body = SectionHeading.bodyRange(lines, heading) ?: return null
    lines.addAll(backOverBlankLines(lines, body.last + 1, body.first), newLines)
    return lines.joinToString("\n")
}
