package com.boox.day.export

import android.content.Context
import com.boox.day.data.db.AppDatabase
import com.boox.day.data.db.TaskRepository
import com.boox.day.diagnostics.Log
import com.boox.day.tasksync.RepositoryTabletTasks
import com.boox.day.tasksync.TaskExtras
import com.boox.day.tasksync.TaskSync
import com.boox.day.tasksync.TaskSyncTriggers
import com.boox.day.today.DayDigest
import com.boox.day.today.DayDigestLoader
import com.boox.day.today.DigestTask
import com.boox.day.vault.NoteTasks
import com.boox.day.vault.SafVault
import com.boox.day.vault.TaskBox
import com.boox.day.vault.TaskTicks
import com.boox.day.vault.VaultSettingsStore
import com.boox.day.widget.MyDayWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * The note's Tasks list, back in BooxDay (Dec 2026, phase 9): ticks ([TaskTicks]), and words,
 * priorities and new tasks ([NoteTasks]), before each vault write and when BooxDay comes to the
 * front (as after Sync Obsidian). Changes go through the paths Task Sync and the widget use, so
 * MainScreen, reminders and Task Sync hear of them as of the user's own. How each task was written
 * is kept per day, on this tablet only.
 */
object VaultNoteTasks {
    private const val TAG = "VaultNoteTasks"
    private const val PREFS = "vault_task_ticks"
    private const val KEEP_DAYS = 62L

    /**
     * Takes what was changed in Obsidian in [note] (of [date], saved at [noteModifiedMs]) into the
     * tasks; true when something changed (the note then needs writing, to show it with BooxDay's ids).
     */
    suspend fun pull(context: Context, date: LocalDate, note: String?, noteModifiedMs: Long, heading: String): Boolean {
        if (note == null) return false
        val written = written(context, date)
        val lines = NoteTasks.lines(note, heading)
        // Nothing reads otherwise than written: no need to look at the tasks
        val differing = lines.filter { line ->
            val was = line.id?.let { written[it] } ?: return@filter line.id == null && line.text != null
            (line.done != null && line.done != was.done) || line.priority != was.priority || line.due != was.due ||
                (line.text != null && line.text != was.text)
        }
        // Lines deleted (or broken) in Obsidian; a note emptied, or without a task list, is left alone (NoteTasks.deleted)
        val gone = NoteTasks.listedIds(note, heading)?.let { written.keys - it }.orEmpty()
        if (differing.isEmpty() && gone.isEmpty()) return false

        val current = DayDigestLoader(context).load(date, withFullTaskText = true, withWidgetRevision = true).tasks
            .mapNotNull { task -> task.widgetRevision?.let { task.id to boxOf(task, it) } }.toMap()
        val ticks = TaskTicks.changedInObsidian(note, written, current)
        val edits = NoteTasks.changes(lines, written, current, noteModifiedMs)
        val deleted = NoteTasks.deleted(note, heading, written, current, noteModifiedMs)
        Log.i(TAG, "$date: ${differing.size} task line(s) differ from the last write, ${gone.size} gone: " +
            "${ticks.size} tick(s), ${edits.size} edit(s), ${deleted.size} delete(s) to take")
        differing.forEach { line -> Log.d(TAG, "  $line: written ${line.id?.let { written[it] }}, in BooxDay ${line.id?.let { current[it] }}") }

        val taken = mutableMapOf<String, TaskBox>()
        ticks.forEach { (id, tick) -> if (MyDayWidget.setTaskDone(context, id, tick.done, tick.revision)) taken[id] = tick }
        var added = false
        val removed = mutableSetOf<String>()
        if (deleted.isNotEmpty()) {
            val tablet = RepositoryTabletTasks(context)
            val db = AppDatabase.getDatabase(context.applicationContext)
            deleted.forEach { id ->
                val task = db.taskDao().getById(id) ?: return@forEach
                // As if cleared on the tablet: with Task Sync on, its copy in the service goes too
                if (tablet.clear(task)) removed += id
                else Log.w(TAG, "$date: task $id deleted in Obsidian, not cleared now (pen in use, or Tasks not shown yet)")
            }
            if (removed.isNotEmpty() && TaskSync.isOn(context)) runCatching { TaskSyncTriggers.afterEdit(context) }
        }
        if (edits.isNotEmpty()) {
            val tablet = RepositoryTabletTasks(context)
            val db = AppDatabase.getDatabase(context.applicationContext)
            for (edit in edits) {
                when (edit) {
                    is NoteTasks.Change.SetText -> {
                        val task = db.taskDao().getById(edit.id) ?: continue
                        if (!task.typedText.isNullOrBlank() || !task.convertedText.isNullOrBlank()) {
                            tablet.setWords(task, edit.text)
                        } else {
                            // Handwriting keeps its ink: the words correct how it was read
                            db.taskDao().setRecognizedTextById(task.id, edit.text)
                            TaskRepository(context).invalidateTaskCache(task.dayDate)
                            TaskRepository.notifyDayChangedBySync(task.dayDate)
                        }
                        taken[edit.id] = (taken[edit.id] ?: written.getValue(edit.id)).copy(text = edit.text)
                    }
                    is NoteTasks.Change.SetPriority -> {
                        tablet.setPriority(edit.id, edit.priority)
                        taken[edit.id] = (taken[edit.id] ?: written.getValue(edit.id)).copy(priority = edit.priority)
                    }
                    is NoteTasks.Change.SetDue -> {
                        if (tablet.setDueDay(edit.id, edit.due)) {
                            taken[edit.id] = (taken[edit.id] ?: written.getValue(edit.id)).copy(due = edit.due)
                        } else Log.w(TAG, "$date: due day of ${edit.id} not set now")
                    }
                    is NoteTasks.Change.Add -> {
                        var made: String? = null
                        val ok = tablet.add(date.toString(), edit.text, dueDay = edit.due, TaskExtras(edit.priority, null)) { made = it.id }
                        if (ok) {
                            made?.let { if (edit.done) tablet.setCompleted(it, true) }
                            added = true
                        } else {
                            Log.w(TAG, "$date: no row for a task typed in Obsidian (Tasks not shown yet, or the day is full)")
                        }
                    }
                }
            }
            if (TaskSync.isOn(context)) runCatching { TaskSyncTriggers.afterEdit(context) }
        }
        // Note and task agree now: as if written, so a change in BooxDay before the next write isn't
        // mistaken for the note's old state (the next write records them anyway)
        if (taken.isNotEmpty() || removed.isNotEmpty()) {
            prefs(context).edit().apply {
                taken.forEach { (id, box) -> putString("$date|$id", box.serialize()) }
                removed.forEach { remove("$date|$it") }
            }.apply()
        }
        return taken.isNotEmpty() || added || removed.isNotEmpty()
    }

    /**
     * Today's note, read when vault mode is on (BooxDay came to the front): its tasks, and its memo
     * text ([VaultNoteMemos]). When a task was taken, the note is written at once, so new tasks get
     * their ids. Never throws.
     */
    suspend fun pullToday(context: Context) {
        runCatching {
            val app = context.applicationContext
            val settings = VaultSettingsStore.read(app).takeIf { it.enabled } ?: return
            val tree = DailyNoteWriter.chosenFolder(app) ?: return
            val today = LocalDate.now()
            val path = settings.notePath(today) ?: return
            val (note, modified) = SafVault(app, tree).readWithModified(path) ?: return
            val tasksChanged = pull(app, today, note, modified, settings.tasksHeading)
            // Memo edits and lines are taken by the write itself, which then takes them out of the note
            if (tasksChanged || VaultNoteMemos.pending(app, today, note, settings.notesHeading)) DailyNotes.writeNote(app, today)
        }.onFailure { Log.w(TAG, "Couldn't take today's note's edits: ${it.message}") }
    }

    private val laterScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var later: Job? = null

    /**
     * BooxDay came to the front: today's note now, and again over the next minute when Obsidian was
     * just asked to sync. LiveSync goes on replicating after Advanced URI has brought BooxDay back,
     * so a change from another device can land in the note only after this.
     */
    fun onAppInFront(context: Context) {
        val app = context.applicationContext
        val syncing = System.currentTimeMillis() - ObsidianSync.askedAtMs(app) < 2 * 60_000L
        later?.cancel()
        later = laterScope.launch {
            pullToday(app)
            if (syncing) for (wait in listOf(5_000L, 10_000L, 15_000L, 30_000L)) {
                delay(wait)
                pullToday(app)
            }
        }
    }

    /** How [digest]'s tasks were just written to its note (tasks without a revision are left out). */
    fun remember(context: Context, digest: DayDigest) {
        val prefs = prefs(context)
        val day = digest.date.toString()
        val oldest = digest.date.minusDays(KEEP_DAYS).toString()
        prefs.edit().apply {
            // Replaces the day's tasks, and forgets days long past (ISO dates sort as text)
            prefs.all.keys.filter { it.startsWith("$day|") || it.substringBefore('|') < oldest }.forEach(::remove)
            digest.tasks.forEach { task ->
                val revision = task.widgetRevision ?: return@forEach
                putString("$day|${task.id}", boxOf(task, revision).serialize())
            }
        }.apply()
    }

    /** A task as the note shows it: box, priority and words (as DailyNoteMarkdown writes them). */
    private fun boxOf(task: DigestTask, revision: String) =
        TaskBox(task.completed, revision, task.priority, NoteTasks.normalize(task.fullText ?: task.title), task.dueDay)

    private fun written(context: Context, date: LocalDate): Map<String, TaskBox> {
        val prefix = "$date|"
        return prefs(context).all.mapNotNull { (key, value) ->
            if (!key.startsWith(prefix)) return@mapNotNull null
            (value as? String)?.let(TaskBox::parse)?.let { key.removePrefix(prefix) to it }
        }.toMap()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
