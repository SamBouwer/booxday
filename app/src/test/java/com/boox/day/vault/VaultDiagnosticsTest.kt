package com.boox.day.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Checking the vault settings against the user's notes (Dec 2026), and what it suggests instead. */
class VaultDiagnosticsTest {

    private val day = LocalDate.of(2026, 12, 21)
    private val settings = VaultSettings(enabled = true, folderTemplate = "Daily/{isoDate}.md", meetingsHeading = "# 👥 Meetings", notesHeading = "# 📝 Notes")

    private fun sample(content: String) = DailyNoteSample(day, content.trimIndent())

    private fun analyze(vararg notes: String, settings: VaultSettings = this.settings, templateFound: Boolean = true) =
        VaultDiagnostics.analyze(notes.map(::sample), settings, daysChecked = 60, templateFound = templateFound)

    @Test
    fun `healthy when the notes have both headings, even empty`() {
        val health = analyze("# 👥 Meetings\n\n# 📝 Notes\n", "# Other")
        assertTrue(health.healthy)
        assertEquals(2, health.notesChecked)
    }

    @Test
    fun `suggests the heading the meetings are under`() {
        val health = analyze(
            """
            # Calendar
            - 09:00 - 09:30: Standup
            # 📝 Notes
            """
        )
        assertEquals(
            listOf(VaultProblem.HeadingNotFound(VaultProblem.Section.MEETINGS, "# 👥 Meetings", "# Calendar")),
            health.problems
        )
        assertTrue(health.headingsSeen.contains("Calendar"))
    }

    @Test
    fun `suggests a notes heading with 'note' in it, never the meetings one`() {
        val health = analyze("# Meeting notes\n- 09:00 - 09:30: Standup\n## My Notes\n- a thought",
            settings = settings.copy(meetingsHeading = "Meeting notes"))
        assertEquals(
            listOf(VaultProblem.HeadingNotFound(VaultProblem.Section.NOTES, "# 📝 Notes", "## My Notes")),
            health.problems
        )
    }

    @Test
    fun `no suggestion when the notes give no clue`() {
        val health = analyze("# Journal\n- just text")
        assertEquals(listOf(null, null), health.problems.map { (it as VaultProblem.HeadingNotFound).recommended })
    }

    @Test
    fun `no notes at the path suggests the path of a dated note found elsewhere`() {
        val health = VaultDiagnostics.analyze(
            emptyList(), settings, daysChecked = 60, templateFound = true,
            datedNote = "10-19 Sam/02 Daily notes/2026-12-21.md" to day
        )
        assertEquals(
            listOf(VaultProblem.NoNotes(60, "10-19 Sam/02 Daily notes/{isoDate}.md", "10-19 Sam/02 Daily notes/2026-12-21.md")),
            health.problems
        )
    }

    @Test
    fun `a missing template is reported with the rest`() {
        val health = analyze("# 👥 Meetings\n# 📝 Notes", settings = settings.copy(templatePath = "Templates/Daily.md"), templateFound = false)
        assertEquals(listOf(VaultProblem.TemplateNotFound("Templates/Daily.md")), health.problems)
        assertTrue(analyze("# 👥 Meetings\n# 📝 Notes", templateFound = false).healthy) // none set: nothing to find
    }

    @Test
    fun `an unusable path says so`() {
        val health = analyze(settings = settings.copy(folderTemplate = "../{isoDate}.md"))
        assertEquals(listOf(VaultProblem.PathUnusable), health.problems)
    }

    @Test
    fun `detectMeetingsHeading ignores impossible times`() {
        assertNull(VaultDiagnostics.detectMeetingsHeading("# Calendar\n- 24:00 - 25:00: Late\n- 09:75 - 10:00: Bad"))
    }

    @Test
    fun `infers note paths from a dated note`() {
        assertEquals(
            "Periodic Notes/Daily Notes/{year}/{monthFolder}/{isoDate}.md",
            VaultDiagnostics.inferTemplate("Periodic Notes/Daily Notes/2026/06 - June/2026-06-23.md", LocalDate.of(2026, 6, 23))
        )
        assertEquals("Daily/{isoDate}.md", VaultDiagnostics.inferTemplate("Daily/2026-06-23.md", LocalDate.of(2026, 6, 23)))
        assertNull(VaultDiagnostics.inferTemplate("Notes/inbox.md", LocalDate.of(2026, 6, 23)))
    }

    @Test
    fun `dates from file names`() {
        assertEquals(LocalDate.of(2026, 6, 23), VaultDiagnostics.dateFromFileName("2026-06-23.md"))
        assertNull(VaultDiagnostics.dateFromFileName("README.md"))
        assertNull(VaultDiagnostics.dateFromFileName("2026-13-40.md"))
    }
}
