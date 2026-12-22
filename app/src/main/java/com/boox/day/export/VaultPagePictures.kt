package com.boox.day.export

import android.content.Context
import android.graphics.Bitmap
import com.boox.day.data.db.AppDatabase
import com.boox.day.diagnostics.Log
import com.boox.day.editor.ui.StartDayReviewLoader
import com.boox.day.tasksync.syncCanvasHeight
import com.boox.day.io.ExportEngine
import com.boox.day.today.DayDigest
import com.boox.day.vault.DiagramPaths
import com.boox.day.vault.PagePicture
import com.boox.day.vault.PictureMath
import com.boox.day.vault.SafVault
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException

/**
 * Pictures of the day's memo pages in the vault (Dec 2026), for the daily note to show the
 * handwriting itself ([VaultDailyNote]): the writing on plain white, cut to what is written (with a
 * margin), and with [dark] also inverted for Obsidian's dark theme ([PagePicture]).
 *
 * One file per page and theme ([DiagramPaths.memoPictureName]), written over only when the picture
 * changed: each page is drawn, and its PNG is compared with the last one written (by hash, kept on
 * this tablet), so an unchanged page sends nothing new to the vault's sync.
 */
object VaultPagePictures {
    private const val TAG = "VaultPagePictures"
    private const val PREFS = "vault_page_pictures"
    private const val MARGIN = 24

    /** Writes the pictures that changed; the page ids with a picture in the vault, to their pictures. */
    suspend fun update(context: Context, files: SafVault, digest: DayDigest, dark: Boolean): Map<String, PagePicture> {
        val engine = ExportEngine(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val folder = DiagramPaths.folder(digest.date)

        fun writeIfChanged(key: String, name: String, png: ByteArray) = writeIfChanged(prefs, files, folder, key, name, png)

        val pictures = mutableMapOf<String, PagePicture>()
        digest.memoPages.filter { it.hasInk || it.hasPicture }.forEach { page ->
            try {
                val (light, inverted) = render(engine, page.pageId, dark) ?: return@forEach
                val lightName = DiagramPaths.memoPictureName(digest.date, page.pageId)
                writeIfChanged(page.pageId, lightName, light)
                val darkName = inverted?.let {
                    DiagramPaths.memoPictureName(digest.date, page.pageId, dark = true)
                        .also { name -> writeIfChanged("${page.pageId} dark", name, it) }
                }
                pictures[page.pageId] = PagePicture(lightName, darkName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The note is still written, with the page's text
                Log.w(TAG, "No picture of page ${page.pageId}: ${e.message}")
            }
        }
        // Dec 2026: a page whose ink is gone (converted to text) takes its pictures along
        digest.memoPages.filter { !it.hasInk && !it.hasPicture }.forEach { page ->
            listOf(
                page.pageId to DiagramPaths.memoPictureName(digest.date, page.pageId),
                "${page.pageId} dark" to DiagramPaths.memoPictureName(digest.date, page.pageId, dark = true)
            ).forEach { (key, name) ->
                // The names are BooxDay's own (DiagramPaths): no file of the user's is one
                runCatching { files.delete(folder + name) }
                    .onSuccess { deleted ->
                        prefs.edit().remove(key).apply()
                        if (deleted) Log.i(TAG, "Deleted ${(folder + name).joinToString("/")}")
                    }
                    .onFailure { Log.w(TAG, "Couldn't delete ${name}: ${it.message}") }
            }
        }
        if (dark && pictures.isNotEmpty()) writeSnippet(files)
        return pictures
    }

    /**
     * Dec 2026: pictures of the day's handwritten tasks, each task's row of ink as the Tasks page shows
     * it ([StartDayReviewLoader.renderRowInk]), for its line in the note. Written only when changed, like the
     * pages' (keys "task <id>"). The task ids with a picture, to their pictures; typed tasks have none.
     */
    suspend fun updateTasks(context: Context, files: SafVault, digest: DayDigest, dark: Boolean): Map<String, PagePicture> {
        if (digest.tasks.isEmpty()) return emptyMap()
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val folder = DiagramPaths.folder(digest.date)
        val height = syncCanvasHeight(context)
        val dao = AppDatabase.getDatabase(context).taskDao()
        val pictures = mutableMapOf<String, PagePicture>()
        digest.tasks.forEach { digestTask ->
            try {
                val task = dao.getById(digestTask.id) ?: return@forEach
                val ink = StartDayReviewLoader.renderRowInk(context, task, height) ?: return@forEach
                val (light, inverted) = try {
                    val pixels = IntArray(ink.width * ink.height).also { ink.getPixels(it, 0, ink.width, 0, 0, ink.width, ink.height) }
                    png(pixels, ink.width, ink.height) to (if (dark) png(PictureMath.invert(pixels), ink.width, ink.height) else null)
                } finally {
                    ink.recycle()
                }
                val lightName = DiagramPaths.taskPictureName(digest.date, task.id)
                writeIfChanged(prefs, files, folder, "task ${task.id}", lightName, light)
                val darkName = inverted?.let {
                    DiagramPaths.taskPictureName(digest.date, task.id, dark = true)
                        .also { name -> writeIfChanged(prefs, files, folder, "task ${task.id} dark", name, it) }
                }
                pictures[task.id] = PagePicture(lightName, darkName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No picture of task ${digestTask.id}: ${e.message}")
            }
        }
        if (dark && pictures.isNotEmpty()) writeSnippet(files)
        return pictures
    }

    private fun writeIfChanged(
        prefs: android.content.SharedPreferences, files: SafVault, folder: List<String>, key: String, name: String, png: ByteArray
    ) {
        val hash = sha256(png)
        if (prefs.getString(key, null) == hash && files.exists(folder + name)) return
        files.writeBytes(folder + name, png, "image/png")
        prefs.edit().putString(key, hash).apply()
        Log.i(TAG, "Wrote ${(folder + name).joinToString("/")}")
    }

    /** The page's picture as PNG, cut to the writing, and inverted too when [dark]; null for a blank page. */
    private suspend fun render(engine: ExportEngine, pageId: String, dark: Boolean): Pair<ByteArray, ByteArray?>? {
        val page = engine.renderBitmapForPage(pageId, withPaper = false) ?: return null
        try {
            val pixels = IntArray(page.width * page.height).also { page.getPixels(it, 0, page.width, 0, 0, page.width, page.height) }
            val ink = PictureMath.inkBounds(pixels, page.width, page.height) ?: return null
            val (left, top, right, bottom) = PictureMath.withMargin(ink, page.width, page.height, MARGIN).toList()
            val width = right - left
            val height = bottom - top
            val cut = IntArray(width * height)
            for (y in 0 until height) System.arraycopy(pixels, (top + y) * page.width + left, cut, y * width, width)
            return png(cut, width, height) to (if (dark) png(PictureMath.invert(cut), width, height) else null)
        } finally {
            page.recycle()
        }
    }

    private fun png(pixels: IntArray, width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        return try {
            ByteArrayOutputStream().also { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "Picture not made" }
            }.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * The CSS snippet that shows each picture in its own theme, in the vault's Obsidian folder (only a
     * vault that has one: nothing is made for a folder Obsidian hasn't opened). Written when missing
     * or changed; the user turns it on in Obsidian.
     */
    private fun writeSnippet(files: SafVault) {
        try {
            if (!files.exists(PagePicture.SNIPPET_PATH.take(1))) return
            if (files.readText(PagePicture.SNIPPET_PATH) == PagePicture.DARK_SNIPPET) return
            files.writeBytes(PagePicture.SNIPPET_PATH, PagePicture.DARK_SNIPPET.toByteArray(), "text/css")
            Log.i(TAG, "Wrote ${PagePicture.SNIPPET_PATH.joinToString("/")}")
        } catch (e: Exception) {
            Log.w(TAG, "CSS snippet not written: ${e.message}")
        }
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
