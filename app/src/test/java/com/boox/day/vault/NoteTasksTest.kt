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

    private val withSection = """
        # Events
        # Tasks
        Some text of mine
        - [ ] Old one %%booxday-task:a%%
          more words
        - [x] Typed in Obsidian
        # Memos
        <!-- booxday:start -->
        ## Tasks
        - [ ] In the block %%booxday-task:z%%
        <!-- booxday:end -->
    """.trimIndent()

    @Test
    fun `the note's own Tasks section comes before the list in BooxDay's part`() {
        assertEquals(
            listOf(Line("a", false, "", "Old one\nmore words"), Line(null, true, "", "Typed in Obsidian")),
            NoteTasks.lines(withSection, "Tasks")
        )
        // Without the section: the list in BooxDay's part, under the chosen heading or "Tasks"
        assertEquals(listOf(Line("z", false, "", "In the block")), NoteTasks.lines(withSection, "To do"))
    }

    @Test
    fun `tasks are written in place of the section's task items, the rest stays`() {
        val written = NoteTasks.writeTaskSection(withSection, "# Tasks", listOf("- [ ] Old one %%booxday-task:a%%", "- [x] Typed in Obsidian %%booxday-task:n%%"))!!
        assertEquals(
            "# Events\n# Tasks\nSome text of mine\n- [ ] Old one %%booxday-task:a%%\n- [x] Typed in Obsidian %%booxday-task:n%%\n# Memos",
            written.substringBefore("\n<!--")
        )
        assertEquals(written, NoteTasks.writeTaskSection(written, "# Tasks", listOf("- [ ] Old one %%booxday-task:a%%", "- [x] Typed in Obsidian %%booxday-task:n%%")))
        assertEquals("# Tasks\n- [ ] x %%booxday-task:x%%\n\n# Memos", NoteTasks.writeTaskSection("# Tasks\n\n# Memos", "Tasks", listOf("- [ ] x %%booxday-task:x%%")))
        assertNull(NoteTasks.writeTaskSection("# Memos", "Tasks", emptyList()))
    }

    @Test
    fun `a task line deleted in Obsidian deletes the task, unless BooxDay changed it later or the note was emptied`() {
        val written = mapOf("a" to TaskBox(false, "100/", "", "Old one"), "b" to TaskBox(false, "100/", "", "Other"))
        val note = "# Tasks\n- [ ] Old one %%booxday-task:a%%\n"
        // Revision moved, nothing visible changed: deleted
        assertEquals(setOf("b"), NoteTasks.deleted(note, "Tasks", written, mapOf("a" to TaskBox(false, "900/", "", "Old one"), "b" to TaskBox(false, "900/", "", "Other")), 50))
        // Changed in BooxDay after the note was saved: kept; before: deleted
        val changed = mapOf("b" to TaskBox(true, "900/", "", "Other"))
        assertEquals(emptySet<String>(), NoteTasks.deleted(note, "Tasks", written, changed, 500))
        assertEquals(setOf("b"), NoteTasks.deleted(note, "Tasks", written, changed, 1000))
        assertEquals(emptySet<String>(), NoteTasks.deleted(" \n", "Tasks", written, changed, 1000))
    }

    @Test
    fun `due days and handwriting pictures in task lines`() {
        val note = "# Tasks\n- [ ] ![[2026-12-22 Task ab.png]] Call Anna %%booxday-task:a%% 📅 2026-12-23\n" +
            "- [ ] ![[2026-12-22 Task cd.png]] %%booxday-task:c%%\n- [ ] New one 📅 2026-12-24\n"
        assertEquals(
            listOf(Line("a", false, "", "Call Anna", "2026-12-23"), Line("c", false, "", null), Line(null, false, "", "New one", "2026-12-24")),
            NoteTasks.lines(note, "Tasks")
        )
        val written = mapOf("a" to TaskBox(false, "1/", "", "Call Anna", "2026-12-23"))
        val moved = listOf(Line("a", false, "", "Call Anna", "2026-12-30"))
        assertEquals(listOf(Change.SetDue("a", "2026-12-30")), NoteTasks.changes(moved, written, written, 0))
        assertEquals(TaskBox(false, "1/", "B", "x", "2026-12-23"), TaskBox.parse(TaskBox(false, "1/", "B", "x", "2026-12-23").serialize()))
    }

    @Test
    fun `a task line whose syntax is broken counts as deleted, not without a list`() {
        val written = mapOf("a" to TaskBox(false, "1/", "", "Call"))
        assertEquals(setOf("a"), NoteTasks.deleted("# Tasks\n- [ x] Call %%booxday-task:a%%\n", "Tasks", written, written, 0))
        assertEquals(emptySet<String>(), NoteTasks.deleted("# Other\n- just text\n", "Tasks", written, written, 0))
    }
}
