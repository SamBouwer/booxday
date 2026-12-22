package com.boox.day.booxnotes

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.boox.day.data.db.BooxNoteIndex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import java.io.File

/**
 * Firmware 3.5 (Note Air, Android 10) keeps notebooks in the Notes app: its provider has no `pageCount`
 * column, stores `pageNameList` as an object and lists folders too, and the app keeps a thumbnail per note.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BooxNotesAppSourceTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val firmware35Columns = arrayOf(
        "uniqueId", "title", "type", "createdAt", "updatedAt", "pageNameList", "noteSyncStatus", "favorite", "source"
    )

    private fun row(id: String, title: String?, type: Int, vararg pages: String): Array<Any?> = arrayOf(
        id, title, type, 1610826625218L, 1724845117963L,
        if (pages.isEmpty()) null else """{"pageNameList":[${pages.joinToString(",") { "\"$it\"" }}]}""",
        1, 0, "Local"
    )

    class FakeProvider(private val columns: Array<String>, private val rows: List<Array<Any?>>) : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
            projection?.forEach { require(it in columns) { "no such column: $it" } }
            return MatrixCursor(columns).apply { rows.forEach { addRow(it) } }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    }

    private fun source() = BooxNotesAppSource(ApplicationProvider.getApplicationContext(), folder.root.path)

    @Test
    fun notebooksAreFoundAndFoldersLeftOut() {
        ShadowContentResolver.registerProviderInternal(
            BooxNotesAppSource.AUTHORITY,
            FakeProvider(
                firmware35Columns,
                listOf(
                    row("daily", "Daily Thoughts", 1, "p1", "p2"),
                    row("sam", "Sam", 0),
                    row("untitled", null, 1, "p3"),
                )
            )
        )

        val found = source().getAllNotes().associateBy { it.uniqueId }

        assertEquals(setOf("daily", "untitled"), found.keys)
        assertEquals("Daily Thoughts", found.getValue("daily").title)
        assertEquals(2, found.getValue("daily").pageCount)
        assertEquals("", found.getValue("untitled").title)
    }

    @Test
    fun noProviderMeansNoNotes() {
        assertTrue(source().getAllNotes().isEmpty())
    }

    @Test
    fun pageNameListIsReadInBothShapes() {
        assertEquals(listOf("a", "b"), BooxNotesAppSource.parsePageNameList("""{"pageNameList":["a","b","a"]}"""))
        assertEquals(listOf("a"), BooxNotesAppSource.parsePageNameList("""["a", " "]"""))
        assertTrue(BooxNotesAppSource.parsePageNameList(null).isEmpty())
        assertTrue(BooxNotesAppSource.parsePageNameList("not json").isEmpty())
    }

    @Test
    fun thumbnailIsFoundByNoteId() {
        val png = File(folder.root, "daily.png").apply { writeBytes(byteArrayOf(1)) }

        assertEquals(png, source().thumbnailFile("daily"))
        assertNull(source().thumbnailFile("other"))
        assertNull(source().thumbnailFile(""))
    }

    private fun note(id: String) = BooxNoteIndex(id, "Daily Thoughts", "2024-08-28", 1L, 2, """["p1","p2"]""", 1L, 1L)

    private fun writeThumbnail(id: String) {
        val bitmap = Bitmap.createBitmap(50, 65, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        File(folder.root, "$id.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theBooxThumbnailStandsInForTheFirstPage() = runBlocking {
        writeThumbnail("daily")
        val coordinator = BooxNotePreviewCoordinator(ksyncBase = folder.newFolder("ksync").path, thumbnailDir = folder.root.path)

        val first = coordinator.loadPreview(note("daily"), 0) as BooxNotePreviewResult.ImagePreview
        assertEquals(BooxPreviewSource.BOOX_THUMBNAIL, first.source)
        assertEquals(50, first.bitmap.width)
        assertEquals(2, first.totalPages)

        // Boox keeps one thumbnail per note, so later pages stay without a preview
        assertTrue(coordinator.loadPreview(note("daily"), 1) is BooxNotePreviewResult.Unavailable)
    }

    @Test
    fun noThumbnailMeansNoPreview() = runBlocking {
        val coordinator = BooxNotePreviewCoordinator(ksyncBase = folder.newFolder("ksync").path, thumbnailDir = folder.root.path)

        assertTrue(coordinator.loadPreview(note("daily"), 0) is BooxNotePreviewResult.Unavailable)
    }
}
