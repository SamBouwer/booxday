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
    fun `LiveSync runs its sync command by name and comes back to BooxDay`() {
        assertEquals(
            "obsidian://adv-uri?vault=Sam&commandname=Self-hosted%20LiveSync%3A%20Sync%20now" +
                "&x-success=booxday-obsidian%3A%2F%2Fsynced",
            ObsidianSyncTrigger.uri(settings.copy(syncMode = SyncMode.LIVESYNC, liveSyncApplyPending = false), "Sam")
        )
    }

    @Test
    fun `pending changes are applied before and after the sync, each step waited for`() {
        fun step(name: String, then: String) = "obsidian://adv-uri?vault=Sam&commandname=" +
            enc(name) + "&x-success=" + enc(then)
        val apply = "Self-hosted LiveSync: Apply pending changes now"
        assertEquals(
            step(apply, step("Self-hosted LiveSync: Sync now", step(apply, "booxday-obsidian://synced"))),
            ObsidianSyncTrigger.uri(settings.copy(syncMode = SyncMode.LIVESYNC), "Sam")
        )
    }

    @Test
    fun `a blank command falls back to LiveSync's Sync now`() {
        val uri = ObsidianSyncTrigger.uri(settings.copy(syncMode = SyncMode.LIVESYNC, liveSyncCommand = " ", liveSyncApplyPending = false), "Sam")
        assertEquals(true, uri!!.contains("commandname=Self-hosted%20LiveSync%3A%20Sync%20now"))
    }

    private fun enc(v: String) = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")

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
