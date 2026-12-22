package com.boox.day.vault

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * The vault settings (Dec 2026): where a day's note goes in the vault, and that the settings
 * survive being stored. Robolectric for the preferences.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VaultSettingsTest {

    private val day = LocalDate.of(2026, 6, 17)

    @Test
    fun `the default template gives the Periodic Notes path`() {
        assertEquals(
            listOf("Periodic Notes", "Daily Notes", "2026", "06 - June", "2026-06-17.md"),
            VaultSettings().notePath(day)
        )
    }

    @Test
    fun `a custom template is split into folders and ignores stray slashes`() {
        assertEquals(listOf("Journal", "2026-06-17.md"), VaultSettings(folderTemplate = "/Journal//{isoDate}.md").notePath(day))
        assertEquals(listOf("2026-06-17.md"), VaultSettings(folderTemplate = "{isoDate}.md").notePath(day))
    }

    @Test
    fun `a template that leaves the vault or isn't a Markdown file gives no path`() {
        assertNull(VaultSettings(folderTemplate = "../{isoDate}.md").notePath(day))
        assertNull(VaultSettings(folderTemplate = "Daily/{isoDate}").notePath(day))
        assertNull(VaultSettings(folderTemplate = "  ").notePath(day))
    }

    @Test
    fun `month folder names stay English with two digits`() {
        assertEquals("12 - December", VaultSettings.monthFolderFor(LocalDate.of(2026, 12, 1)))
    }

    @Test
    fun `template file is a vault path, or null when blank`() {
        assertEquals(listOf("Templates", "Daily.md"), VaultSettings(templatePath = "Templates/Daily.md").templateFile())
        assertNull(VaultSettings().templateFile())
    }

    @Test
    fun `scaffold writes the headings as Markdown headings`() {
        assertEquals("# Meetings\n\n## Notes\n\n# Tasks\n", VaultSettings(meetingsHeading = "Meetings", notesHeading = "## Notes").defaultNoteScaffold())
    }

    @Test
    fun `settings survive being stored`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        assertEquals(VaultSettings(), VaultSettingsStore.read(context))

        val changed = VaultSettings(
            enabled = true, folderTemplate = "Daily/{isoDate}.md", meetingsHeading = "Agenda", notesHeading = "Log",
            templatePath = "Templates/Daily.md", autoCreateNotes = true, syncMode = SyncMode.LIVESYNC,
            vaultName = "Sam", liveSyncCommand = "Sync: now", darkPictures = true
        )
        VaultSettingsStore.write(context, changed)
        assertEquals(changed, VaultSettingsStore.read(context))
    }
}
