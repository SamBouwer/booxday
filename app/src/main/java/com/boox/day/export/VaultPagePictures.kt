package com.boox.day.export

import android.content.Context
import android.graphics.Bitmap
import com.boox.day.diagnostics.Log
import com.boox.day.io.ExportEngine
import com.boox.day.today.DayDigest
import com.boox.day.vault.DiagramPaths
import com.boox.day.vault.SafVault
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException

/**
 * Pictures of the day's memo pages in the vault (Dec 2026), for the daily note to show the
 * handwriting itself ([VaultDailyNote]). One file per page ([DiagramPaths.memoPictureName]), written
 * over only when the picture changed: each page is drawn, and its PNG is compared with the last one
 * written (by hash, kept on this tablet), so an unchanged page sends nothing new to the vault's sync.
 */
object VaultPagePictures {
    private const val TAG = "VaultPagePictures"
    private const val PREFS = "vault_page_pictures"

    /** Writes the pictures that changed; the page ids with a picture in the vault, to their file names. */
    suspend fun update(context: Context, files: SafVault, digest: DayDigest): Map<String, String> {
        val engine = ExportEngine(context)
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val names = mutableMapOf<String, String>()
        digest.memoPages.filter { it.hasInk || it.hasPicture }.forEach { page ->
            val name = DiagramPaths.memoPictureName(digest.date, page.pageId)
            val path = DiagramPaths.folder(digest.date) + name
            try {
                val png = render(engine, page.pageId) ?: return@forEach
                val hash = sha256(png)
                if (prefs.getString(page.pageId, null) != hash || !files.exists(path)) {
                    files.writeBytes(path, png, "image/png")
                    prefs.edit().putString(page.pageId, hash).apply()
                    Log.i(TAG, "Wrote ${path.joinToString("/")}")
                }
                names[page.pageId] = name
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The note is still written, with the page's text
                Log.w(TAG, "No picture of page ${page.pageId}: ${e.message}")
            }
        }
        return names
    }

    private suspend fun render(engine: ExportEngine, pageId: String): ByteArray? {
        val bitmap = engine.renderBitmapForPage(pageId) ?: return null
        return try {
            ByteArrayOutputStream().also { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "Picture not made" }
            }.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
