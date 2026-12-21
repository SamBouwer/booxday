package com.boox.day.vault

import java.time.LocalDate

/** A daily note found in the vault, with its text, for [VaultDiagnostics]. */
data class DailyNoteSample(val date: LocalDate, val content: String)

/** Something in the vault settings that keeps BooxDay from writing where the user expects (Dec 2026). */
sealed interface VaultProblem {
    enum class Section { MEETINGS, NOTES }

    /** The note path can't be used at all (it isn't a .md file inside the vault). */
    object PathUnusable : VaultProblem

    /**
     * No daily note at the note path for [daysChecked] days: the path is probably wrong. When a
     * date-named note was found elsewhere in the vault, [recommendedTemplate] is a path that finds it.
     */
    data class NoNotes(val daysChecked: Int, val recommendedTemplate: String?, val example: String?) : VaultProblem

    /**
     * The notes are there, but none has the [section]'s heading, so BooxDay's events or memo pages
     * go to its own part of the note instead. [recommended]: the heading the notes seem to use.
     */
    data class HeadingNotFound(val section: Section, val configured: String, val recommended: String?) : VaultProblem

    /** The Templater template isn't in the vault, so new notes get only the two headings. */
    data class TemplateNotFound(val path: String) : VaultProblem
}

/** What a check of the vault found (Dec 2026): [notesChecked] recent notes, and the problems. */
data class VaultHealth(val notesChecked: Int, val problems: List<VaultProblem>, val headingsSeen: List<String> = emptyList()) {
    val healthy: Boolean get() = problems.isEmpty()
}

/**
 * Checking the vault settings against the user's own notes (Dec 2026, from obsidian-calendar-memo):
 * is there a note at the path, do the notes have the headings, is the template there; and when
 * not, what would work instead. Pure, for tests; [VaultScanner] reads the vault.
 */
object VaultDiagnostics {

    private val MEETING_LINE = Regex("""^- (\d{2}:\d{2}) - (\d{2}:\d{2}): .+$""")
    private val DATED_FILE = Regex("""(\d{4})-(\d{2})-(\d{2})\.md$""")

    /**
     * @param samples the recent notes found at the note path
     * @param templateFound whether the template file is there (ignored when none is set)
     * @param datedNote a date-named note found elsewhere in the vault (path, its date), looked for when there are no [samples]
     */
    fun analyze(
        samples: List<DailyNoteSample>,
        settings: VaultSettings,
        daysChecked: Int,
        templateFound: Boolean,
        datedNote: Pair<String, LocalDate>? = null,
    ): VaultHealth {
        val problems = mutableListOf<VaultProblem>()
        if (settings.templateFile() != null && !templateFound) problems += VaultProblem.TemplateNotFound(settings.templatePath.trim())
        if (settings.notePath(LocalDate.now()) == null) return VaultHealth(0, listOf(VaultProblem.PathUnusable) + problems)

        if (samples.isEmpty()) {
            problems.add(0, VaultProblem.NoNotes(
                daysChecked,
                recommendedTemplate = datedNote?.let { (path, date) -> inferTemplate(path, date) },
                example = datedNote?.first
            ))
            return VaultHealth(0, problems)
        }

        fun hasSection(heading: String) = samples.any { SectionHeading.bodyRange(it.content.lines(), heading) != null }
        if (!hasSection(settings.meetingsHeading)) {
            val found = samples.firstNotNullOfOrNull { detectMeetingsHeading(it.content) }
            problems += VaultProblem.HeadingNotFound(
                VaultProblem.Section.MEETINGS, settings.meetingsHeading,
                found?.takeIf { !SectionHeading.matches(it, settings.meetingsHeading) }
            )
        }
        if (!hasSection(settings.notesHeading)) {
            val found = samples.firstNotNullOfOrNull { detectNotesHeading(it.content, besides = settings.meetingsHeading) }
            problems += VaultProblem.HeadingNotFound(
                VaultProblem.Section.NOTES, settings.notesHeading,
                found?.takeIf { !SectionHeading.matches(it, settings.notesHeading) }
            )
        }
        val headingsSeen = samples.flatMap { it.content.lines() }.mapNotNull { SectionHeading.headingText(it) }.distinct()
        return VaultHealth(samples.size, problems, headingsSeen)
    }

    /** The heading above the first `- HH:MM - HH:MM: ` line in [content]: where the user's meetings are. */
    fun detectMeetingsHeading(content: String): String? {
        val lines = content.lines()
        val firstMeeting = lines.indexOfFirst { line ->
            MEETING_LINE.matchEntire(line)?.let { isValidClockTime(it.groupValues[1]) && isValidClockTime(it.groupValues[2]) } == true
        }
        if (firstMeeting == -1) return null
        return (firstMeeting - 1 downTo 0).map { lines[it] }.firstOrNull { SectionHeading.headingText(it) != null }?.trim()
    }

    /**
     * The first heading with "note" in it (not the Meetings heading [besides]), or null. Careful on
     * purpose: memo pages should not go under some other list of the user's.
     */
    fun detectNotesHeading(content: String, besides: String = ""): String? =
        content.lines().firstOrNull {
            val text = SectionHeading.headingText(it)
            text != null && text.contains("note", ignoreCase = true) && !SectionHeading.matches(it, besides)
        }?.trim()

    /**
     * A note path that finds the note at [relPath] (in the vault) for [date] and the other days like
     * it: its date parts become {year}, {monthFolder} and {isoDate}. Null when the file name has no
     * date (every day would be the same file).
     */
    fun inferTemplate(relPath: String, date: LocalDate): String? {
        val normalized = relPath.replace('\\', '/').trimStart('/')
        if (!DATED_FILE.containsMatchIn(normalized)) return null
        val template = normalized
            // isoDate first: it holds the year, which is replaced on its own after
            .replace(date.toString(), "{isoDate}")
            .replace(VaultSettings.monthFolderFor(date), "{monthFolder}")
            .replace(date.year.toString(), "{year}")
        return template.takeIf { it.contains("{isoDate}") }
    }

    /** The date in a daily note's file name ("2026-12-21.md"), or null. */
    fun dateFromFileName(fileName: String): LocalDate? {
        val m = DATED_FILE.find(fileName) ?: return null
        return runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
    }
}
