package com.boox.day.vault

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * Filling in a Templater template without Obsidian (Dec 2026): dates and the title are filled in,
 * counted from the note's own day; whatever else Templater would run is left out.
 */
class TemplaterRendererTest {

    // 2026-06-25 is a Thursday.
    private val date = LocalDate.of(2026, 6, 25)

    private fun render(template: String, title: String = "2026-06-25") =
        TemplaterRenderer.render(template, date, title)

    @Test
    fun `tp_date_now with no args uses ISO date`() {
        assertEquals("2026-06-25", render("<% tp.date.now() %>"))
    }

    @Test
    fun `tp_date_now honours an explicit moment format`() {
        assertEquals("2026-06-25", render("""<% tp.date.now("YYYY-MM-DD") %>"""))
    }

    @Test
    fun `tp_date_now renders day name, full month and ordinal day`() {
        assertEquals(
            "Thursday, June 25th 2026",
            render("""<% tp.date.now("dddd, MMMM Do YYYY") %>"""),
        )
    }

    @Test
    fun `tp_date_now applies a day offset`() {
        assertEquals("2026-06-24", render("""<% tp.date.now("YYYY-MM-DD", -1) %>"""))
        assertEquals("2026-06-26", render("""<% tp.date.now("YYYY-MM-DD", 1) %>"""))
    }

    @Test
    fun `tomorrow and yesterday are relative to the note date`() {
        assertEquals("2026-06-26", render("""<% tp.date.tomorrow("YYYY-MM-DD") %>"""))
        assertEquals("2026-06-24", render("""<% tp.date.yesterday("YYYY-MM-DD") %>"""))
    }

    @Test
    fun `tp_file_title resolves to the note title`() {
        assertEquals("# My Note", render("# <% tp.file.title %>", title = "My Note"))
    }

    @Test
    fun `whitespace and trim markers inside the tag are tolerated`() {
        assertEquals("2026-06-25", render("<%   tp.date.now()   %>"))
        assertEquals("2026-06-25", render("<%- tp.date.now() -%>"))
    }

    @Test
    fun `execution blocks produce no output`() {
        assertEquals(
            "before after",
            render("before <%* const x = tp.file.title; %>after"),
        )
    }

    @Test
    fun `unknown expressions are stripped, not left as raw tags`() {
        assertEquals("X Y", render("X <% tp.system.prompt(\"Name?\") %>Y"))
    }

    @Test
    fun `surrounding markdown and multiple tags are preserved`() {
        val template = """
            ---
            date: <% tp.date.now("YYYY-MM-DD") %>
            ---
            # <% tp.file.title %>

            # 👥 Meetings

            # 📝 Notes
            - created <% tp.date.now("MMM D") %>
        """.trimIndent()
        val expected = """
            ---
            date: 2026-06-25
            ---
            # 2026-06-25

            # 👥 Meetings

            # 📝 Notes
            - created Jun 25
        """.trimIndent()
        assertEquals(expected, render(template))
    }

    @Test
    fun `moment literal sections in brackets are emitted verbatim`() {
        assertEquals("Week 26 of 2026", render("""<% tp.date.now("[Week] WW [of] YYYY") %>"""))
    }
}

/** A new daily note from the template (Dec 2026): filled in, and always with the two sections. */
class NewNoteTest {

    private val day = LocalDate.of(2026, 12, 21)
    private val settings = VaultSettings(folderTemplate = "Daily/{isoDate}.md", meetingsHeading = "# 👥 Meetings", notesHeading = "# 📝 Notes")

    @Test
    fun `a template without the headings gets them at the end`() {
        // The user's own template: front matter only
        assertEquals(
            "---\nNote processed: false\n---\n\n# 👥 Meetings\n\n# 📝 Notes\n\n# Tasks\n",
            settings.newNote(day, "---\nNote processed: false\n---\n")
        )
    }

    @Test
    fun `a template with the headings is only filled in`() {
        val template = "# <% tp.file.title %>\n## meetings\n# 📝 Notes\n- made <% tp.date.now(\"D MMM\") %>\n"
        assertEquals(
            "# 2026-12-21\n## meetings\n# 📝 Notes\n- made 21 Dec\n\n# Tasks\n",
            settings.copy(meetingsHeading = "Meetings").newNote(day, template)
        )
    }

    @Test
    fun `only the missing heading is added`() {
        assertEquals("# 👥 Meetings\n\n# 📝 Notes\n\n# Tasks\n", settings.newNote(day, "# 👥 Meetings\n"))
    }

    @Test
    fun `no template, or one that fills in to nothing, gives the headings`() {
        assertEquals(settings.defaultNoteScaffold(), settings.newNote(day, null))
        assertEquals(settings.defaultNoteScaffold(), settings.newNote(day, "<% tp.system.prompt(\"x\") %>\n"))
    }
}
