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
import com.boox.day.ui.theme.EInkTheme
import com.boox.day.vault.VaultSettings
import com.boox.day.vault.VaultSettingsStore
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
        Field("Meetings heading", settings.meetingsHeading, VaultSettings.DEFAULT_MEETINGS_HEADING) {
            change(settings.copy(meetingsHeading = it))
        }
        Field("Notes heading", settings.notesHeading, VaultSettings.DEFAULT_NOTES_HEADING) {
            change(settings.copy(notesHeading = it))
        }
        Field("Template for new notes (Templater)", settings.templatePath, "Templates/Daily note.md") {
            change(settings.copy(templatePath = it))
        }
        Text(
            text = "A path in the vault. BooxDay fills in its dates and title (tp.date, tp.file.title) and leaves " +
                "out what only Obsidian can run. Without a template, a new note gets the two headings.",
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
            text = "Events are added under Meetings and memo text under Notes; tasks and the rest go in BooxDay's " +
                "own part at the end of the note. " +
                (if (settings.autoCreateNotes) "A day without a note gets one from the template."
                else "BooxDay only writes into days that already have a note; Write Today's Note makes today's."),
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
    }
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
