package com.boox.day.export

import android.content.Context
import com.boox.day.data.db.AppDatabase
import com.boox.day.data.db.TextAnnotationRepository
import com.boox.day.data.db.UnifiedOcrRepository
import com.boox.day.devicesync.LiveCanvasReloader
import com.boox.day.devicesync.RemoteApplySummary
import com.boox.day.diagnostics.Log
import com.boox.day.ocr.TextAnnotationIndexer
import com.boox.day.ocr.model.OcrSource
import com.boox.day.today.DayDigest
import com.boox.day.vault.NoteMemos
import com.boox.day.vault.NoteMemos.Part
import com.boox.day.vault.editedOwnedGroups
import java.time.LocalDate

/**
 * Memo page words corrected in Obsidian, back in BooxDay (Dec 2026, phase 9c, [NoteMemos]): read
 * with the tasks ([VaultNoteTasks]), before each vault write and when BooxDay comes to the front.
 * The parts of each page as last written to the note are kept per day, on this tablet only, to tell
 * an edited line's part, and whether the page changed in BooxDay too.
 */
object VaultNoteMemos {
    private const val TAG = "VaultNoteMemos"
    private const val PREFS = "vault_memo_parts"
    private const val KEEP_DAYS = 62L

    /** [overwrite]: pages whose group is written again: corrected from it, or BooxDay's change is the newer. */
    data class Pulled(val corrected: Set<String> = emptySet(), val overwrite: Set<String> = emptySet())

    /** Takes the memo groups edited in [note] (of [date], saved at [noteModifiedMs]) into the pages. */
    suspend fun pull(context: Context, date: LocalDate, note: String?, noteModifiedMs: Long, heading: String): Pulled {
        if (note == null) return Pulled()
        val edited = editedOwnedGroups(note, heading)
        if (edited.isEmpty()) return Pulled()

        val pageIds = AppDatabase.getDatabase(context).dayPageDao().getByDate(date.toString())?.pageIds.orEmpty()
        val written = written(context, date)
        val corrected = mutableSetOf<String>()
        val overwrite = mutableSetOf<String>()
        edited.forEach { (pageId, group) ->
            if (pageId !in pageIds) return@forEach  // deleted in BooxDay: its group goes
            val (current, changedAtMs) = parts(context, date, pageId)
            val outcome = NoteMemos.resolve(NoteMemos.wordsOf(group), written[pageId], current, changedAtMs, noteModifiedMs)
            Log.i(TAG, "$date $pageId: edited in Obsidian: ${outcome ?: "same words"}")
            when (outcome) {
                is NoteMemos.Outcome.Take -> {
                    outcome.changes.forEach { (partId, text) -> if (correct(context, date, pageId, partId, text)) corrected += pageId }
                    overwrite += pageId
                }
                NoteMemos.Outcome.Overrule -> overwrite += pageId
                NoteMemos.Outcome.Unclear, null -> Unit
            }
        }
        if (corrected.isNotEmpty()) {
            LiveCanvasReloader(context, AppDatabase.getDatabase(context)).onRemoteApplyCommitted(
                RemoteApplySummary(modifiedPageIds = corrected, modifiedMemoDays = setOf(date.toString()))
            )
        }
        return Pulled(corrected, overwrite)
    }

    /** The page's reading or one of its text boxes ([partId]) gets [text]; false when it is gone. */
    private suspend fun correct(context: Context, date: LocalDate, pageId: String, partId: String, text: String): Boolean {
        if (partId == NoteMemos.READING) return UnifiedOcrRepository(context).correctText(OcrSource.MEMO, date.toString(), pageId, text)
        val boxes = TextAnnotationRepository(context)
        val box = boxes.getById(partId) ?: return false
        val updated = box.copy(content = text)
        boxes.update(updated)
        TextAnnotationIndexer.getInstanceOrNull()?.onAnnotationChanged(updated)
        return true
    }

    /** The page's parts now, as its group writes them, and when the last of them changed. */
    private suspend fun parts(context: Context, date: LocalDate, pageId: String): Pair<List<Part>, Long> {
        val reading = UnifiedOcrRepository(context).getOcrText(OcrSource.MEMO, date.toString(), pageId)
        val boxes = TextAnnotationRepository(context).getByPageId(pageId).filter { it.content.isNotBlank() }
        val parts = listOfNotNull(NoteMemos.normalize(reading?.text)?.let { Part(NoteMemos.READING, it) }) +
            boxes.mapNotNull { box -> NoteMemos.normalize(box.content)?.let { Part(box.id, it) } }
        val changedAt = listOfNotNull(reading?.updatedAt).plus(boxes.map { it.updatedAt.time }).maxOrNull() ?: 0L
        return parts to changedAt
    }

    /** The parts of [digest]'s pages as just written to its note. */
    suspend fun remember(context: Context, digest: DayDigest) {
        val day = digest.date.toString()
        val pages = digest.memoPages.associate { page -> page.pageId to parts(context, digest.date, page.pageId).first }
        val prefs = prefs(context)
        val oldest = digest.date.minusDays(KEEP_DAYS).toString()
        prefs.edit().apply {
            // Replaces the day's pages, and forgets days long past (ISO dates sort as text)
            prefs.all.keys.filter { it.startsWith("$day|") || it.substringBefore('|') < oldest }.forEach(::remove)
            pages.forEach { (pageId, parts) -> putString("$day|$pageId", NoteMemos.serialize(parts)) }
        }.apply()
    }

    private fun written(context: Context, date: LocalDate): Map<String, List<Part>> {
        val prefix = "$date|"
        return prefs(context).all.mapNotNull { (key, value) ->
            if (!key.startsWith(prefix)) return@mapNotNull null
            (value as? String)?.let { key.removePrefix(prefix) to NoteMemos.parse(it) }
        }.toMap()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
