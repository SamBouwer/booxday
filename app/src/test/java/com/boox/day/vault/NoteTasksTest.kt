package com.boox.day.vault

import com.boox.day.vault.NoteTasks.Change
import com.boox.day.vault.NoteTasks.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Task words, priorities and new tasks from the note's Tasks list (Dec 2026, phase 9b). */
class NoteTasksTest {

    private val note = """
        # 📝 Notes
        - [ ] Not BooxDay's part %%booxday-task:zz%%

        <!-- booxday:start -->
        ## Tasks
        - [x] Call Anna %%booxday-task:a%% ✅ 2026-12-21
          - [ ] (B) Book room %%booxday-task:b%%
        - [ ] Plan trip %%booxday-task:c%%
          with the kids
          before Friday
        - [ ] _Handwritten task (not read yet)_ %%booxday-task:d%%
        - [ ] (A) Typed in Obsidian
        - [ ]

        ## Memos
        - [ ] Not a task list
        <!-- booxday:end -->
    """.trimIndent()

    @Test
    fun `reads the Tasks list in BooxDay's part only`() {
        assertEquals(
            listOf(
                Line("a", true, "", "Call Anna"),
                Line("b", false, "B", "Book room"),
                Line("c", false, "", "Plan trip\nwith the kids\nbefore Friday"),
                Line("d", false, "", null),
                Line(null, false, "A", "Typed in Obsidian"),
                Line(null, false, "", null),
            ),
            NoteTasks.lines(note)
        )
    }

    @Test
    fun `no BooxDay part or no Tasks list, no lines`() {
        assertEquals(emptyList<Line>(), NoteTasks.lines("- [ ] a task"))
        assertEquals(emptyList<Line>(), NoteTasks.lines("<!-- booxday:start -->\n## Memos\n- [ ] x\n<!-- booxday:end -->"))
    }

    private val written = mapOf(
        "a" to TaskBox(true, "100/", "", "Call Anna"),
        "b" to TaskBox(false, "100/", "B", "Book room")
    )

    @Test
    fun `words and priority edited in Obsidian only go to the task`() {
        val lines = listOf(Line("a", true, "", "Call Anna and Bob"), Line("b", false, "A", "Book room"))
        // The revisions moved on without a visible change: still only Obsidian's edits
        val current = mapOf("a" to TaskBox(true, "900/", "", "Call Anna"), "b" to TaskBox(false, "900/", "B", "Book room"))
        assertEquals(
            listOf(Change.SetText("a", "Call Anna and Bob"), Change.SetPriority("b", "A")),
            NoteTasks.changes(lines, written, current, noteModifiedMs = 50)
        )
    }

    @Test
    fun `edited on both sides, the newer edit wins`() {
        val lines = listOf(Line("a", true, "", "From Obsidian"))
        val current = mapOf("a" to TaskBox(true, "500/", "", "From BooxDay"))
        assertEquals(listOf(Change.SetText("a", "From Obsidian")), NoteTasks.changes(lines, written, current, noteModifiedMs = 600))
        assertEquals(emptyList<Change>(), NoteTasks.changes(lines, written, current, noteModifiedMs = 400))
    }

    @Test
    fun `the same edit on both sides, or none, changes nothing`() {
        val current = mapOf("a" to TaskBox(true, "500/", "", "Same"))
        assertEquals(emptyList<Change>(), NoteTasks.changes(listOf(Line("a", true, "", "Same")), written, current, 999))
        assertEquals(emptyList<Change>(), NoteTasks.changes(listOf(Line("a", true, "", "Call Anna")), written, current, 999))
    }

    @Test
    fun `a handwritten task not read yet keeps waiting until words are typed for it`() {
        val waiting = mapOf("d" to TaskBox(false, "100/", "", null))
        assertEquals(emptyList<Change>(), NoteTasks.changes(listOf(Line("d", false, "", null)), waiting, waiting, 999))
        assertEquals(
            listOf(Change.SetText("d", "Read it myself")),
            NoteTasks.changes(listOf(Line("d", false, "", "Read it myself")), waiting, waiting, 0)
        )
    }

    @Test
    fun `lines without an id are new tasks, empty ones aren't`() {
        val lines = listOf(Line(null, false, "A", "Typed in Obsidian"), Line(null, true, "", "Already done"), Line(null, false, "", null))
        assertEquals(
            listOf(Change.Add("Typed in Obsidian", false, "A"), Change.Add("Already done", true, "")),
            NoteTasks.changes(lines, emptyMap(), emptyMap(), 0)
        )
    }

    @Test
    fun `a line already made into a task (no id yet) isn't made again`() {
        val lines = listOf(Line("a", true, "", "Call Anna"), Line(null, false, "", "New one"), Line(null, false, "", "New one"))
        val current = mapOf("a" to TaskBox(true, "1/", "", "Call Anna"), "n" to TaskBox(false, "2/", "", "New one"))
        // Two such lines, one task made so far: the second line is still new
        assertEquals(listOf(Change.Add("New one", false, "")), NoteTasks.changes(lines, written, current, 0))
    }

    @Test
    fun `tasks deleted in BooxDay or never written are left alone`() {
        val lines = listOf(Line("a", true, "", "Changed"), Line("x", false, "", "Unknown"))
        assertEquals(emptyList<Change>(), NoteTasks.changes(lines, written, emptyMap(), 999))
    }

    @Test
    fun `the remembered task keeps its words, line breaks included`() {
        val box = TaskBox(false, "1797/abc", "B", "Line one\nback\\slash")
        assertEquals(box, TaskBox.parse(box.serialize()))
        assertEquals(TaskBox(true, "5/", "", null), TaskBox.parse(TaskBox(true, "5/").serialize()))
        assertEquals(TaskBox(false, "1797881769693/"), TaskBox.parse("0|1797881769693/"))  // kept by 9a
        assertNull(NoteTasks.normalize(" \n "))
    }
}
