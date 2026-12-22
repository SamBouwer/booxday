package com.boox.day.export

import android.content.Context
import com.boox.day.SCREEN_HEIGHT
import com.boox.day.SCREEN_WIDTH
import com.boox.day.data.db.AppDatabase
import com.boox.day.data.db.DayPageRepository
import com.boox.day.data.db.TextAnnotation
import com.boox.day.data.db.TextAnnotationRepository
import com.boox.day.data.db.UnifiedOcrRepository
import com.boox.day.devicesync.LiveCanvasReloader
import com.boox.day.devicesync.RemoteApplySummary
import com.boox.day.diagnostics.Log
import com.boox.day.meetings.MeetingRecapSaver
import com.boox.day.ocr.TextAnnotationIndexer
import com.boox.day.ocr.model.OcrSource
import com.boox.day.today.DayDigest
import com.boox.day.vault.NoteMemos
import com.boox.day.vault.NoteMemos.Part
import com.boox.day.vault.deletedOwners
import com.boox.day.vault.editedOwnedGroups
import com.boox.day.vault.unownedNoteLines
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

    /**
     * [corrected]: pages changed from the note; [overwrite]: pages whose group is written again
     * (corrected from it, or BooxDay's change is the newer); [absorbed]: the user's own lines that
     * became a text box, to take out of the note (the page's group shows them).
     */
    data class Pulled(
        val corrected: Set<String> = emptySet(),
        val overwrite: Set<String> = emptySet(),
        val absorbed: List<String> = emptyList()
    )

    /** True when [note] has something for [pull]: an edited or deleted group, or lines of the user's own. */
    fun pending(context: Context, date: LocalDate, note: String, heading: String): Boolean =
        editedOwnedGroups(note, heading).isNotEmpty() || unownedNoteLines(note, heading).isNotEmpty() ||
            deletedOwners(note, written(context, date).keys).isNotEmpty()

    /**
     * Takes the memo groups edited in [note] (of [date], saved at [noteModifiedMs]) into the pages, and
     * the user's own lines in the Notes section into a text box on the day's last memo page. Only
     * right before the note is written ([DailyNotes]), which takes those lines out.
     */
    suspend fun pull(context: Context, date: LocalDate, note: String?, noteModifiedMs: Long, heading: String): Pulled {
        if (note == null) return Pulled()
        val edited = editedOwnedGroups(note, heading)
        val own = unownedNoteLines(note, heading)
        val written = written(context, date)
        val gone = deletedOwners(note, written.keys)
        if (edited.isEmpty() && own.isEmpty() && gone.isEmpty()) return Pulled()

        val pageIds = AppDatabase.getDatabase(context).dayPageDao().getByDate(date.toString())?.pageIds.orEmpty()
        val corrected = mutableSetOf<String>()
        val overwrite = mutableSetOf<String>()
        // A group deleted in Obsidian takes the page's text along (decided 2026-12-22); the page and its ink stay
        gone.filter { it in pageIds }.forEach { pageId ->
            val (current, changedAtMs) = parts(context, date, pageId)
            if (current != written[pageId] && changedAtMs >= noteModifiedMs) {
                Log.i(TAG, "$date $pageId: deleted in Obsidian, but changed in BooxDay since: kept")
                return@forEach
            }
            clearText(context, date, pageId)
            corrected += pageId
            Log.i(TAG, "$date $pageId: deleted in Obsidian: the page's text is cleared")
        }
        if (gone.isNotEmpty()) prefs(context).edit().apply { gone.forEach { remove("$date|$it") } }.apply()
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
        val absorbed = if (own.isEmpty()) emptyList() else {
            val text = own.flatMap(NoteMemos::textLines).joinToString("\n")
            runCatching { addText(context, date, text) }
                .onSuccess { pageId ->
                    corrected += pageId
                    Log.i(TAG, "$date: ${own.size} line(s) from the note added to page $pageId")
                }
                .onFailure { Log.w(TAG, "$date: the note's own lines couldn't be added: ${it.message}") }
                .map { own }.getOrDefault(emptyList())
        }
        if (corrected.isNotEmpty()) {
            // Not held back while the pen was used lately (a tap on Sync Obsidian with the pen counts): this
            // reloader is made for this once, so nothing would redraw the page later
            LiveCanvasReloader(context, AppDatabase.getDatabase(context), isStylusActive = { false }).onRemoteApplyCommitted(
                RemoteApplySummary(modifiedPageIds = corrected, modifiedMemoDays = setOf(date.toString()))
            )
        }
        return Pulled(corrected, overwrite, absorbed)
    }

    /**
     * [text] as a typed text box on the day's last memo page, under what is on it (a new page when it
     * doesn't fit, a first page when the day has none). The page's id. A box with these words there
     * already (made before a write that failed) is not made again.
     */
    private suspend fun addText(context: Context, date: LocalDate, text: String): String {
        val db = AppDatabase.getDatabase(context)
        val dayPages = DayPageRepository(context)
        val day = date.toString()
        val last = db.dayPageDao().getByDate(day)?.pageIds?.lastOrNull() ?: dayPages.getOrCreatePageForDate(day)
        val boxes = db.textAnnotationDao().getForPageNow(last)
        if (boxes.any { NoteMemos.normalize(it.content) == NoteMemos.normalize(text) }) return last

        val width = SCREEN_WIDTH - 2 * MeetingRecapSaver.MARGIN
        val height = MeetingRecapSaver.height(text, width)
        val below = (listOfNotNull(db.strokeDao().maxBottomForPage(last)) + boxes.map { it.y + it.height }).maxOrNull()
        var y = below?.plus(MeetingRecapSaver.MARGIN) ?: MeetingRecapSaver.MARGIN
        var pageId = last
        if (y + height > SCREEN_HEIGHT - MeetingRecapSaver.MARGIN) {
            // The new page doesn't take the user from the page they have open
            val open = db.dayPageDao().getByDate(day)?.openPageId
            pageId = dayPages.createNewPageForDate(day)
            open?.let { dayPages.setOpenPageId(day, it) }
            y = MeetingRecapSaver.MARGIN
        }
        val box = TextAnnotation(
            content = text,
            x = MeetingRecapSaver.MARGIN,
            y = y,
            width = width,
            height = height,
            fontSize = MeetingRecapSaver.FONT_SIZE,
            padding = 0f,
            pageId = pageId,
            sourceType = "typed"
        )
        db.textAnnotationDao().insert(box)
        TextAnnotationIndexer.getInstanceOrNull()?.onAnnotationChanged(box)
        dayPages.invalidatePageCache(day)
        return pageId
    }

    /** Deletes the page's text boxes and its reading (Dec 2026). A page with ink is read again in time. */
    private suspend fun clearText(context: Context, date: LocalDate, pageId: String) {
        val boxes = TextAnnotationRepository(context)
        boxes.getByPageId(pageId).forEach { box ->
            boxes.deleteById(box.id)
            TextAnnotationIndexer.getInstanceOrNull()?.onAnnotationChanged(box.copy(content = ""))
        }
        UnifiedOcrRepository(context).deleteOcrForPage(OcrSource.MEMO, date.toString(), pageId)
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

    /** The parts of [digest]'s pages as just written to its note, for those with a group there ([inNotes]). */
    suspend fun remember(context: Context, digest: DayDigest, inNotes: Set<String>) {
        val day = digest.date.toString()
        val pages = digest.memoPages.filter { it.pageId in inNotes }
            .associate { page -> page.pageId to parts(context, digest.date, page.pageId).first }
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
