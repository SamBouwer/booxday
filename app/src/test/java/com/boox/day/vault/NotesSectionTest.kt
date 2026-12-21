package com.boox.day.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Reading and adding bullets in the daily note's Notes section (Dec 2026). */
class NotesSectionTest {

    private val heading = VaultSettings.DEFAULT_NOTES_HEADING

    @Test
    fun `appends under the heading, after the bullets already there`() {
        assertEquals(
            "# 📝 Notes\n- existing\n- new\n---\n# 👥 Meetings",
            appendNoteLines("# 📝 Notes\n- existing\n---\n# 👥 Meetings", listOf("- new"), heading)
        )
    }

    @Test
    fun `appends to an empty section`() {
        assertEquals("# 📝 Notes\n- new\n---", appendNoteLines("# 📝 Notes\n---", listOf("- new"), heading))
    }

    @Test
    fun `appending keeps the final newline and the blank lines before the next section`() {
        assertEquals("# 📝 Notes\n- a\n- b\n", appendNoteLines("# 📝 Notes\n- a\n", listOf("- b"), heading))
        assertEquals(
            "# 📝 Notes\n- a\n- b\n\n\n---\n# 👥 Meetings\n",
            appendNoteLines("# 📝 Notes\n- a\n\n\n---\n# 👥 Meetings\n", listOf("- b"), heading)
        )
    }

    @Test
    fun `a custom heading is found whatever its level and case`() {
        val appended = appendNoteLines("# Meetings\n---\n## journal", listOf("- scratch"), "Journal")!!
        assertEquals(listOf("- scratch"), parseNotesSection(appended, "# journal"))
    }

    @Test
    fun `reads the section's lines without blanks, up to the next section or the end`() {
        assertEquals(listOf("- first", "- second"),
            parseNotesSection("# 📝 Notes\n- first\n\n- second\n---\n# 👥 Meetings\n- x", heading))
        assertEquals(listOf("- only"), parseNotesSection("# 📝 Notes\n- only", heading))
    }

    @Test
    fun `no heading reads nothing and appends nothing`() {
        assertEquals(emptyList<String>(), parseNotesSection("# 👥 Meetings\n- x", heading))
        assertNull(appendNoteLines("# 👥 Meetings\n---", listOf("- new"), heading))
    }
}
