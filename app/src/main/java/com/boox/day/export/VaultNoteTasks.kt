package com.boox.day.export

import android.content.Context
import com.boox.day.diagnostics.Log
import com.boox.day.today.DayDigest
import com.boox.day.today.DayDigestLoader
import com.boox.day.vault.SafVault
import com.boox.day.vault.TaskTicks
import com.boox.day.vault.VaultSettingsStore
import com.boox.day.vault.WrittenTick
import com.boox.day.widget.MyDayWidget
import java.time.LocalDate

/**
 * Tasks ticked in Obsidian, back in BooxDay (Dec 2026, [TaskTicks]): before each vault write, and
 * when BooxDay comes to the front (as after Sync Obsidian). Ticks go through the widget's path
 * ([MyDayWidget.setTaskDone]), so MainScreen and Task Sync hear of them as of a tap on the widget.
 * How each box was written is kept per day, on this tablet only.
 */
object VaultTaskTicks {
    private const val TAG = "VaultTaskTicks"
    private const val PREFS = "vault_task_ticks"
    private const val KEEP_DAYS = 62L

    /** Ticks or unticks the tasks whose box in [note] (of [date]) was changed in Obsidian; true when one changed. */
    suspend fun pull(context: Context, date: LocalDate, note: String?): Boolean {
        if (note == null) return false
        val written = written(context, date)
        // Nothing reads otherwise than written: no need to look at the tasks
        if (TaskTicks.ticksIn(note).none { (id, done) -> written[id]?.let { it.done != done } == true }) return false
        val current = DayDigestLoader(context).load(date, withWidgetRevision = true).tasks.associate { it.id to it.widgetRevision }
        var changed = false
        TaskTicks.changedInObsidian(note, written, current).forEach { (id, tick) ->
            if (MyDayWidget.setTaskDone(context, id, tick.done, tick.revision)) changed = true
        }
        if (changed) Log.i(TAG, "Took ticks from the note of $date")
        return changed
    }

    /** Today's note, read for ticks when vault mode is on (BooxDay came to the front). Never throws. */
    suspend fun pullToday(context: Context) {
        runCatching {
            val app = context.applicationContext
            val settings = VaultSettingsStore.read(app).takeIf { it.enabled } ?: return
            val tree = DailyNoteWriter.chosenFolder(app) ?: return
            val today = LocalDate.now()
            val path = settings.notePath(today) ?: return
            pull(app, today, SafVault(app, tree).readText(path))
        }.onFailure { Log.w(TAG, "Couldn't read today's note for ticks: ${it.message}") }
    }

    /** How [digest]'s boxes were just written to its note (tasks without a revision are left out). */
    fun remember(context: Context, digest: DayDigest) {
        val prefs = prefs(context)
        val day = digest.date.toString()
        val oldest = digest.date.minusDays(KEEP_DAYS).toString()
        prefs.edit().apply {
            // Replaces the day's boxes, and forgets days long past (ISO dates sort as text)
            prefs.all.keys.filter { it.startsWith("$day|") || it.substringBefore('|') < oldest }.forEach(::remove)
            digest.tasks.forEach { task ->
                val revision = task.widgetRevision ?: return@forEach
                putString("$day|${task.id}", WrittenTick(task.completed, revision).serialize())
            }
        }.apply()
    }

    private fun written(context: Context, date: LocalDate): Map<String, WrittenTick> {
        val prefix = "$date|"
        return prefs(context).all.mapNotNull { (key, value) ->
            if (!key.startsWith(prefix)) return@mapNotNull null
            (value as? String)?.let(WrittenTick::parse)?.let { key.removePrefix(prefix) to it }
        }.toMap()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
