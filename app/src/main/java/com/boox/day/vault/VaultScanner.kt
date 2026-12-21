package com.boox.day.vault

import java.time.LocalDate

/**
 * Reads the vault for [VaultDiagnostics] (Dec 2026): the most recent daily notes at the note path,
 * whether the template is there, and when no notes are found, a date-named note anywhere in the
 * vault to suggest a path from. Blocking (document access); call from a background thread.
 */
class VaultScanner(private val files: SafVault, private val settings: VaultSettings) {

    fun scan(today: LocalDate = LocalDate.now(), lookBackDays: Int = 60, maxSamples: Int = 10): VaultHealth {
        val templateFound = settings.templateFile()?.let { files.exists(it) } ?: true
        if (settings.notePath(today) == null) return VaultDiagnostics.analyze(emptyList(), settings, 0, templateFound)

        // Each folder listed once (a month's notes share one), so a missing day costs no lookup
        val folderNames = mutableMapOf<List<String>, Set<String>>()
        fun isThere(path: List<String>) = path.last().lowercase() in folderNames.getOrPut(path.dropLast(1)) {
            runCatching { files.list(path.dropLast(1)) }.getOrDefault(emptyList())
                .filter { !it.second }.mapTo(mutableSetOf()) { it.first.lowercase() }
        }

        val samples = mutableListOf<DailyNoteSample>()
        var day = today
        var checked = 0
        while (checked < lookBackDays && samples.size < maxSamples) {
            settings.notePath(day)?.takeIf(::isThere)?.let { path ->
                runCatching { files.readText(path) }.getOrNull()?.let { samples += DailyNoteSample(day, it) }
            }
            day = day.minusDays(1)
            checked++
        }
        val datedNote = if (samples.isEmpty()) findDatedNote() else null
        return VaultDiagnostics.analyze(samples, settings, checked, templateFound, datedNote)
    }

    /**
     * The newest-looking date-named `.md` file in the vault (path, date), looking at most [maxFolders]
     * folders [maxDepth] deep and leaving out hidden folders (`.obsidian`, `.trash`).
     */
    private fun findDatedNote(maxDepth: Int = 6, maxFolders: Int = 400): Pair<String, LocalDate>? {
        var best: Pair<String, LocalDate>? = null
        // Folders in the order found (nearest first); next is the one to look in
        val toVisit = mutableListOf(emptyList<String>())
        var next = 0
        while (next < toVisit.size && next < maxFolders) {
            val folder = toVisit[next++]
            for ((name, isFolder) in runCatching { files.list(folder) }.getOrDefault(emptyList())) {
                if (name.startsWith(".")) continue
                if (isFolder) {
                    if (folder.size < maxDepth) toVisit += folder + name
                } else {
                    val date = VaultDiagnostics.dateFromFileName(name) ?: continue
                    if (best == null || date.isAfter(best.second)) best = (folder + name).joinToString("/") to date
                }
            }
        }
        return best
    }
}
