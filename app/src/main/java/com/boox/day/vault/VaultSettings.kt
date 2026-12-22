package com.boox.day.vault

import android.content.Context
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** How the vault reaches the user's other devices once BooxDay has written to it (Dec 2026). */
enum class SyncMode {
    /** BooxDay only writes the files; something else syncs them. */
    MANUAL,

    /** Opening Obsidian lets Obsidian Sync pick up the changes. */
    OBSIDIAN_SYNC,

    /** Obsidian runs Self-hosted LiveSync's "Sync now" command (Advanced URI plugin). */
    LIVESYNC,
}

/**
 * The daily notes folder as an Obsidian vault (Dec 2026, from obsidian-calendar-memo). When
 * [enabled], the folder picked for daily notes is the vault's root: each day's note goes to
 * [folderTemplate] inside it, and BooxDay writes into the user's own Meetings and Notes sections.
 *
 * Kept on this tablet only, like the picked folder itself ([VaultSettingsStore]).
 */
data class VaultSettings(
    val enabled: Boolean = false,
    /** The note's path in the vault, with {year}, {monthFolder} and {isoDate}. */
    val folderTemplate: String = DEFAULT_TEMPLATE,
    val meetingsHeading: String = DEFAULT_MEETINGS_HEADING,
    val notesHeading: String = DEFAULT_NOTES_HEADING,
    /** Dec 2026: a section with this heading gets BooxDay's tasks; without it they stay in BooxDay's part. */
    val tasksHeading: String = DEFAULT_TASKS_HEADING,
    /** The Templater template for new notes, in the vault ("Templates/Daily.md"); blank for none. */
    val templatePath: String = "",
    /**
     * Background writes may make a missing note (from the template). Off: they wait for the user.
     * On by default since Dec 2026: a day with something new in BooxDay gets its note.
     */
    val autoCreateNotes: Boolean = true,
    /** Memo pictures also inverted, for Obsidian's dark theme ([PagePicture]). */
    val darkPictures: Boolean = false,
    val syncMode: SyncMode = SyncMode.MANUAL,
    /** The vault's name in Obsidian, for obsidian:// links; blank means the picked folder's name. */
    val vaultName: String = "",
    /**
     * LiveSync's sync command by its name as Obsidian lists it (Dec 2026: by name, Advanced URI waits
     * for the command to finish before coming back; by id it doesn't).
     */
    val liveSyncCommand: String = DEFAULT_LIVESYNC_COMMAND,
    /** Dec 2026: LiveSync's "Apply pending changes now" before and after the sync ([ObsidianSyncTrigger.APPLY_COMMAND]). */
    val liveSyncApplyPending: Boolean = true,
    /** Dec 2026: seconds Obsidian is left to finish LiveSync's replication before BooxDay comes back. */
    val liveSyncWaitSeconds: Int = 10,
) {
    /**
     * The folders and file name of [date]'s note in the vault, or null when [folderTemplate] can't
     * make a path inside the vault (empty, `..`, or not a `.md` file).
     */
    fun notePath(date: LocalDate): List<String>? {
        val rendered = folderTemplate
            .replace("{year}", date.year.toString())
            .replace("{monthFolder}", monthFolderFor(date))
            .replace("{isoDate}", date.toString())
        return vaultPath(rendered)?.takeIf { it.last().endsWith(".md", ignoreCase = true) }
    }

    /** The template's folders and file name in the vault, or null when none is set (or it isn't usable). */
    fun templateFile(): List<String>? = vaultPath(templatePath)

    /** A new note without a template: the section headings (Events, Memos, Tasks). */
    fun defaultNoteScaffold(): String =
        listOf(meetingsHeading, notesHeading, tasksHeading).joinToString("\n\n", postfix = "\n") { SectionHeading.asHeading(it) }

    /**
     * A new note for [date] (Dec 2026): [template] (the template file's text, null for none) filled
     * in by [TemplaterRenderer], with the Events, Memos and Tasks headings added at the end when the
     * template doesn't have them, so BooxDay's events, memo text and tasks have their place.
     */
    fun newNote(date: LocalDate, template: String?): String {
        val title = notePath(date)?.last()?.removeSuffix(".md") ?: date.toString()
        val rendered = template?.let { TemplaterRenderer.render(it, date, title) }
        if (rendered.isNullOrBlank()) return defaultNoteScaffold()
        val lines = rendered.lines()
        val missing = listOf(meetingsHeading, notesHeading, tasksHeading)
            .filter { heading -> lines.none { SectionHeading.matches(it, heading) } }
            .map { SectionHeading.asHeading(it) }
        if (missing.isEmpty()) return rendered
        return rendered.trimEnd() + "\n\n" + missing.joinToString("\n\n") + "\n"
    }

    companion object {
        /** The Periodic Notes layout: Periodic Notes/Daily Notes/2026/12 - December/2026-12-21.md */
        const val DEFAULT_TEMPLATE = "Periodic Notes/Daily Notes/{year}/{monthFolder}/{isoDate}.md"
        // BooxDay's own names (Dec 2026; obsidian-calendar-memo had "# 👥 Meetings" and "# 📝 Notes")
        const val DEFAULT_MEETINGS_HEADING = "# Events"
        const val DEFAULT_NOTES_HEADING = "# Memos"
        const val DEFAULT_TASKS_HEADING = "# Tasks"

        /** "Self-hosted LiveSync: Sync now", as Obsidian lists it (checked in LiveSync 1.0.57, Dec 2026). */
        const val DEFAULT_LIVESYNC_COMMAND = "Self-hosted LiveSync: Sync now"

        /** {monthFolder} for [date], e.g. "12 - December". English, like the Periodic Notes default. */
        fun monthFolderFor(date: LocalDate): String =
            // Locale.ROOT: digits stay 0-9 whatever the tablet's language
            "%02d - %s".format(Locale.ROOT, date.monthValue, date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH))

        /**
         * [path] ("a/b/c.md") as its parts, or null when it is blank or would leave the vault.
         * Leading and doubled slashes are ignored; the picker's folder is the only root there is.
         */
        internal fun vaultPath(path: String): List<String>? {
            val parts = path.replace('\\', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.isEmpty() || parts.any { it == "." || it == ".." }) return null
            return parts
        }
    }
}

/** [VaultSettings] in this tablet's own preferences (Dec 2026), beside [com.boox.day.export.DailyNoteWriter]'s folder. */
object VaultSettingsStore {
    private const val PREFS = "obsidian_vault"

    fun read(context: Context): VaultSettings {
        val p = prefs(context)
        val d = VaultSettings()
        return VaultSettings(
            enabled = p.getBoolean("enabled", d.enabled),
            folderTemplate = p.getString("folder_template", null) ?: d.folderTemplate,
            meetingsHeading = p.getString("meetings_heading", null) ?: d.meetingsHeading,
            notesHeading = p.getString("notes_heading", null) ?: d.notesHeading,
            tasksHeading = p.getString("tasks_heading", null) ?: d.tasksHeading,
            templatePath = p.getString("template_path", null) ?: d.templatePath,
            autoCreateNotes = p.getBoolean("auto_create", d.autoCreateNotes),
            darkPictures = p.getBoolean("dark_pictures", d.darkPictures),
            syncMode = p.getString("sync_mode", null)
                ?.let { name -> SyncMode.entries.firstOrNull { it.name == name } } ?: d.syncMode,
            vaultName = p.getString("vault_name", null) ?: d.vaultName,
            // New keys (Dec 2026): the command is named now, not given by id
            liveSyncCommand = p.getString("livesync_command_name", null) ?: d.liveSyncCommand,
            liveSyncApplyPending = p.getBoolean("livesync_apply_pending", d.liveSyncApplyPending),
            liveSyncWaitSeconds = p.getInt("livesync_wait_seconds", d.liveSyncWaitSeconds),
        )
    }

    fun write(context: Context, settings: VaultSettings) {
        prefs(context).edit()
            .putBoolean("enabled", settings.enabled)
            .putString("folder_template", settings.folderTemplate)
            .putString("meetings_heading", settings.meetingsHeading)
            .putString("notes_heading", settings.notesHeading)
            .putString("tasks_heading", settings.tasksHeading)
            .putString("template_path", settings.templatePath)
            .putBoolean("auto_create", settings.autoCreateNotes)
            .putBoolean("dark_pictures", settings.darkPictures)
            .putString("sync_mode", settings.syncMode.name)
            .putString("vault_name", settings.vaultName)
            .putString("livesync_command_name", settings.liveSyncCommand)
            .putBoolean("livesync_apply_pending", settings.liveSyncApplyPending)
            .putInt("livesync_wait_seconds", settings.liveSyncWaitSeconds)
            .apply()
    }

    fun update(context: Context, change: (VaultSettings) -> VaultSettings) = write(context, change(read(context)))

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
