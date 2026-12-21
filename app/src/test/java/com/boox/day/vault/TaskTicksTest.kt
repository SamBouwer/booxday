package com.boox.day.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Tasks ticked in Obsidian going back to BooxDay (Dec 2026). */
class TaskTicksTest {

    private val note = """
        <!-- booxday:start -->
        ## Tasks
        - [x] Call Anna %%booxday-task:a%%
          - [ ] (B) Book room %%booxday-task:b%%
        - [X] Shop %%booxday-task:c%% ✅ 2026-12-21
        - [-] Cancelled %%booxday-task:d%%
        - [x] Not BooxDay's
        <!-- booxday:end -->
    """.trimIndent()

    @Test
    fun `reads each marked box`() {
        assertEquals(mapOf("a" to true, "b" to false, "c" to true), TaskTicks.ticksIn(note))
    }

    @Test
    fun `a box changed in Obsidian only goes back, with the task's current revision`() {
        val written = mapOf("a" to TaskBox(false, "100/x"), "b" to TaskBox(false, "100/y"), "c" to TaskBox(true, "100/z"))
        // The revisions moved on (ink laid out again): the boxes in BooxDay are as written
        val current = mapOf("a" to TaskBox(false, "900/x"), "b" to TaskBox(false, "900/y"), "c" to TaskBox(true, "900/z"))
        assertEquals(mapOf("a" to TaskBox(true, "900/x")), TaskTicks.changedInObsidian(note, written, current))
    }

    @Test
    fun `ticked on both sides, nothing to do`() {
        val written = mapOf("a" to TaskBox(false, "100/x"))
        assertEquals(emptyMap<String, TaskBox>(), TaskTicks.changedInObsidian(note, written, mapOf("a" to TaskBox(true, "200/x"))))
    }

    @Test
    fun `tasks BooxDay never wrote, or since deleted, are left alone`() {
        assertEquals(emptyMap<String, TaskBox>(), TaskTicks.changedInObsidian(note, emptyMap(), mapOf("a" to TaskBox(false, "1/x"))))
        assertEquals(emptyMap<String, TaskBox>(), TaskTicks.changedInObsidian(note, mapOf("a" to TaskBox(false, "1/x")), emptyMap()))
    }

    @Test
    fun `written ticks round-trip`() {
        assertEquals(TaskBox(true, "170/abc|x"), TaskBox.parse(TaskBox(true, "170/abc|x").serialize()))
        assertEquals(TaskBox(false, ""), TaskBox.parse("0|"))
        assertNull(TaskBox.parse("yes"))
    }
}
