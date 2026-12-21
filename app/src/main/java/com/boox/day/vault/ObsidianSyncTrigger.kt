package com.boox.day.vault

import java.net.URLEncoder

/**
 * The link that makes Obsidian sync the vault (Dec 2026), for the [SyncMode] in use. Obsidian has
 * no way to sync from outside, so BooxDay opens it: with Obsidian Sync, Obsidian syncs the changed
 * files once it is open; with Self-hosted LiveSync, the Advanced URI plugin runs LiveSync's "Sync
 * now" command and then opens [RETURN_LINK], which brings BooxDay back.
 */
object ObsidianSyncTrigger {
    /** Opened by Advanced URI once the command has run (handled by ObsidianSyncedActivity). */
    const val RETURN_LINK = "booxday-obsidian://synced"

    /** The link to open, or null in [SyncMode.MANUAL] or without a vault name. */
    fun uri(settings: VaultSettings, vaultName: String): String? {
        val vault = vaultName.trim().takeIf { it.isNotEmpty() } ?: return null
        return when (settings.syncMode) {
            SyncMode.MANUAL -> null
            SyncMode.OBSIDIAN_SYNC -> "obsidian://open?vault=${encode(vault)}"
            SyncMode.LIVESYNC -> {
                val command = settings.liveSyncCommandId.trim().ifEmpty { VaultSettings.DEFAULT_LIVESYNC_COMMAND }
                "obsidian://adv-uri?vault=${encode(vault)}&commandid=${encode(command)}&x-success=${encode(RETURN_LINK)}"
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

    /** Percent-encoded for a link's query; a space is "%20", as Obsidian reads it (not "+"). */
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
