package com.boox.day.vault

import java.net.URLEncoder

/**
 * The link that makes Obsidian sync the vault (Dec 2026), for the [SyncMode] in use. Obsidian has
 * no way to sync from outside, so BooxDay opens it: with Obsidian Sync, Obsidian syncs the changed
 * files once it is open; with Self-hosted LiveSync, the Advanced URI plugin runs LiveSync's "Sync
 * now" command and then opens [RETURN_LINK], which brings BooxDay back.
 *
 * Dec 2026: commands are named (`commandname`), not given by id: Advanced URI waits for a named
 * command to finish before it opens the next link, and starts one given by id without waiting, which
 * brought BooxDay back before LiveSync was done (and Obsidian, then in the background, stops). With
 * [VaultSettings.liveSyncApplyPending], "Apply pending changes now" ([APPLY_COMMAND]) runs before the
 * sync (LiveSync takes in BooxDay's writes) and after it (the files on the tablet are written).
 */
object ObsidianSyncTrigger {
    /** Opened by Advanced URI once the command has run (handled by ObsidianSyncedActivity). */
    const val RETURN_LINK = "booxday-obsidian://synced"

    /** LiveSync's "Apply pending changes now", as Obsidian lists it (LiveSync 1.0.57, Dec 2026); waited for. */
    const val APPLY_COMMAND = "Self-hosted LiveSync: Apply pending changes now"

    /** The link to open, or null in [SyncMode.MANUAL] or without a vault name. */
    fun uri(settings: VaultSettings, vaultName: String): String? {
        val vault = vaultName.trim().takeIf { it.isNotEmpty() } ?: return null
        return when (settings.syncMode) {
            SyncMode.MANUAL -> null
            SyncMode.OBSIDIAN_SYNC -> "obsidian://open?vault=${encode(vault)}"
            SyncMode.LIVESYNC -> {
                val sync = settings.liveSyncCommand.trim().ifEmpty { VaultSettings.DEFAULT_LIVESYNC_COMMAND }
                val steps = if (settings.liveSyncApplyPending) listOf(APPLY_COMMAND, sync, APPLY_COMMAND) else listOf(sync)
                // Each step opens the next when it is done; the last brings BooxDay back
                steps.foldRight(RETURN_LINK) { name, then -> command(vault, name, then) }
            }
        }
    }

    /**
     * The vault's name in Obsidian: the one typed in the settings, else the picked folder's own name
     * (Obsidian names a vault after its folder), from the folder's document id ("home:Sam",
     * "primary:Documents/Sam").
     */
    fun vaultName(settings: VaultSettings, treeDocumentId: String?): String =
        settings.vaultName.trim().ifEmpty {
            treeDocumentId.orEmpty().substringAfter(':').trimEnd('/').substringAfterLast('/')
        }

    /** Advanced URI running the command named [name] in [vault], then (when it is done) opening [then]. */
    private fun command(vault: String, name: String, then: String) =
        "obsidian://adv-uri?vault=${encode(vault)}&commandname=${encode(name)}&x-success=${encode(then)}"

    /** Percent-encoded for a link's query; a space is "%20", as Obsidian reads it (not "+"). */
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
