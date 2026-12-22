package com.boox.day.booxnotes

import android.content.Context
import android.net.Uri
import com.boox.day.diagnostics.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Boox Notes as the Notes app itself lists them: the third way BooxDay finds notes (Dec 2026), used only
 * when the `.ksync` scan and the Mail provider find none.
 *
 * Older firmware (3.5 on a Note Air, Android 10) keeps notebooks in the Notes app's private storage:
 * `.ksync` holds no notebooks, and the Mail app's provider holds only calendar-linked notes and has no
 * `pageCount` column, so BooxDay found 0 notes. The Notes app's own provider lists every notebook,
 * and the app keeps a thumbnail of each in `.noteCache/thumbnail/<noteId>.png`, which stands in for
 * a preview BooxDay can't render from `.ksync`.
 */
class BooxNotesAppSource(
    private val context: Context,
    private val thumbnailDir: String = THUMBNAIL_DIR
) {
    companion object {
        private const val TAG = "BooxNotesAppSource"

        const val AUTHORITY = "com.onyx.android.sdk.note.ContentProvider"
        const val THUMBNAIL_DIR = "/storage/emulated/0/.noteCache/thumbnail"

        /**
         * NoteModel `type` in this provider: 0 is a folder, 1 a notebook. Checked on firmware 3.5: the
         * type 0 rows have no pages and are the `parentUniqueId` of the notebooks.
         */
        private const val TYPE_FOLDER = 0
        private const val TYPE_DOCUMENT = 1

        private val noteModelUri: Uri = Uri.parse("content://$AUTHORITY/NoteModel")

        /** Boox's own thumbnail of a note, if the Notes app has made one. */
        fun thumbnailFile(uniqueId: String, thumbnailDir: String = THUMBNAIL_DIR): File? =
            File(thumbnailDir, "$uniqueId.png").takeIf { uniqueId.isNotBlank() && it.isFile }

        /**
         * Page ids from a NoteModel `pageNameList`. Boox stores `{"pageNameList":[...]}`; a bare
         * array is accepted too. Anything else gives no pages.
         */
        fun parsePageNameList(raw: String?): List<String> {
            val text = raw?.trim().orEmpty()
            if (text.isEmpty()) return emptyList()
            return try {
                val array = if (text.startsWith("[")) JSONArray(text) else JSONObject(text).optJSONArray("pageNameList")
                    ?: return emptyList()
                (0 until array.length()).map { array.optString(it).trim() }.filter { it.isNotEmpty() }.distinct()
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    fun thumbnailFile(uniqueId: String): File? = thumbnailFile(uniqueId, thumbnailDir)

    /**
     * Every notebook the Notes app lists; folders are left out. Columns differ by firmware, so all of
     * them are read and a missing one is null; the page count then comes from `pageNameList`.
     * Empty when the provider isn't there.
     */
    fun getAllNotes(): List<NoteReference> {
        val cursor = try {
            context.contentResolver.query(noteModelUri, null, null, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Notes app provider unavailable: ${e.message}")
            null
        } ?: return emptyList()

        val notes = mutableListOf<NoteReference>()
        cursor.use { c ->
            val uniqueIdIdx = c.getColumnIndex("uniqueId").takeIf { it >= 0 } ?: return emptyList()
            fun column(name: String): Int? = c.getColumnIndex(name).takeIf { it >= 0 && !c.isNull(it) }
            fun string(name: String): String? = column(name)?.let { c.getString(it) }
            fun long(name: String): Long? = column(name)?.let { c.getLong(it) }
            fun int(name: String): Int? = column(name)?.let { c.getInt(it) }

            while (c.moveToNext()) {
                val uniqueId = c.getString(uniqueIdIdx)?.takeIf { it.isNotBlank() } ?: continue
                val type = int("type") ?: TYPE_DOCUMENT
                if (type == TYPE_FOLDER) continue
                val pageNameList = string("pageNameList")

                notes.add(
                    NoteReference(
                        uniqueId = uniqueId,
                        title = string("title").orEmpty(),
                        type = type,
                        createdAt = long("createdAt"),
                        updatedAt = long("updatedAt"),
                        pageCount = int("pageCount") ?: parsePageNameList(pageNameList).size.takeIf { it > 0 },
                        pageNameList = pageNameList,
                        noteSyncStatus = int("noteSyncStatus"),
                        favorite = int("favorite"),
                        source = string("source"),
                    )
                )
            }
        }
        Log.d(TAG, "Found ${notes.size} notes from the Notes app provider")
        return notes
    }
}
