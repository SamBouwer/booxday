package com.boox.day.vault

private val MEETING_LINE = Regex("""^- (\d{2}:\d{2}) - (\d{2}:\d{2}): (.+)$""")
private val DETAIL_LINE = Regex("""^[\t ]+- """)

/**
 * One meeting in the daily note's Meetings section (Dec 2026, from obsidian-calendar-memo):
 * `- HH:MM - HH:MM: Title`, with the indented bullets under it as [detailLines].
 */
data class MeetingEntry(
    val startTime: String,
    val endTime: String,
    val title: String,
    val detailLines: List<String> = emptyList(),
)

/** True when `HH:MM` is a real time of day (`24:00` and `09:75` are not). */
internal fun isValidClockTime(time: String): Boolean {
    val hour = time.substring(0, 2).toIntOrNull() ?: return false
    val minute = time.substring(3, 5).toIntOrNull() ?: return false
    return hour <= 23 && minute <= 59
}

/** [line] as a meeting line, when both its times are real times. */
private fun meetingLineMatch(line: String): MatchResult? =
    MEETING_LINE.matchEntire(line)?.takeIf {
        isValidClockTime(it.groupValues[1]) && isValidClockTime(it.groupValues[2])
    }

/**
 * The meetings under [heading], or null when the note has no such heading. Reads only that
 * section, never the rest of the note (Dataview blocks and the like).
 */
fun parseMeetingsSection(noteContent: String, heading: String): List<MeetingEntry>? {
    val lines = noteContent.lines()
    val body = SectionHeading.bodyRange(lines, heading) ?: return null

    val entries = mutableListOf<MeetingEntry>()
    var current: MeetingEntry? = null
    for (i in body) {
        val line = lines[i]
        val match = meetingLineMatch(line)
        when {
            match != null -> {
                current?.let(entries::add)
                val (start, end, title) = match.destructured
                current = MeetingEntry(start, end, title)
            }
            current != null && DETAIL_LINE.containsMatchIn(line) ->
                current = current.copy(detailLines = current.detailLines + line)
            // Blank lines and other text between meetings belong to no meeting
        }
    }
    current?.let(entries::add)
    return entries
}

/**
 * Adds [entry] under [heading] in time order, after any meeting that starts at the same time.
 * Every line already there stays as it is. Null when the note has no such heading.
 */
fun insertMeeting(noteContent: String, entry: MeetingEntry, heading: String): String? {
    val lines = noteContent.lines().toMutableList()
    val body = SectionHeading.bodyRange(lines, heading) ?: return null

    // (line index, start time) of each meeting line
    val anchors = body.mapNotNull { i -> meetingLineMatch(lines[i])?.let { i to it.groupValues[1] } }
    val at = when {
        anchors.isEmpty() -> body.first
        else -> {
            val before = anchors.lastOrNull { (_, start) -> start <= entry.startTime }
            if (before == null) anchors.first().first
            // After that meeting's detail bullets: at the next meeting, or the section's last line
            else anchors.getOrNull(anchors.indexOf(before) + 1)?.first
                ?: backOverBlankLines(lines, body.last + 1, before.first + 1)
        }
    }
    lines.add(at, "- ${entry.startTime} - ${entry.endTime}: ${entry.title}")
    return lines.joinToString("\n")
}
