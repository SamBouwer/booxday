package com.boox.day.export

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Obsidian's way back to BooxDay is answered only when BooxDay is waiting for it (Dec 2026). */
class ObsidianSyncReturnTest {

    private val asked = 1_000_000L

    @Test
    fun `the return of a sync just asked brings BooxDay back`() {
        assertTrue(ObsidianSync.expectsReturn(asked, backMs = 0, nowMs = asked + 30_000))
    }

    @Test
    fun `a replayed link is not answered`() {
        // Already back from this sync
        assertFalse(ObsidianSync.expectsReturn(asked, backMs = asked + 30_000, nowMs = asked + 90_000))
        // Obsidian reopened long after (Android had killed it)
        assertFalse(ObsidianSync.expectsReturn(asked, backMs = 0, nowMs = asked + 11 * 60_000))
        // Never asked
        assertFalse(ObsidianSync.expectsReturn(0, backMs = 0, nowMs = asked))
    }
}
