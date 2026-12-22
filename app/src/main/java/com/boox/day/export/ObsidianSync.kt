package com.boox.day.export

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.boox.day.today.LastWrite
import com.boox.day.utils.TaggedLog
import com.boox.day.vault.ObsidianSyncTrigger
import com.boox.day.vault.SyncMode
import com.boox.day.vault.VaultSettings
import com.boox.day.vault.VaultSettingsStore

/**
 * "Sync Obsidian" (Dec 2026): opens Obsidian so it syncs the vault BooxDay wrote to
 * ([ObsidianSyncTrigger]), from the button or after the user wrote a note on purpose (Write Today's
 * Note, Markdown export), never after the unseen background writes. Remembers when sync was asked
 * and when LiveSync's command reported back, for the Daily notes card.
 */
object ObsidianSync {
    private val log = TaggedLog("ObsidianSync")
    private const val PREFS = "obsidian_sync"
    private const val KEY_ASKED = "asked_ms"
    private const val KEY_BACK = "back_ms"
    private const val KEY_FAILED = "failed_reason"
    private const val KEY_DAY = "asked_day"

    /** The vault's settings when "Sync Obsidian" can do something: vault mode on, a sync mode chosen. */
    fun settingsIfOn(context: Context): VaultSettings? =
        VaultSettingsStore.read(context).takeIf {
            it.enabled && it.syncMode != SyncMode.MANUAL && DailyNoteWriter.chosenFolder(context) != null
        }

    /** The vault's name in Obsidian: typed in the settings, else the picked folder's name. */
    fun vaultName(context: Context, settings: VaultSettings): String =
        ObsidianSyncTrigger.vaultName(
            settings,
            DailyNoteWriter.chosenFolder(context)?.let { runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull() }
        )

    /** Opens Obsidian to sync; false (with the reason kept for the card) when it couldn't. */
    fun syncNow(context: Context, day: java.time.LocalDate? = null): Boolean {
        val settings = settingsIfOn(context) ?: return false
        val link = ObsidianSyncTrigger.uri(settings, vaultName(context, settings))
            ?: return failed(context, "no vault name")
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            // Dec 2026: the day shown when asked, so its note is read back too (VaultNoteTasks.onAppInFront)
            prefs(context).edit().putLong(KEY_ASKED, System.currentTimeMillis()).remove(KEY_FAILED)
                .putString(KEY_DAY, day?.toString()).apply()
            true
        } catch (e: ActivityNotFoundException) {
            failed(context, "Obsidian isn't installed")
        } catch (e: Exception) {
            log.e("Couldn't open Obsidian: ${e.message}", e)
            failed(context, "Obsidian couldn't be opened")
        }
    }

    /** What Save Note and Write Today's Note say after saving [name]: also that Obsidian opens, when it will. */
    fun savedText(context: Context, name: String): String =
        "Saved $name" + if (settingsIfOn(context) != null) ". Opening Obsidian to sync changes…" else ""

    /** After a write the user asked for: syncs when a sync mode is chosen. */
    fun afterExplicitWrite(context: Context) {
        if (settingsIfOn(context) != null) syncNow(context)
    }

    /** The day shown when Obsidian was last asked to sync, when it was asked from a day's page. */
    fun askedDay(context: Context): java.time.LocalDate? =
        prefs(context).getString(KEY_DAY, null)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }

    /** When Obsidian was last asked to sync (0: never). */
    fun askedAtMs(context: Context): Long = prefs(context).getLong(KEY_ASKED, 0L)

    /** Advanced URI opened [ObsidianSyncTrigger.RETURN_LINK]: LiveSync's command has been started. */
    /**
     * True when BooxDay was waiting for it: a sync asked in the last ten minutes, not reported back yet.
     * Dec 2026: Android keeps the link BooxDay opened Obsidian with, and after it killed Obsidian (short
     * of memory) reopening Obsidian runs that link again, ending in the way back to BooxDay; such a
     * return is not BooxDay's to answer.
     */
    fun reportedBack(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val p = prefs(context)
        val asked = p.getLong(KEY_ASKED, 0L)
        if (!expectsReturn(asked, p.getLong(KEY_BACK, 0L), nowMs)) return false
        p.edit().putLong(KEY_BACK, nowMs).apply()
        return true
    }

    /** A return after asking at [askedMs], last back at [backMs], is awaited at [nowMs]. */
    internal fun expectsReturn(askedMs: Long, backMs: Long, nowMs: Long): Boolean =
        askedMs > 0 && nowMs - askedMs in 0..RETURN_WINDOW_MS && backMs < askedMs

    private const val RETURN_WINDOW_MS = 10 * 60_000L

    /** The card's line: when sync was last asked, and for LiveSync whether Obsidian reported back. */
    fun statusText(context: Context, mode: SyncMode, use24Hour: Boolean, nowMs: Long = System.currentTimeMillis()): String {
        val p = prefs(context)
        val asked = p.getLong(KEY_ASKED, 0L)
        val back = p.getLong(KEY_BACK, 0L)
        val zone = java.time.ZoneId.systemDefault()
        fun at(ms: Long) = LastWrite.whenText(ms, nowMs, zone, use24Hour)
        p.getString(KEY_FAILED, null)?.let { return "Last sync didn't start: $it" }
        return when {
            asked == 0L -> "Not synced from BooxDay yet"
            mode == SyncMode.LIVESYNC && back >= asked -> "LiveSync started ${at(back)}"
            mode == SyncMode.LIVESYNC -> "Sync asked ${at(asked)}; Obsidian hasn't reported back"
            else -> "Obsidian opened to sync ${at(asked)}"
        }
    }

    private fun failed(context: Context, reason: String): Boolean {
        prefs(context).edit().putString(KEY_FAILED, reason).apply()
        return false
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
