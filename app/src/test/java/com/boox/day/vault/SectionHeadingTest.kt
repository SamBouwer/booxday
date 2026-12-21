package com.boox.day.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Finding a daily note's section by its heading (Dec 2026): forgiving about `#`s, spaces and case only. */
class SectionHeadingTest {

    @Test
    fun `matches ignores the number of leading hashes`() {
        assertTrue(SectionHeading.matches("# Meetings", "Meetings"))
        assertTrue(SectionHeading.matches("## Meetings", "Meetings"))
        assertTrue(SectionHeading.matches("### Meetings", "# Meetings"))
    }

    @Test
    fun `matches ignores surrounding whitespace and case`() {
        assertTrue(SectionHeading.matches("   #   MEETINGS   ", "meetings"))
        assertTrue(SectionHeading.matches("# meetings", "Meetings"))
    }

    @Test
    fun `matches when the configured value itself carries hashes or emoji`() {
        assertTrue(SectionHeading.matches("# 👥 Meetings", "## 👥 meetings"))
        assertTrue(SectionHeading.matches("#  👥 Meetings", "# 👥 Meetings"))
    }

    @Test
    fun `does not match different heading text`() {
        assertFalse(SectionHeading.matches("# Notes", "Meetings"))
        assertFalse(SectionHeading.matches("# Meetings Today", "Meetings"))
        assertFalse(SectionHeading.matches("# 👥 Meetings", "Meetings"))
    }

    @Test
    fun `non-heading lines never match`() {
        assertFalse(SectionHeading.matches("Meetings", "Meetings"))
        assertFalse(SectionHeading.matches("- Meetings", "Meetings"))
        assertFalse(SectionHeading.matches("#Meetings", "Meetings")) // a tag, not a heading
    }

    @Test
    fun `blank configured heading never matches`() {
        assertFalse(SectionHeading.matches("# Meetings", ""))
        assertFalse(SectionHeading.matches("# Meetings", "   "))
    }

    @Test
    fun `headingText strips markers or returns null for non-headings`() {
        assertEquals("Meetings", SectionHeading.headingText("##  Meetings  "))
        assertNull(SectionHeading.headingText("#tag"))
        assertNull(SectionHeading.headingText("plain text"))
        assertNull(SectionHeading.headingText("#"))
    }

    @Test
    fun `isSectionBoundary recognises any heading or a horizontal rule`() {
        assertTrue(SectionHeading.isSectionBoundary("# Anything"))
        assertTrue(SectionHeading.isSectionBoundary("### Sub heading"))
        assertTrue(SectionHeading.isSectionBoundary("---"))
        assertFalse(SectionHeading.isSectionBoundary("- a bullet"))
        assertFalse(SectionHeading.isSectionBoundary(""))
    }

    @Test
    fun `bodyRange runs from after the heading to the next boundary`() {
        val lines = listOf("# A", "- a", "", "# B", "- b")
        assertEquals(1 until 3, SectionHeading.bodyRange(lines, "A"))
        assertEquals(4 until 5, SectionHeading.bodyRange(lines, "B"))
        assertNull(SectionHeading.bodyRange(lines, "C"))
        assertTrue(SectionHeading.bodyRange(listOf("# A", "---"), "A")!!.isEmpty())
    }

    @Test
    fun `asHeading adds a hash only when there is none`() {
        assertEquals("# Meetings", SectionHeading.asHeading("Meetings"))
        assertEquals("## 👥 Meetings", SectionHeading.asHeading("## 👥 Meetings"))
    }
}
