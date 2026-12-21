package com.boox.day.vault

import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.boox.day.export.DailyNoteWriter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * [SafVault] on a real tablet (Dec 2026), in the folder picked under Preferences > Daily notes (the
 * vault). Skipped when no folder is picked. Reads the day's note at the template given as the
 * instrumentation argument `vaultTemplate` (default [VaultSettings.DEFAULT_TEMPLATE]); writes only
 * in a test folder, which it deletes.
 */
@RunWith(AndroidJUnit4::class)
class SafVaultLiveTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()
    private lateinit var tree: Uri
    private lateinit var vault: SafVault

    @Before
    fun setUp() {
        val chosen = DailyNoteWriter.chosenFolder(context)
        assumeTrue("Pick the vault under Preferences > Daily notes first", chosen != null)
        tree = chosen!!
        vault = SafVault(context, tree)
        deleteTestFolder()
    }

    @After
    fun tearDown() {
        if (::tree.isInitialized) deleteTestFolder()
    }

    @Test
    fun readsTheDaysNoteAtTheTemplatePath() {
        // Spaces in an am instrument argument are hard to pass through adb shell: "%20" stands for one
        val template = args.getString("vaultTemplate")?.replace("%20", " ")
        Log.i(TAG, "template argument: $template")
        val settings = VaultSettings(folderTemplate = template ?: VaultSettings.DEFAULT_TEMPLATE)
        val date = args.getString("vaultDate")?.let(LocalDate::parse) ?: LocalDate.now()
        val path = settings.notePath(date)!!

        val text = timed("read ${path.joinToString("/")}") { vault.readText(path) }
        val again = timed("read again (folders remembered)") { vault.readText(path) }

        assertTrue("No note at ${path.joinToString("/")}", text != null)
        assertEquals(text, again)
        Log.i(TAG, "meetings=${parseMeetingsSection(text!!, settings.meetingsHeading)} notes=${parseNotesSection(text, settings.notesHeading)}")
    }

    @Test
    fun makesFoldersWritesAndUpdates() {
        val path = listOf(TEST_FOLDER, "2026", "12 - December", "2026-12-21.md")
        assertNull(vault.readText(path))
        assertFalse(vault.exists(path))

        timed("first write") { vault.write(path) { existing -> assertNull(existing); "# 👥 Meetings\n\n# 📝 Notes\n" } }
        timed("second write") {
            vault.write(path) { existing ->
                appendNoteLines(existing!!, listOf("- from the live test"), VaultSettings.DEFAULT_NOTES_HEADING)!!
            }
        }

        assertEquals("# 👥 Meetings\n\n# 📝 Notes\n- from the live test\n", vault.readText(path))
        // One file of that name: an existing file was written over, not "2026-12-21 (1).md" added
        assertEquals(listOf("2026-12-21.md"), childNames(path.dropLast(1)))
    }

    @Test
    fun copesWithRememberedFoldersDeletedOutsideBooxDay() {
        val path = listOf(TEST_FOLDER, "sub", "note.md")
        vault.write(path) { "one" }
        assertEquals("one", vault.readText(path))

        // As if the folder was deleted in Obsidian: the remembered folders are now gone
        deleteTestFolder()
        assertNull(vault.readText(path))
        vault.write(path) { existing -> assertNull(existing); "two" }
        assertEquals("two", vault.readText(path))
    }

    @Test
    fun makesANewNoteFromTheTemplate() {
        // The template given as `vaultNoteTemplate` (read only), or none
        val template = args.getString("vaultNoteTemplate")?.replace("%20", " ") ?: ""
        val settings = VaultSettings(enabled = true, folderTemplate = "$TEST_FOLDER/{isoDate}.md", templatePath = template)
        val date = LocalDate.of(2026, 12, 22)
        val digest = com.boox.day.today.DayDigest(date, emptyList(), emptyList(), 0)

        kotlinx.coroutines.runBlocking {
            com.boox.day.export.DailyNotes.writeVaultNote(context, digest, settings, use24Hour = true, createMissing = true)
        }

        val note = vault.readText(settings.notePath(date)!!)
        Log.i(TAG, "new note from '$template':\n$note")
        val expected = settings.newNote(date, settings.templateFile()?.let { vault.readText(it) })
        assertEquals(expected, note)
        assertTrue(note!!.contains("# 👥 Meetings") && note.contains("# 📝 Notes"))
    }

    @Test
    fun checksTheVault() {
        // Read only: the settings in use on the tablet, then the default path (wrong for most vaults)
        val inUse = VaultSettingsStore.read(context)
        val health = timed("check with the settings in use") { VaultScanner(vault, inUse).scan() }
        Log.i(TAG, "in use (${inUse.folderTemplate}): $health")

        val wrongPath = inUse.copy(folderTemplate = VaultSettings.DEFAULT_TEMPLATE)
        val lost = timed("check with the default path") { VaultScanner(vault, wrongPath).scan() }
        Log.i(TAG, "default path: $lost")
        assertTrue(lost.problems.first() is VaultProblem.NoNotes)
    }

    @Test
    fun findsFoldersAndFilesWhateverTheirCase() {
        vault.write(listOf(TEST_FOLDER, "Daily notes", "note.md")) { "one" }

        // "Daily Notes" is the same folder on shared storage: no "Daily Notes (1)" beside it
        assertEquals("one", vault.readText(listOf(TEST_FOLDER, "Daily Notes", "Note.md")))
        vault.write(listOf(TEST_FOLDER, "Daily Notes", "note.md")) { existing -> assertEquals("one", existing); "two" }
        assertEquals(listOf("Daily notes"), childNames(listOf(TEST_FOLDER)))
        assertEquals("two", vault.readText(listOf(TEST_FOLDER, "Daily notes", "note.md")))
    }

    private fun <T> timed(what: String, block: () -> T): T {
        val start = System.nanoTime()
        return block().also { Log.i(TAG, "$what: ${(System.nanoTime() - start) / 1_000_000} ms") }
    }

    private fun childNames(folders: List<String>): List<String> {
        var id = DocumentsContract.getTreeDocumentId(tree)
        for (name in folders) id = children(id).first { it.second == name }.first
        return children(id).map { it.second }
    }

    private fun children(folderId: String): List<Pair<String, String>> =
        context.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )!!.use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) } }

    private fun deleteTestFolder() {
        children(DocumentsContract.getTreeDocumentId(tree)).filter { it.second == TEST_FOLDER }.forEach { (id, _) ->
            DocumentsContract.deleteDocument(context.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, id))
        }
    }

    private companion object {
        const val TAG = "SafVaultLiveTest"
        const val TEST_FOLDER = "BooxDay SafVault test"
    }
}
