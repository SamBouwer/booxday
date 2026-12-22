package com.boox.day.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The links that make Obsidian sync the vault, per sync mode (Dec 2026). */
class ObsidianSyncTriggerTest {

    private val settings = VaultSettings(enabled = true)

    @Test
    fun `manual sync opens nothing`() {
        assertNull(ObsidianSyncTrigger.uri(settings, "Sam"))
    }

    @Test
    fun `Obsidian Sync opens the vault`() {
        assertEquals(
            "obsidian://open?vault=My%20Vault",
            ObsidianSyncTrigger.uri(settings.copy(syncMode = SyncMode.OBSIDIAN_SYNC), "My Vault")
        )
    }

    @Test
    fun `LiveSync runs its sync command and comes back to BooxDay`() {
        assertEquals(
            "obsidian://adv-uri?vault=Sam&commandid=obsidian-livesync%3Alivesync-replicate" +
                "&x-success=booxday-obsidian%3A%2F%2Fsynced",
            ObsidianSyncTrigger.uri(settings.copy(syncMode = SyncMode.LIVESYNC, liveSyncScanAfter = false), "Sam")
        )
    }

    @Test
    fun `LiveSync can scan the files after its sync, then come back`() {
        val scan = "obsidian://adv-uri?vault=Sam&commandid=obsidian-livesync%3Alivesync-scan-files" +
            "&x-success=booxday-obsidian%3A%2F%2Fsynced"
        assertEquals(
            "obsidian://adv-uri?vault=Sam&commandid=obsidian-livesync%3Alivesync-replicate&x-success=" +
                java.net.URLEncoder.encode(scan, "UTF-8").replace("+", "%20"),
            ObsidianSyncTrigger.uri(settings.copy(syncMode = SyncMode.LIVESYNC), "Sam")
        )
    }

    @Test
    fun `a blank command falls back to LiveSync's Sync now`() {
        val uri = ObsidianSyncTrigger.uri(settings.copy(syncMode = SyncMode.LIVESYNC, liveSyncCommandId = " "), "Sam")
        assertEquals(true, uri!!.contains("commandid=obsidian-livesync%3Alivesync-replicate"))
    }

    @Test
    fun `no vault name, no link`() {
        assertNull(ObsidianSyncTrigger.uri(settings.copy(syncMode = SyncMode.OBSIDIAN_SYNC), " "))
    }

    @Test
    fun `the vault name is the typed one, else the picked folder's`() {
        assertEquals("Sam", ObsidianSyncTrigger.vaultName(settings, "home:Sam"))
        assertEquals("Sam", ObsidianSyncTrigger.vaultName(settings, "primary:Documents/Sam/"))
        assertEquals("Work", ObsidianSyncTrigger.vaultName(settings.copy(vaultName = " Work "), "home:Sam"))
        assertEquals("", ObsidianSyncTrigger.vaultName(settings, null))
    }
}
