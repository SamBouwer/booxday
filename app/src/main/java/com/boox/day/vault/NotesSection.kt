package com.boox.day.vault

/**
 * The lines under the daily note's Notes [heading] (Dec 2026, from obsidian-calendar-memo), blank
 * lines left out. Empty when the note has no such heading.
 */
fun parseNotesSection(noteContent: String, heading: String): List<String> {
    val lines = noteContent.lines()
    val body = SectionHeading.bodyRange(lines, heading) ?: return emptyList()
    return body.map { lines[it] }.filter { it.isNotBlank() }
}

/**
 * Adds [newLines] (already bullets) at the end of the Notes section, right under its last line.
 * Null when the note has no such heading.
 */
fun appendNoteLines(noteContent: String, newLines: List<String>, heading: String): String? {
    val lines = noteContent.lines().toMutableList()
    val body = SectionHeading.bodyRange(lines, heading) ?: return null
    lines.addAll(backOverBlankLines(lines, body.last + 1, body.first), newLines)
    return lines.joinToString("\n")
}

/*
 * BooxDay's own bullets in the Notes section (Dec 2026): each ends in a hidden Obsidian comment
 * naming its owner (a memo page), `%%booxday:<owner>%%`, and the group's first bullet also carries
 * a hash of the group as written, `%%booxday:<owner> <hash>%%`. Writing again replaces the group in
 * place. When the user has edited the group the hash no longer matches, and it is theirs from then
 * on; a bullet whose comment they removed was never BooxDay's to touch.
 */
private val OWNER_MARK = Regex("""\s*%%booxday:([A-Za-z0-9_-]+)(?: ([0-9a-f]+))?%%\s*$""")

/** The owner and the hash (on the group's first line) of a bullet BooxDay wrote, else null. */
internal fun ownerOf(line: String): Pair<String, String?>? =
    OWNER_MARK.find(line)?.let { it.groupValues[1] to it.groupValues[2].ifEmpty { null } }

private fun withoutOwner(line: String) = line.replace(OWNER_MARK, "")

private fun groupHash(bullets: List<String>) = bullets.joinToString("\n").hashCode().toUInt().toString(16)

/** The owners of BooxDay's bullets in the Notes section. */
fun ownersInNotes(noteContent: String, heading: String): Set<String> {
    val lines = noteContent.lines()
    val body = SectionHeading.bodyRange(lines, heading) ?: return emptySet()
    return body.mapNotNullTo(mutableSetOf()) { ownerOf(lines[it])?.first }
}

/**
 * The groups edited in Obsidian (Dec 2026, phase 9c): their hash no longer matches. Each owner's
 * lines without BooxDay's comments, as the note has them now.
 */
fun editedOwnedGroups(noteContent: String, heading: String): Map<String, List<String>> {
    val lines = noteContent.lines()
    val body = SectionHeading.bodyRange(lines, heading) ?: return emptyMap()
    return body.filter { ownerOf(lines[it]) != null }
        .groupBy({ ownerOf(lines[it])!!.first }, { lines[it] })
        .filter { (_, group) -> group.firstNotNullOfOrNull { ownerOf(it)?.second } != groupHash(group.map(::withoutOwner)) }
        .mapValues { (_, group) -> group.map(::withoutOwner) }
}

/**
 * [bullets] as [owner]'s group in the Notes section: in place of the group written before, or at
 * the section's end when there is none. Empty [bullets] removes the group. The note is returned
 * unchanged when the user has edited the group (unless [overwrite]: BooxDay's change is the newer,
 * phase 9c), and null when it has no such heading.
 */
fun writeOwnedNotes(noteContent: String, owner: String, bullets: List<String>, heading: String, overwrite: Boolean = false): String? {
    val lines = noteContent.lines().toMutableList()
    val body = SectionHeading.bodyRange(lines, heading) ?: return null
    val owned = body.filter { ownerOf(lines[it])?.first == owner }
    val marked = bullets.mapIndexed { i, b ->
        if (i == 0) "$b %%booxday:$owner ${groupHash(bullets)}%%" else "$b %%booxday:$owner%%"
    }
    if (owned.isEmpty()) {
        if (bullets.isEmpty()) return noteContent
        lines.addAll(backOverBlankLines(lines, body.last + 1, body.first), marked)
        return lines.joinToString("\n")
    }
    val current = owned.map { withoutOwner(lines[it]) }
    val writtenHash = owned.firstNotNullOfOrNull { ownerOf(lines[it])?.second }
    if ((writtenHash != groupHash(current) && !overwrite) || current == bullets) return noteContent
    owned.asReversed().forEach { lines.removeAt(it) }
    lines.addAll(owned.first(), marked)
    return lines.joinToString("\n")
}

/**
 * The user's own lines in the Notes section (Dec 2026, phase 9c: they go to BooxDay, decided
 * 2026-12-22): not blank, not BooxDay's, and not a picture (those stay in the note as they are).
 */
fun unownedNoteLines(noteContent: String, heading: String): List<String> {
    val lines = noteContent.lines()
    val body = SectionHeading.bodyRange(lines, heading) ?: return emptyList()
    return body.map { lines[it] }.filter { line ->
        line.isNotBlank() && ownerOf(line) == null && !line.trim().removePrefix("- ").removePrefix("* ").startsWith("![")
    }
}

/** The note without [removed] (each line once) in its Notes section. */
fun removeNoteLines(noteContent: String, removed: List<String>, heading: String): String {
    val lines = noteContent.lines().toMutableList()
    val body = SectionHeading.bodyRange(lines, heading) ?: return noteContent
    val left = removed.toMutableList()
    val drop = body.filter { left.remove(lines[it]) }
    drop.asReversed().forEach { lines.removeAt(it) }
    return lines.joinToString("\n")
}

/**
 * Memo pages whose group BooxDay wrote ([written]) and that is gone from the note now, owner and all
 * (Dec 2026, decided 2026-12-22: their text goes in BooxDay too). None for a note emptied
 * completely: that may be a sync gone wrong rather than the user.
 */
fun deletedOwners(noteContent: String, written: Set<String>): Set<String> {
    if (noteContent.isBlank()) return emptySet()
    val inNote = noteContent.lines().mapNotNullTo(HashSet()) { ownerOf(it)?.first }
    return written.filterTo(LinkedHashSet()) { it !in inNote }
}

/**
 * The note without BooxDay's bullets outside the Notes section (Dec 2026: written under a heading
 * since changed in the settings); they are written again in the section.
 */
fun withoutOwnedOutside(noteContent: String, heading: String): String {
    val lines = noteContent.lines().toMutableList()
    val body = SectionHeading.bodyRange(lines, heading) ?: return noteContent
    val stale = lines.indices.filter { it !in body && ownerOf(lines[it]) != null }
    if (stale.isEmpty()) return noteContent
    stale.asReversed().forEach { lines.removeAt(it) }
    return lines.joinToString("\n")
}
