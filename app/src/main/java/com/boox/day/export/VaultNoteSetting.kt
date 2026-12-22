package com.boox.day.export

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.boox.day.ui.components.EInkToggle
import com.boox.day.ui.components.EinkSecondaryButton
import com.boox.day.ui.components.RadioOption
import com.boox.day.ui.theme.EInkTheme
import com.boox.day.vault.SafVault
import com.boox.day.vault.SyncMode
import com.boox.day.vault.VaultHealth
import com.boox.day.vault.VaultProblem
import com.boox.day.vault.VaultScanner
import com.boox.day.vault.VaultSettings
import com.boox.day.vault.VaultSettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The Daily notes card's Obsidian part (Dec 2026): the picked folder is a vault, where each day's
 * note is, and the headings of its Meetings and Notes sections. Saved as it is typed.
 */
@Composable
fun VaultNoteSetting() {
    val context = LocalContext.current
    var settings by remember { mutableStateOf(VaultSettingsStore.read(context)) }
    fun change(new: VaultSettings) {
        settings = new
        VaultSettingsStore.write(context, new)
    }

    Column(verticalArrangement = Arrangement.spacedBy(EInkTheme.Global.spacingSmall)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "The folder is an Obsidian vault: write into my own daily notes",
                fontSize = EInkTheme.Typography.bodyMedium,
                color = EInkTheme.Colors.darkGray,
                modifier = Modifier.weight(1f)
            )
            EInkToggle(checked = settings.enabled, onCheckedChange = { change(settings.copy(enabled = it)) })
        }
        if (!settings.enabled) return@Column

        Field("Daily note in the vault", settings.folderTemplate, VaultSettings.DEFAULT_TEMPLATE) {
            change(settings.copy(folderTemplate = it))
        }
        Text(
            text = settings.notePath(LocalDate.now())?.let { "Today: ${it.joinToString("/")}" }
                ?: "Not a usable path: it needs to end in .md and stay inside the vault. " +
                "Use {year}, {monthFolder} (\"12 - December\") and {isoDate} (\"2026-12-21\").",
            fontSize = EInkTheme.Typography.bodySmall,
            color = EInkTheme.Colors.primary
        )
        Field("Events heading", settings.meetingsHeading, VaultSettings.DEFAULT_MEETINGS_HEADING) {
            change(settings.copy(meetingsHeading = it))
        }
        Field("Memos heading", settings.notesHeading, VaultSettings.DEFAULT_NOTES_HEADING) {
            change(settings.copy(notesHeading = it))
        }
        Field("Tasks heading", settings.tasksHeading, VaultSettings.DEFAULT_TASKS_HEADING) {
            change(settings.copy(tasksHeading = it))
        }
        Text(
            text = "Events, memos and tasks go into the note's sections with these headings (any level, case " +
                "ignored); a note without one gets it when there is something for it. Lines you type there go back " +
                "to BooxDay, and deleting BooxDay's lines there deletes in BooxDay too.",
            fontSize = EInkTheme.Typography.bodySmall,
            color = EInkTheme.Colors.darkGray
        )
        Field("Template for new notes (Templater)", settings.templatePath, "Templates/Daily note.md") {
            change(settings.copy(templatePath = it))
        }
        Text(
            text = "A path in the vault. BooxDay fills in its dates and title (tp.date, tp.file.title) and leaves " +
                "out what only Obsidian can run. Without a template, a new note gets the three headings.",
            fontSize = EInkTheme.Typography.bodySmall,
            color = EInkTheme.Colors.darkGray
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Make a missing note when there is something to write",
                fontSize = EInkTheme.Typography.bodyMedium,
                color = EInkTheme.Colors.darkGray,
                modifier = Modifier.weight(1f)
            )
            EInkToggle(checked = settings.autoCreateNotes, onCheckedChange = { change(settings.copy(autoCreateNotes = it)) })
        }
        Text(
            text = "Events go under the Events heading, memos under Memos and tasks under Tasks; all-day events and " +
                "pages not read yet go in BooxDay's own part at the end of the note. " +
                (if (settings.autoCreateNotes) "When BooxDay writes a day on its own (Daily notes: Written for each " +
                    "day), a day without a note gets one, from the template or with the three headings."
                else "When BooxDay writes a day on its own (Daily notes: Written for each day), it only writes into " +
                    "days that already have a note.") +
                " Save Note and Write Today's Note always make a missing note.",
            fontSize = EInkTheme.Typography.bodySmall,
            color = EInkTheme.Colors.darkGray
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Memo pictures for Obsidian's dark theme too",
                fontSize = EInkTheme.Typography.bodyMedium,
                color = EInkTheme.Colors.darkGray,
                modifier = Modifier.weight(1f)
            )
            EInkToggle(checked = settings.darkPictures, onCheckedChange = { change(settings.copy(darkPictures = it)) })
        }
        if (settings.darkPictures) {
            Text(
                text = "Each page is saved twice, as written and inverted (white on black), and the note shows both. " +
                    "To see only the one for your theme, turn on the CSS snippet \"booxday-pictures\" in Obsidian " +
                    "under Settings > Appearance > CSS snippets. BooxDay puts it in the vault's .obsidian/snippets folder.",
                fontSize = EInkTheme.Typography.bodySmall,
                color = EInkTheme.Colors.darkGray
            )
        }
        Text(
            text = "BooxDay's hidden ids (%%booxday…%%) keep its lines linked to BooxDay. To keep them out of sight " +
                "while you edit, turn on the CSS snippet \"booxday-hidden-config\" in Obsidian under Settings > " +
                "Appearance > CSS snippets; BooxDay puts it in .obsidian/snippets when it is missing. The ids then " +
                "show only on the line you are editing.",
            fontSize = EInkTheme.Typography.bodySmall,
            color = EInkTheme.Colors.darkGray
        )
        VaultSync(settings, ::change)
        VaultCheck(settings, ::change)
    }
}

/**
 * How the vault is synced after BooxDay writes to it (Dec 2026, [ObsidianSync]): the mode, what it
 * needs, when it last ran, and "Sync Obsidian Now".
 */
@Composable
private fun VaultSync(settings: VaultSettings, change: (VaultSettings) -> Unit) {
    val context = LocalContext.current
    // Read again when BooxDay comes back from Obsidian
    var resumed by remember { mutableStateOf(0) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumed++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Text(text = "Sync", fontSize = EInkTheme.Typography.bodyMedium, fontWeight = FontWeight.Medium, color = EInkTheme.Colors.darkGray)
    listOf(
        SyncMode.MANUAL to "Not from BooxDay (another app syncs the folder)",
        SyncMode.OBSIDIAN_SYNC to "Obsidian Sync",
        SyncMode.LIVESYNC to "Self-hosted LiveSync"
    ).forEach { (mode, label) ->
        RadioOption(label = label, isSelected = settings.syncMode == mode, onClick = { change(settings.copy(syncMode = mode)) })
    }
    if (settings.syncMode == SyncMode.MANUAL) return

    val folderName = ObsidianSync.vaultName(context, settings.copy(vaultName = ""))
    Field("Vault name in Obsidian", settings.vaultName, folderName.ifEmpty { "My vault" }) {
        change(settings.copy(vaultName = it))
    }
    if (settings.syncMode == SyncMode.LIVESYNC) {
        Field("LiveSync command (its name in Obsidian)", settings.liveSyncCommand, VaultSettings.DEFAULT_LIVESYNC_COMMAND) {
            change(settings.copy(liveSyncCommand = it))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Also apply LiveSync's pending changes, before and after the sync",
                fontSize = EInkTheme.Typography.bodyMedium,
                color = EInkTheme.Colors.darkGray,
                modifier = Modifier.weight(1f)
            )
            EInkToggle(checked = settings.liveSyncApplyPending, onCheckedChange = { change(settings.copy(liveSyncApplyPending = it)) })
        }
        Field("Seconds Obsidian gets to finish the sync (0-120)", settings.liveSyncWaitSeconds.toString(), "10") { typed ->
            typed.trim().toIntOrNull()?.let { change(settings.copy(liveSyncWaitSeconds = it.coerceIn(0, 120))) }
        }
    }
    Text(
        text = when (settings.syncMode) {
            SyncMode.LIVESYNC -> "BooxDay opens Obsidian, which runs LiveSync's \"Sync now\" and comes back to BooxDay " +
                "once it is done. Needs the Advanced URI plugin in Obsidian. The command is found by its name as " +
                "Obsidian's command list shows it; with LiveSync in another language, type that name here."
            else -> "BooxDay opens Obsidian, and Obsidian Sync sends the changes while it is open."
        } + " This happens after Write Today's Note and Markdown export, and with Sync Obsidian Now; not after the " +
            "updates BooxDay makes on its own.",
        fontSize = EInkTheme.Typography.bodySmall,
        color = EInkTheme.Colors.darkGray
    )
    val use24Hour = com.boox.day.data.datastore.GlobalAppSettings.current.timeFormat ==
        com.boox.day.data.datastore.AppSettings.TimeFormat.TwentyFourHour
    Text(
        text = resumed.let { ObsidianSync.statusText(context, settings.syncMode, use24Hour) },
        fontSize = EInkTheme.Typography.bodySmall,
        color = EInkTheme.Colors.primary
    )
    EinkSecondaryButton(
        text = "Sync Obsidian Now",
        onClick = {
            ObsidianSync.syncNow(context)
            resumed++
        },
        modifier = Modifier.fillMaxWidth()
    )
}

/**
 * The vault check (Dec 2026, [VaultScanner]): run a moment after the settings stop changing, so
 * a wrong path or heading shows while it is typed, with the fix the user's notes suggest.
 */
@Composable
private fun VaultCheck(settings: VaultSettings, change: (VaultSettings) -> Unit) {
    val context = LocalContext.current
    var health by remember { mutableStateOf<VaultHealth?>(null) }
    var checking by remember { mutableStateOf(false) }
    LaunchedEffect(settings.folderTemplate, settings.meetingsHeading, settings.notesHeading, settings.templatePath) {
        delay(800)
        val tree = DailyNoteWriter.chosenFolder(context) ?: return@LaunchedEffect
        checking = true
        health = withContext(Dispatchers.IO) {
            runCatching { VaultScanner(SafVault(context, tree), settings).scan() }.getOrNull()
        }
        checking = false
    }

    @Composable
    fun line(text: String) {
        Text(text = text, fontSize = EInkTheme.Typography.bodySmall, color = EInkTheme.Colors.primary)
    }
    @Composable
    fun fix(label: String, apply: () -> Unit) =
        EinkSecondaryButton(text = label, onClick = apply, modifier = Modifier.fillMaxWidth())

    Text(text = "Vault check", fontSize = EInkTheme.Typography.bodyMedium, fontWeight = FontWeight.Medium, color = EInkTheme.Colors.darkGray)
    val result = health
    when {
        checking && result == null -> line("Checking the vault…")
        result == null -> line("The vault couldn't be read. Choose the folder again.")
        result.healthy -> line("Found ${result.notesChecked} recent daily notes, with both headings.")
        else -> result.problems.forEach { problem ->
            when (problem) {
                VaultProblem.PathUnusable -> line("The note path can't be used (see above).")
                is VaultProblem.NoNotes -> {
                    line("No daily note at this path in the last ${problem.daysChecked} days.")
                    if (problem.recommendedTemplate != null) {
                        line("There is one at ${problem.example}.")
                        fix("Use ${problem.recommendedTemplate}") { change(settings.copy(folderTemplate = problem.recommendedTemplate)) }
                    }
                }
                is VaultProblem.HeadingNotFound -> {
                    val (what, goes) = when (problem.section) {
                        VaultProblem.Section.MEETINGS -> "Events" to "events"
                        VaultProblem.Section.NOTES -> "Memos" to "memos"
                    }
                    line("None of the last ${result.notesChecked} notes has the $what heading \"${problem.configured}\". " +
                        "BooxDay adds it to a note when it writes $goes there; if your notes use another heading, use that one.")
                    problem.recommended?.let { heading ->
                        fix("Use \"$heading\"") {
                            change(
                                if (problem.section == VaultProblem.Section.MEETINGS) settings.copy(meetingsHeading = heading)
                                else settings.copy(notesHeading = heading)
                            )
                        }
                    }
                }
                is VaultProblem.TemplateNotFound ->
                    line("The template \"${problem.path}\" isn't in the vault, so new notes get only the two headings.")
            }
        }
    }
    if (checking && result != null) line("Checking again…")
}

/** A labelled one-line text field, as in the CalDAV sign-in form. */
@Composable
private fun Field(label: String, value: String, hint: String, onChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, fontSize = EInkTheme.TextField.labelFontSize, fontWeight = FontWeight.Medium, color = EInkTheme.TextField.labelColor)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(EInkTheme.Global.touchTarget)
                .border(1.dp, EInkTheme.Colors.darkGray)
                .background(EInkTheme.Colors.white)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(fontSize = EInkTheme.Typography.bodyMedium, color = EInkTheme.Colors.primary),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, autoCorrectEnabled = false),
                decorationBox = { inner ->
                    if (value.isEmpty()) Text(hint, fontSize = EInkTheme.Typography.bodyMedium, color = EInkTheme.Colors.gray)
                    inner()
                }
            )
        }
    }
}
