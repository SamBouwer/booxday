package com.boox.day.export

import android.content.Context
import com.boox.day.diagnostics.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.boox.day.data.datastore.AppSettings
import com.boox.day.ocr.IndexingStatus
import com.boox.day.sleepscreen.SleepAgenda
import com.boox.day.today.DayDataWatcher
import com.boox.day.today.DayDigest
import com.boox.day.today.DayDigestLoader
import com.boox.day.vault.HiddenIdsSnippet
import com.boox.day.vault.SafVault
import com.boox.day.vault.VaultSettings
import com.boox.day.vault.VaultSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Markdown daily notes (Oct 2026): [writeNote] writes one day's note ([DailyNoteMarkdown] into the
 * folder of [DailyNoteWriter]). With [AppSettings.dailyNotesEnabled] on, today's note follows the
 * day's changes a minute after they settle (new memo text included), and yesterday's note is
 * written once more just after midnight, so it ends with the whole day.
 */
object DailyNotes {
    private const val TAG = "DailyNotes"
    private const val WORK_TODAY = "daily_note_today"
    private const val WORK_NIGHTLY = "daily_note_nightly"

    private val watcher = DayDataWatcher(quietMs = 60_000L, inkQuietMs = 60_000L) {
        appContext?.let { requestWrite(it, LocalDate.now()) }
    }
    private var appContext: Context? = null
    private var scope: CoroutineScope? = null

    fun isEnabled(context: Context): Boolean = SleepAgenda.settings(context).dailyNotesEnabled

    /** BooxDayApp.onCreate. */
    fun onAppStart(context: Context, appScope: CoroutineScope) {
        val app = context.applicationContext
        appContext = app
        scope = appScope
        appScope.launch(Dispatchers.IO) {
            if (isEnabled(app)) withContext(Dispatchers.Main) { startFollowing(app) }
        }
    }

    /** Preferences switch. */
    fun setEnabled(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        if (enabled) {
            startFollowing(app)
            requestWrite(app, LocalDate.now(), force = true)
        } else {
            watcher.stop()
            WorkManager.getInstance(app).cancelUniqueWork(WORK_TODAY)
            WorkManager.getInstance(app).cancelUniqueWork(WORK_NIGHTLY)
        }
    }

    /**
     * Writes the note of [date] now. Blocking work on IO; returns the file name, or throws. In an
     * Obsidian vault, a day without a note gets one only when [createMissing] (the user asked) or
     * the settings allow it; otherwise this throws [NoteNotInVault].
     */
    suspend fun writeNote(context: Context, date: LocalDate, createMissing: Boolean = false): String = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val digest = DayDigestLoader(app).load(date, withMemoText = true, withFullTaskText = true, withWidgetRevision = true)
        val use24Hour = SleepAgenda.settings(app).timeFormat == AppSettings.TimeFormat.TwentyFourHour
        val vault = VaultSettingsStore.read(app)
        if (vault.enabled) {
            val name = try {
                writeVaultNote(app, digest, vault, use24Hour, createMissing)
            } catch (e: Exception) {
                lastWrite.failed(app, failureReason(e))
                throw e
            }
            lastWrite.succeeded(app)
            Log.i(TAG, "Wrote $name in the vault")
            return@withContext name
        }
        val name = DailyNoteMarkdown.fileName(digest)
        try {
            DailyNoteWriter.write(app, name) { existing ->
                // Page pictures added by an export stay in the note
                val block = DailyNoteMarkdown.block(
                    digest,
                    use24Hour,
                    memoWaitReason = IndexingStatus.waitingFor.value?.shortText,
                    pageImages = DailyNoteMarkdown.imagesIn(existing)
                )
                DailyNoteMarkdown.merge(existing, block, DailyNoteMarkdown.frontMatter(digest))
            }
        } catch (e: Exception) {
            lastWrite.failed(app, if (e is SecurityException) "the folder can't be written to" else "the note couldn't be saved")
            throw e
        }
        lastWrite.succeeded(app)
        Log.i(TAG, "Wrote $name")
        name
    }

    /**
     * Writes [digest]'s day into the user's own daily note in the vault (Dec 2026, [VaultDailyNote]):
     * at the path of [VaultSettings.notePath] in the picked folder, never by a file path, with the
     * pictures of its memo pages ([VaultPagePictures]). Call on IO; returns the note's path in the vault.
     */
    internal suspend fun writeVaultNote(
        context: Context,
        loaded: DayDigest,
        vault: VaultSettings,
        use24Hour: Boolean,
        createMissing: Boolean
    ): String = vaultWrites.withLock {
        // One at a time: lines taken from the note must be out of it before it is read again
        val tree = DailyNoteWriter.chosenFolder(context) ?: throw VaultNotUsable("choose the vault folder first")
        val path = vault.notePath(loaded.date) ?: throw VaultNotUsable("the note path in Preferences can't be used")
        val files = SafVault(context, tree)
        // Edits made in Obsidian go to the tasks and memo pages first, so this write keeps them
        // (VaultNoteTasks, VaultNoteMemos)
        val current = runCatching { files.readWithModified(path) }.getOrNull()
        val tasksChanged = VaultNoteTasks.pull(context, loaded.date, current?.first, current?.second ?: 0L, vault.tasksHeading)
        val memos = VaultNoteMemos.pull(context, loaded.date, current?.first, current?.second ?: 0L, vault.notesHeading)
        val digest = if (tasksChanged || memos.corrected.isNotEmpty()) {
            DayDigestLoader(context).load(loaded.date, withMemoText = true, withFullTaskText = true, withWidgetRevision = true)
        } else loaded
        // Pictures only for a note there is (or will be): none for a day BooxDay leaves alone
        val pictures = if (createMissing || vault.autoCreateNotes || files.exists(path)) {
            VaultPagePictures.update(context, files, digest, dark = vault.darkPictures)
        } else throw NoteNotInVault(path.joinToString("/"))
        val taskPictures = VaultPagePictures.updateTasks(context, files, digest, dark = vault.darkPictures)
        var inNotes = emptySet<String>()
        files.write(path) { existing ->
            val note = existing
                ?: if (createMissing || vault.autoCreateNotes) vault.newNote(digest.date, readTemplate(files, vault))
                else throw NoteNotInVault(path.joinToString("/"))
            val update = VaultDailyNote.update(note, digest, vault, pictures = pictures, overwrite = memos.overwrite, absorbed = memos.absorbed,
                taskPictures = taskPictures)
            inNotes = update.pagesInNotes
            val block = DailyNoteMarkdown.block(
                digest.copy(events = digest.events.filter { it.id !in update.eventsInMeetings }),
                use24Hour,
                memoWaitReason = IndexingStatus.waitingFor.value?.shortText,
                pageImages = DailyNoteMarkdown.imagesIn(existing),
                inVault = true,
                pagesInNotes = update.pagesInNotes,
                tasksHeading = vault.tasksHeading,
                tasksInSection = update.tasksInSection
            )
            // Made on its own (not asked for), a note needs something of BooxDay's in it
            if (existing == null && !createMissing && update.eventsInMeetings.isEmpty() &&
                update.pagesInNotes.isEmpty() && DailyNoteMarkdown.isEmpty(block) &&
                !(update.tasksInSection && digest.tasks.isNotEmpty())
            ) throw NoteNotInVault(path.joinToString("/"))
            // Everything in the user's own sections: no BooxDay part left over
            if (DailyNoteMarkdown.isEmpty(block)) DailyNoteMarkdown.withoutBlock(update.note)
            else DailyNoteMarkdown.merge(update.note, block, frontMatter = "")
        }
        writeHiddenIdsSnippet(files)
        VaultNoteTasks.remember(context, digest)
        VaultNoteMemos.remember(context, digest, inNotes)
        path.joinToString("/")
    }

    private val vaultWrites = Mutex()

    /**
     * [HiddenIdsSnippet] in the vault's Obsidian folder, when missing (only a vault Obsidian has opened:
     * nothing is made for a folder without one). Never throws.
     */
    private fun writeHiddenIdsSnippet(files: SafVault) {
        runCatching {
            if (!files.exists(HiddenIdsSnippet.PATH.take(1)) || files.exists(HiddenIdsSnippet.PATH)) return
            files.writeBytes(HiddenIdsSnippet.PATH, HiddenIdsSnippet.CSS.toByteArray(), "text/css")
            Log.i(TAG, "Wrote ${HiddenIdsSnippet.PATH.joinToString("/")}")
        }.onFailure { Log.w(TAG, "Hidden ids snippet not written: ${it.message}") }
    }

    /** The Templater template's text, or null: none set, or it can't be read (the note then gets the headings only). */
    private fun readTemplate(files: SafVault, vault: VaultSettings): String? {
        val template = vault.templateFile() ?: return null
        val text = runCatching { files.readText(template) }.getOrNull()
        if (text == null) Log.w(TAG, "Template ${template.joinToString("/")} not found or not readable")
        return text
    }

    private fun failureReason(e: Exception) = when (e) {
        is NoteNotInVault -> "there is no note for that day in the vault yet"
        is VaultNotUsable -> e.message!!
        is SecurityException -> "the vault folder can't be written to"
        else -> "the note couldn't be saved"
    }

    /** When a note was last written, or why the last try failed (the Preferences card shows it). */
    val lastWrite = com.boox.day.today.LastWrite("daily_notes")

    private fun requestWrite(context: Context, date: LocalDate, force: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<DailyNoteWorker>()
            .setInputData(workDataOf(DailyNoteWorker.KEY_DATE to date.toString(), DailyNoteWorker.KEY_FORCE to force))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_TODAY, ExistingWorkPolicy.REPLACE, request)
    }

    private fun startFollowing(context: Context) {
        scope?.let { watcher.start(context, it) }
        val now = LocalDateTime.now()
        val next = now.toLocalDate().plusDays(1).atTime(LocalTime.of(0, 5))
        val nightly = PeriodicWorkRequestBuilder<DailyNoteWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(DailyNoteWorker.KEY_YESTERDAY to true))
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NIGHTLY, ExistingPeriodicWorkPolicy.UPDATE, nightly)
    }
}

/** The day has no note in the vault, and BooxDay may not make one (Dec 2026). */
class NoteNotInVault(path: String) : Exception("No note at $path")

/** The vault settings can't give a place for the note (Dec 2026); the message says why, for the card. */
class VaultNotUsable(reason: String) : Exception(reason)

/** Writes one day's note: the date given, or yesterday for the nightly job. */
class DailyNoteWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Forced = just turned on (the saved settings may not say so yet)
        if (!inputData.getBoolean(KEY_FORCE, false) && !DailyNotes.isEnabled(applicationContext)) return Result.success()
        val date = if (inputData.getBoolean(KEY_YESTERDAY, false)) LocalDate.now().minusDays(1)
        else inputData.getString(KEY_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        return try {
            DailyNotes.writeNote(applicationContext, date)
            Result.success()
        } catch (e: Exception) {
            Log.w("DailyNoteWorker", "Note for $date not written: ${e.message}")
            Result.failure()
        }
    }

    companion object {
        const val KEY_DATE = "date"
        const val KEY_YESTERDAY = "yesterday"
        const val KEY_FORCE = "force"
    }
}
