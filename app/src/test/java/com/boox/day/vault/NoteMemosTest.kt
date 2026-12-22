package com.boox.day.vault

import com.boox.day.vault.NoteMemos.Outcome
import com.boox.day.vault.NoteMemos.Part
import com.boox.day.vault.NoteMemos.READING
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Memo page words corrected in Obsidian (Dec 2026, phase 9c). */
class NoteMemosTest {

    private val heading = "# 📝 Notes"
    private val note = "# 📝 Notes\n- mine\n---\n# Other\n"
    private val bullets = listOf("- ![[attachments/p1.png]]", "- Buy mlik", "- Call Anna", "- Typed box")

    @Test
    fun `only groups edited in Obsidian are read back, without BooxDay's comments`() {
        val written = writeOwnedNotes(writeOwnedNotes(note, "p1", bullets, heading)!!, "p2", listOf("- other"), heading)!!
        assertEquals(emptyMap<String, List<String>>(), editedOwnedGroups(written, heading))

        val edited = written.replace("- Buy mlik", "- Buy milk")
        assertEquals(
            mapOf("p1" to listOf("- ![[attachments/p1.png]]", "- Buy milk", "- Call Anna", "- Typed box")),
            editedOwnedGroups(edited, heading)
        )
    }

    @Test
    fun `the words are the group's lines without the picture`() {
        val group = listOf("- ![[attachments/p1.png|light]] ![[attachments/p1-dark.png|dark]]", "- Buy milk", "\t- and eggs")
        assertEquals(listOf("Buy milk", "and eggs"), NoteMemos.wordsOf(group))
    }

    private val reading = Part(READING, "Buy mlik\nCall Anna")
    private val box = Part("box1", "Dinsday")
    private val parts = listOf(reading, box)

    @Test
    fun `an edited line goes back to the part it came from`() {
        assertEquals(
            Outcome.Take(mapOf("box1" to "Dinsdag")),
            NoteMemos.resolve(listOf("Buy mlik", "Call Anna", "Dinsdag"), parts, parts, currentChangedMs = 900, noteModifiedMs = 100)
        )
        assertEquals(
            Outcome.Take(mapOf(READING to "Buy milk\nCall Anna")),
            NoteMemos.resolve(listOf("Buy milk", "Call Anna", "Dinsday"), parts, parts, 900, 100)
        )
    }

    @Test
    fun `a page of text boxes only is corrected box by box`() {
        val boxes = listOf(Part("b1", "Dinsday"), Part("b2", "Hoi Puter"))
        assertEquals(
            Outcome.Take(mapOf("b1" to "Dinsdag", "b2" to "Hoi Pieter")),
            NoteMemos.resolve(listOf("Dinsdag", "Hoi Pieter"), boxes, boxes, 0, 1)
        )
    }

    @Test
    fun `added lines join the part before them, or the first at the start`() {
        assertEquals(
            Outcome.Take(mapOf(READING to "Buy mlik\nCall Anna\nand Bob")),
            NoteMemos.resolve(listOf("Buy mlik", "Call Anna", "and Bob", "Dinsday"), parts, parts, 0, 1)
        )
        assertEquals(
            Outcome.Take(mapOf(READING to "Today\nBuy mlik\nCall Anna")),
            NoteMemos.resolve(listOf("Today", "Buy mlik", "Call Anna", "Dinsday"), parts, parts, 0, 1)
        )
    }

    @Test
    fun `lines changed across parts in another number can't be placed`() {
        assertEquals(Outcome.Unclear, NoteMemos.resolve(listOf("Buy mlik", "All in one"), parts, parts, 0, 1))
        assertEquals(Outcome.Unclear, NoteMemos.resolve(listOf("A line"), emptyList(), emptyList(), 0, 1))
    }

    @Test
    fun `a part left without words isn't emptied`() {
        assertEquals(Outcome.Take(emptyMap()), NoteMemos.resolve(listOf("Buy mlik", "Call Anna"), parts, parts, 0, 1))
    }

    @Test
    fun `changed on both sides, the newer change wins`() {
        val now = listOf(Part(READING, "Buy mlik\nCall Anna\nand bread"), box)
        val noteWords = listOf("Buy milk", "Call Anna", "Dinsday")
        // The note's edit goes to the part it changed; BooxDay's other changes stay
        assertEquals(Outcome.Take(mapOf(READING to "Buy milk\nCall Anna")), NoteMemos.resolve(noteWords, parts, now, 500, 600))
        assertEquals(Outcome.Overrule, NoteMemos.resolve(noteWords, parts, now, 500, 400))
    }

    @Test
    fun `not known how the group was written (before phase 9c), BooxDay's page is written over`() {
        assertEquals(Outcome.Overrule, NoteMemos.resolve(listOf("Dinsday", "Dinsdag"), null, parts, 0, 999))
    }

    @Test
    fun `same words, nothing to do`() {
        assertNull(NoteMemos.resolve(listOf("Buy mlik", "Call Anna", "Dinsday"), null, parts, 0, 999))
    }

    @Test
    fun `an edited group is written over only when asked`() {
        val edited = writeOwnedNotes(note, "p1", listOf("- a"), heading)!!.replace("- a %%", "- a edited %%")
        assertEquals(edited, writeOwnedNotes(edited, "p1", listOf("- b"), heading))
        val over = writeOwnedNotes(edited, "p1", listOf("- b"), heading, overwrite = true)!!
        assertEquals(listOf("- mine", "- b"), parseNotesSection(over, heading).map { it.substringBefore(" %%") })
        assertEquals(emptyMap<String, List<String>>(), editedOwnedGroups(over, heading))
    }

    @Test
    fun `parts kept on the tablet round-trip`() {
        val kept = listOf(Part(READING, "one\nback\\slash"), Part("b1", "two"))
        assertEquals(kept, NoteMemos.parse(NoteMemos.serialize(kept)))
        assertEquals(emptyList<Part>(), NoteMemos.parse(NoteMemos.serialize(emptyList())))
        assertEquals("one\ntwo", NoteMemos.normalize(" - one\n\n• two "))
    }

    @Test
    fun `the user's own lines in the section, pictures and BooxDay's bullets left out`() {
        val written = writeOwnedNotes("# Memos\n* Note\n- ![[mine.png]]\n\n* Today\n# Tasks\n- [ ] x\n", "p1", listOf("- a"), "Memos")!!
        val own = unownedNoteLines(written, "Memos")
        assertEquals(listOf("* Note", "* Today"), own)
        val left = removeNoteLines(written, own, "Memos")
        assertEquals(listOf("- ![[mine.png]]", "- a"), parseNotesSection(left, "Memos").map { it.substringBefore(" %%") })
    }

    @Test
    fun `BooxDay's own part is never taken for the user's section`() {
        val note = "# Events\n<!-- booxday:start -->\n## Memos\nPage text\n<!-- booxday:end -->\n"
        assertEquals(emptyList<String>(), unownedNoteLines(note, "Memos"))
        assertNull(writeOwnedNotes(note, "p1", listOf("- a"), "Memos"))
    }

    @Test
    fun `a group deleted in Obsidian is found, not in an emptied note`() {
        val note = writeOwnedNotes("# Memos\n", "p1", listOf("- a"), "Memos")!!
        assertEquals(setOf("p2"), deletedOwners(note, setOf("p1", "p2")))
        assertEquals(emptySet<String>(), deletedOwners("", setOf("p1")))
    }

    @Test
    fun `groups under an old heading leave it, and a missing heading is added above BooxDay's part`() {
        val old = writeOwnedNotes("# 📝 Notes\n- mine\n", "p1", listOf("- a"), "📝 Notes")!!
        val withMemos = SectionHeading.withSection((old + "\n<!-- booxday:start -->\n<!-- booxday:end -->").lines(), "## Memos").joinToString("\n")
        assertEquals(listOf("# 📝 Notes", "- mine", "- a", "", "## Memos", "", "<!-- booxday:start -->"), withMemos.lines().take(7).map { it.substringBefore(" %%") })
        assertEquals(listOf("# 📝 Notes", "- mine", "", "## Memos", "", "<!-- booxday:start -->"), withoutOwnedOutside(withMemos, "Memos").lines().take(6))
        assertEquals("a\n\n# Memos\n", SectionHeading.withSection("a\n".lines(), "Memos").joinToString("\n"))
    }
}
