package com.boox.day.vault

/**
 * A memo page's picture in the vault (Dec 2026): its file, and with dark pictures on, the inverted
 * file beside it. Both go in one bullet, each marked with its theme (`|light`, `|dark`); BooxDay's
 * CSS snippet ([DARK_SNIPPET]) hides the one that doesn't match Obsidian's theme.
 */
data class PagePicture(val light: String, val dark: String? = null) {

    /** The embed(s) for the note. */
    fun embed(): String = if (dark == null) "![[$light]]" else "![[$light|light]] ![[$dark|dark]]"

    companion object {
        /** The snippet, in the vault's Obsidian folder; turned on in Obsidian under Appearance > CSS snippets. */
        val SNIPPET_PATH = listOf(".obsidian", "snippets", "booxday-pictures.css")

        const val DARK_SNIPPET =
            "/* Written by BooxDay: each handwriting picture is in the note twice, for the light and the\n" +
                "   dark theme (![[… .png|light]] ![[… dark.png|dark]]). Show the one for the theme in use. */\n" +
                ".theme-dark .internal-embed[alt=\"light\"], .theme-dark img[alt=\"light\"],\n" +
                ".theme-light .internal-embed[alt=\"dark\"], .theme-light img[alt=\"dark\"] {\n" +
                "  display: none;\n" +
                "}\n"
    }
}

/**
 * Pixel work for page pictures (Dec 2026), on ARGB pixels as Android's Bitmap.getPixels gives them,
 * so it can be tested without a tablet.
 */
object PictureMath {

    /** A channel above this counts as white paper. */
    private const val PAPER = 245

    /** The smallest box `[left, top, right, bottom)` holding every pixel that isn't white paper, or null for a blank picture. */
    fun inkBounds(pixels: IntArray, width: Int, height: Int): IntArray? {
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                if (isPaper(pixels[row + x])) continue
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                bottom = y
            }
        }
        return if (right < 0) null else intArrayOf(left, top, right + 1, bottom + 1)
    }

    /** [bounds] grown by [margin] on each side, inside the picture. */
    fun withMargin(bounds: IntArray, width: Int, height: Int, margin: Int): IntArray = intArrayOf(
        (bounds[0] - margin).coerceAtLeast(0),
        (bounds[1] - margin).coerceAtLeast(0),
        (bounds[2] + margin).coerceAtMost(width),
        (bounds[3] + margin).coerceAtMost(height)
    )

    /** The colours turned around (black ink on white becomes white on black), transparency kept. */
    fun invert(pixels: IntArray): IntArray =
        IntArray(pixels.size) { i -> (pixels[i] and 0xFF000000.toInt()) or (pixels[i].inv() and 0x00FFFFFF) }

    private fun isPaper(argb: Int): Boolean {
        if ((argb ushr 24) == 0) return true // see-through counts as paper
        return (argb shr 16 and 0xFF) > PAPER && (argb shr 8 and 0xFF) > PAPER && (argb and 0xFF) > PAPER
    }
}
