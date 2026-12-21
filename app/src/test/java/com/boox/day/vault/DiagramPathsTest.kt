package com.boox.day.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

/** Cutting a page picture to its writing, and inverting it for the dark theme (Dec 2026). */
class PictureMathTest {

    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val faint = 0xFFF8F8F8.toInt() // paper-coloured: not ink

    /** A width × height picture, white except the given ink pixels. */
    private fun picture(width: Int, height: Int, vararg ink: Pair<Int, Int>) =
        IntArray(width * height) { white }.also { p -> ink.forEach { (x, y) -> p[y * width + x] = black } }

    @Test
    fun `ink bounds hold every pixel that isn't paper`() {
        val p = picture(10, 8, 2 to 3, 6 to 5)
        p[0] = faint
        p[9] = 0x00000000 // see-through
        assertEquals(listOf(2, 3, 7, 6), PictureMath.inkBounds(p, 10, 8)!!.toList())
        assertNull(PictureMath.inkBounds(picture(4, 4), 4, 4))
    }

    @Test
    fun `the margin stays inside the picture`() {
        assertEquals(listOf(0, 1, 9, 8), PictureMath.withMargin(intArrayOf(2, 3, 7, 6), 10, 8, 2).toList())
        assertEquals(listOf(0, 0, 10, 8), PictureMath.withMargin(intArrayOf(2, 3, 7, 6), 10, 8, 50).toList())
        assertEquals(listOf(1, 2, 8, 7), PictureMath.withMargin(intArrayOf(2, 3, 7, 6), 10, 8, 1).toList())
    }

    @Test
    fun `inverting turns black ink on white into white on black, keeping transparency`() {
        val inverted = PictureMath.invert(intArrayOf(black, white, 0x80FF0000.toInt()))
        assertEquals(listOf(white, black, 0x8000FFFF.toInt()), inverted.toList())
    }

    @Test
    fun `dark pictures are named after the light one`() {
        assertEquals("2026-12-21 Memo 68806fe9 dark.png",
            DiagramPaths.memoPictureName(java.time.LocalDate.of(2026, 12, 21), "68806fe9-f556", dark = true))
    }
}
