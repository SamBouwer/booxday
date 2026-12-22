package com.boox.day.vault

/**
 * A memo page's words corrected in Obsidian (Dec 2026, phase 9c): the page's group of bullets in the
 * Notes section ([writeOwnedNotes]), edited there, goes back to the page. A group is made of [Part]s:
 * the page's reading (its recognised text) and its text boxes (typed, or handwriting converted on
 * the page), in that order. An edited line goes back to the part it came from: a reading is
 * corrected, a text box gets the new words. The ink is not changed. Edited on both sides, the newer
 * change wins (decided 2026-12-21).
 */
object NoteMemos {
    /** The [Part.id] of the page's reading; a text box's is its own id. */
    const val READING = "reading"

    /** A part of the page's group: its [id] and its words as [normalize] gives them. */
    data class Part(val id: String, val text: String)

    sealed interface Outcome {
        /** The note's words for these parts (id to words); the group is then written again. */
        data class Take(val changes: Map<String, String>) : Outcome
        /** The page changed in BooxDay after the edit, or it isn't known how it was written: the group is written over. */
        data object Overrule : Outcome
        /** Lines changed across parts, added or dropped: which part they belong to can't be told. */
        data object Unclear : Outcome
    }

    /** [text] as the lines BooxDay writes for it under Notes, without their "- ". */
    fun textLines(text: String?): List<String> =
        text?.lines().orEmpty()
            .map { it.trim().removePrefix("- ").removePrefix("* ").removePrefix("• ").trim() }
            .filter { it.isNotEmpty() }

    /** [text] as compared and kept: its [textLines], one per line; null when none. */
    fun normalize(text: String?): String? = textLines(text).joinToString("\n").ifEmpty { null }

    /** The words of an edited group (its lines, BooxDay's comments off), without the page's picture. */
    fun wordsOf(group: List<String>): List<String> = group.flatMap(::textLines).filterNot { it.startsWith("![[") }

    /**
     * What to do with an edited group whose words are [noteWords]. [written]: the page's parts when
     * the note was last written (null when not known), [current]: its parts now, last changed at
     * [currentChangedMs]. Null when the words are the page's already (an edit of layout only).
     */
    fun resolve(
        noteWords: List<String>,
        written: List<Part>?,
        current: List<Part>,
        currentChangedMs: Long,
        noteModifiedMs: Long
    ): Outcome? {
        if (noteWords == linesOf(current)) return null
        if (written == null) return Outcome.Overrule
        if (written != current && noteModifiedMs <= currentChangedMs) return Outcome.Overrule
        val changes = changedParts(noteWords, written) ?: return Outcome.Unclear
        // Parts since gone in BooxDay, or left without words (not a delete: they come back), are left alone
        val ids = current.map { it.id }.toSet()
        return Outcome.Take(changes.filter { (id, text) -> id in ids && text.isNotEmpty() && current.first { it.id == id }.text != text })
    }

    /** [noteWords] against the lines [parts] wrote: each changed part's new words, or null when unclear. */
    private fun changedParts(noteWords: List<String>, parts: List<Part>): Map<String, String>? {
        val lines = parts.flatMap { part -> textLines(part.text).map { part.id to it } }
        val before = lines.map { it.second }
        // The changed stretch: after the lines that stayed at the start, before those at the end
        var start = 0
        while (start < before.size && start < noteWords.size && before[start] == noteWords[start]) start++
        var end = 0
        while (end < before.size - start && end < noteWords.size - start &&
            before[before.size - 1 - end] == noteWords[noteWords.size - 1 - end]
        ) end++
        val oldStretch = start until before.size - end
        val newStretch = noteWords.subList(start, noteWords.size - end)

        val owners = oldStretch.map { lines[it].first }.distinct()
        val owner = when {
            owners.size == 1 -> owners.single()
            // Lines added between parts: to the part before (or the first, at the start)
            owners.isEmpty() -> lines.getOrNull(start - 1)?.first ?: lines.firstOrNull()?.first ?: return null
            // Across parts, line for line
            oldStretch.count() == newStretch.size -> return oldStretch.zip(newStretch)
                .groupBy({ lines[it.first].first }) { it }
                .mapValues { (id, changed) -> replaced(lines, id, changed.associate { it.first to it.second }) }
            else -> return null
        }
        val ownLines = lines.indices.filter { lines[it].first == owner }
        val head = ownLines.filter { it < start }.map { lines[it].second }
        val tail = ownLines.filter { it >= before.size - end }.map { lines[it].second }
        // Lines added at a part's end belong to it, whether before or after the stretch
        return mapOf(owner to (head + newStretch + tail).joinToString("\n"))
    }

    private fun replaced(lines: List<Pair<String, String>>, id: String, byIndex: Map<Int, String>) =
        lines.indices.filter { lines[it].first == id }.joinToString("\n") { byIndex[it] ?: lines[it].second }

    private fun linesOf(parts: List<Part>) = parts.flatMap { textLines(it.text) }

    /** [parts] as kept on the tablet: one per line, id and words tab-separated (the words' breaks escaped). */
    fun serialize(parts: List<Part>): String =
        parts.joinToString("\n") { "${it.id}\t" + it.text.replace("\\", "\\\\").replace("\n", "\\n") }

    fun parse(stored: String): List<Part> =
        stored.lines().filter { '\t' in it }.map { line ->
            Part(line.substringBefore('\t'), unescape(line.substringAfter('\t')))
        }

    private fun unescape(text: String) = buildString {
        var i = 0
        while (i < text.length) {
            if (text[i] == '\\' && i + 1 < text.length) {
                append(if (text[i + 1] == 'n') '\n' else text[i + 1])
                i += 2
            } else append(text[i++])
        }
    }
}
