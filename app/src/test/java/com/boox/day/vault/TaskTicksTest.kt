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
    fun `a box changed in Obsidian goes back, with the written revision`() {
        val written = mapOf("a" to WrittenTick(false, "r1"), "b" to WrittenTick(false, "r2"), "c" to WrittenTick(true, "r3"))
        val current = mapOf("a" to "r1", "b" to "r2", "c" to "r3")
        assertEquals(mapOf("a" to WrittenTick(true, "r1")), TaskTicks.changedInObsidian(note, written, current))
    }

    @Test
    fun `a task changed in BooxDay since keeps BooxDay's state`() {
        val written = mapOf("a" to WrittenTick(false, "r1"))
        assertEquals(emptyMap<String, WrittenTick>(), TaskTicks.changedInObsidian(note, written, mapOf("a" to "r9")))
    }

    @Test
    fun `tasks BooxDay never wrote, or since deleted, are left alone`() {
        assertEquals(emptyMap<String, WrittenTick>(), TaskTicks.changedInObsidian(note, emptyMap(), mapOf("a" to "r1")))
        assertEquals(emptyMap<String, WrittenTick>(), TaskTicks.changedInObsidian(note, mapOf("a" to WrittenTick(false, "r1")), emptyMap()))
    }

    @Test
    fun `written ticks round-trip`() {
        assertEquals(WrittenTick(true, "170/abc|x"), WrittenTick.parse(WrittenTick(true, "170/abc|x").serialize()))
        assertEquals(WrittenTick(false, ""), WrittenTick.parse("0|"))
        assertNull(WrittenTick.parse("yes"))
    }
}
