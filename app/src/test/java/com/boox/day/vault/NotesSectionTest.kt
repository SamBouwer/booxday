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

/** BooxDay's own bullets in the Notes section (Dec 2026): replaced in place, left alone once the user edits them. */
class OwnedNotesTest {

    private val heading = VaultSettings.DEFAULT_NOTES_HEADING
    private val note = "# 📝 Notes\n- mine\n---\n# Other\n"

    private fun write(content: String, bullets: List<String>, owner: String = "p1") =
        writeOwnedNotes(content, owner, bullets, heading)!!

    @Test
    fun `a new group goes at the section's end, marked with its owner`() {
        val written = write(note, listOf("- a", "- b"))
        val lines = written.lines()
        assertEquals("- mine", lines[1])
        assertEquals("p1" to lines[2].substringAfterLast(' ').removeSuffix("%%"), ownerOf(lines[2]))
        assertEquals("p1" to null, ownerOf(lines[3]))
        assertEquals(listOf("---", "# Other", ""), lines.drop(4))
        assertEquals(setOf("p1"), ownersInNotes(written, heading))
    }

    @Test
    fun `writing again replaces the group in place, keeping the user's bullets around it`() {
        val first = write(note, listOf("- a", "- b"))
        val withMine = first.replace("---", "- after\n---")
        val second = write(withMine, listOf("- a", "- b", "- c"))

        val texts = parseNotesSection(second, heading).map { it.substringBefore(" %%") }
        assertEquals(listOf("- mine", "- a", "- b", "- c", "- after"), texts)
    }

    @Test
    fun `unchanged text leaves the note as it is`() {
        val first = write(note, listOf("- a"))
        assertEquals(first, write(first, listOf("- a")))
    }

    @Test
    fun `a group the user edited is theirs`() {
        val first = write(note, listOf("- a", "- b"))
        val edited = first.replace("- b %%", "- b fixed %%")
        assertEquals(edited, write(edited, listOf("- new text")))
        assertEquals(edited, write(edited, emptyList()))
    }

    @Test
    fun `no bullets removes an unedited group`() {
        assertEquals(note, write(write(note, listOf("- a", "- b")), emptyList()))
        assertEquals(note, write(note, emptyList()))
    }

    @Test
    fun `groups of different owners stay apart`() {
        val two = write(write(note, listOf("- a"), "p1"), listOf("- b"), "p2")
        val updated = write(two, listOf("- a2"), "p1")
        assertEquals(listOf("- mine", "- a2", "- b"), parseNotesSection(updated, heading).map { it.substringBefore(" %%") })
    }

    @Test
    fun `bullets never land inside BooxDay's own part after the section`() {
        val withBlock = "# 📝 Notes\n- mine\n\n<!-- booxday:start -->\n## Tasks\n<!-- booxday:end -->\n"
        val written = write(withBlock, listOf("- a"))
        assertEquals("- mine", written.lines()[1])
        assertEquals("- a", written.lines()[2].substringBefore(" %%"))
        assertEquals("<!-- booxday:start -->", written.lines()[4])
    }
}
