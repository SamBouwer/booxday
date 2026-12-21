package com.boox.day.vault

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Where memo page pictures go in the vault (Dec 2026). */
class DiagramPathsTest {

    @Test
    fun `pictures go in the ISO week's folder`() {
        assertEquals(listOf("attachments", "Diagrams", "2026", "W52"), DiagramPaths.folder(LocalDate.of(2026, 12, 21)))
        // 1 January 2027 is a Friday: still in 2026's week 53
        assertEquals(listOf("attachments", "Diagrams", "2026", "W53"), DiagramPaths.folder(LocalDate.of(2027, 1, 1)))
        assertEquals(listOf("attachments", "Diagrams", "2027", "W01"), DiagramPaths.folder(LocalDate.of(2027, 1, 4)))
    }

    @Test
    fun `a page's picture is named after the day and the page`() {
        assertEquals("2026-12-21 Memo 68806fe9.png",
            DiagramPaths.memoPictureName(LocalDate.of(2026, 12, 21), "68806fe9-f556-455e-a3e7-1511c59b355a"))
    }

    @Test
    fun `sanitize keeps names safe for files and embeds`() {
        assertEquals("1 1 with Bob", DiagramPaths.sanitize("1:1 with [[Bob]]"))
        assertEquals("a b c", DiagramPaths.sanitize("a#b^c"))
    }
}
