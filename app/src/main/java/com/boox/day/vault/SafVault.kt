package com.boox.day.vault

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.boox.day.export.DailyNoteWriter
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Files in the vault folder the user picked (Dec 2026), through Android's document access: the
 * vault is reached the same way as the daily notes folder, never by a file path.
 *
 * Paths are a file's folders and name inside the vault, as [VaultSettings.notePath] gives them.
 * Listing a folder through document access is slow, so the folders found are remembered (for the
 * app's life); when a remembered folder has gone, the path is looked up again. Blocking; call from
 * a background thread.
 */
class SafVault(private val context: Context, private val tree: Uri) {

    private val resolver get() = context.contentResolver

    /** The file's text, or null when there is no such file. */
    fun readText(path: List<String>): String? =
        find(path)?.let { file ->
            (resolver.openInputStream(file) ?: error("Could not read ${path.last()}")).use { it.readBytes().decodeToString() }
        }

    fun exists(path: List<String>): Boolean = find(path) != null

    /** The file's text and when it was last saved (ms), or null when there is no such file. */
    fun readWithModified(path: List<String>): Pair<String, Long>? =
        find(path)?.let { file ->
            val text = (resolver.openInputStream(file) ?: error("Could not read ${path.last()}")).use { it.readBytes().decodeToString() }
            val modified = resolver.query(file, arrayOf(DocumentsContract.Document.COLUMN_LAST_MODIFIED), null, null, null)
                ?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null } ?: 0L
            text to modified
        }

    /**
     * The file at [path], or null. A remembered folder that has gone can list as empty rather than
     * fail, so "not found" is only believed after looking the folders up again.
     */
    private fun find(path: List<String>): Uri? = retryingStaleFolders {
        fun look() = folder(path.dropLast(1), create = false)?.let { child(it, path.last()) }
        look() ?: if (forgetFolders()) look() else null
    }

    /**
     * Writes the file at [path], making its folders when needed: reads what is there, lets [update]
     * make the new content, writes it. Writes over the file itself, guarded like the daily notes
     * ([DailyNoteWriter.writeOverSafely]), so a write cut short can't lose the user's text.
     */
    fun write(path: List<String>, update: (existing: String?) -> String) = synchronized(LOCK) {
        retryingStaleFolders {
            val fileName = path.last()
            val folder = folder(path.dropLast(1), create = true)!!
            var target = child(folder, fileName)
            fun readFile() = target?.let { uri ->
                (resolver.openInputStream(uri) ?: error("Could not read $fileName")).use { it.readBytes() }
            }
            DailyNoteWriter.writeOverSafely(
                keepDir = File(context.filesDir, KEEP_DIR),
                key = "${tree.toString().hashCode().toUInt().toString(16)}-" +
                    "${path.joinToString("/").hashCode().toUInt().toString(16)}-$fileName",
                current = readFile(),
                update = update,
                readCurrent = ::readFile
            ) { bytes ->
                // application/octet-stream: providers keep the name as given (no ".txt" added)
                val doc = target ?: DocumentsContract.createDocument(resolver, folder, "application/octet-stream", fileName)
                    ?: error("The vault refused a new file")
                target = doc
                resolver.openOutputStream(doc, "wt")?.use { it.write(bytes) } ?: error("Could not write $fileName")
            }
        }
    }

    /**
     * Writes [bytes] as the file at [path] (a picture), making its folders when needed and replacing
     * a file of that name. Nothing of the user's is in such a file, so it is simply written over.
     */
    fun writeBytes(path: List<String>, bytes: ByteArray, mimeType: String) = synchronized(LOCK) {
        retryingStaleFolders {
            val fileName = path.last()
            val folder = folder(path.dropLast(1), create = true)!!
            val doc = child(folder, fileName)
                ?: DocumentsContract.createDocument(resolver, folder, mimeType, fileName)
                ?: error("The vault refused a new file")
            resolver.openOutputStream(doc, "wt")?.use { it.write(bytes) } ?: error("Could not write $fileName")
        }
    }

    /** Deletes the file at [path] (a picture BooxDay wrote, Dec 2026); false when there is none. */
    fun delete(path: List<String>): Boolean = synchronized(LOCK) {
        val doc = find(path) ?: return false
        DocumentsContract.deleteDocument(resolver, doc)
    }

    /** What is in the folder at [folders] (the vault itself when empty): names, and whether each is a folder. Empty when missing. */
    fun list(folders: List<String>): List<Pair<String, Boolean>> = retryingStaleFolders {
        val folder = folder(folders, create = false) ?: return@retryingStaleFolders emptyList()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(folder))
        resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE),
            null, null, null
        )?.use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) to (c.getString(1) == DocumentsContract.Document.MIME_TYPE_DIR)) }
        } ?: error("Could not list a vault folder")
    }

    /** The folder at [folders] (the vault itself when empty); made when [create], else null if missing. */
    private fun folder(folders: List<String>, create: Boolean): Uri? {
        var current = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        folders.forEachIndexed { i, name ->
            val key = "$tree|${folders.subList(0, i + 1).joinToString("/")}"
            current = knownFolders[key]
                ?: (child(current, name)
                    ?: if (create) DocumentsContract.createDocument(
                        resolver, current, DocumentsContract.Document.MIME_TYPE_DIR, name
                    ) ?: error("The vault refused a new folder") else return null
                    ).also { knownFolders[key] = it }
        }
        return current
    }

    /**
     * The document called [name] in [folder], or null. Shared storage doesn't tell "Daily Notes"
     * from "Daily notes" (a new "Daily Notes" would become "Daily Notes (1)"), so names match
     * whatever their case, the exact name first.
     */
    private fun child(folder: Uri, name: String): Uri? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(folder))
        var otherCase: String? = null
        resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val childName = c.getString(1)
                if (childName == name) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
                if (otherCase == null && childName.equals(name, ignoreCase = true)) otherCase = c.getString(0)
            }
        } ?: error("Could not list a vault folder")
        return otherCase?.let { DocumentsContract.buildDocumentUriUsingTree(tree, it) }
    }

    /**
     * Runs [block]; when it fails and folders were remembered for this vault (one may have been
     * moved or deleted in Obsidian since), forgets them and runs it once more.
     */
    private fun <T> retryingStaleFolders(block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        if (!forgetFolders()) throw e
        block()
    }

    /** Forgets the folders remembered for this vault; false when there were none. */
    private fun forgetFolders(): Boolean {
        val prefix = "$tree|"
        return knownFolders.keys.removeAll { it.startsWith(prefix) }
    }

    companion object {
        private const val KEEP_DIR = "vault-notes-kept"
        private val LOCK = Any()
        private val knownFolders = ConcurrentHashMap<String, Uri>()
    }
}
