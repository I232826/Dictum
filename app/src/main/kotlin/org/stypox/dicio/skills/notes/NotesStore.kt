package org.stypox.dicio.skills.notes

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Fork: plain Markdown files in a folder the user chose (so Markor, Obsidian, Syncthing etc. can
 * use them): `inbox.md` for quick notes (one timestamped line each), `trash.md` for removed items,
 * and one `<Name>.md` checklist per list.
 */
class NotesStore(private val context: Context, private val root: DocumentFile?) {
    data class Item(val line: String, val checked: Boolean, val text: String)

    val isUsable: Boolean get() = root?.let { it.isDirectory && it.canWrite() } == true

    private val mdFiles: MutableList<DocumentFile> by lazy {
        root?.listFiles().orEmpty()
            .filter { it.isFile && it.name?.endsWith(".md") == true }
            .toMutableList()
    }

    fun listNames(): List<String> = mdFiles
        .mapNotNull { it.name?.removeSuffix(".md") }
        .filter { it.lowercase() != INBOX && it.lowercase() != TRASH }
        .sortedBy { it.lowercase() }

    fun items(list: String): List<Item> = readLines(list).mapNotNull(::parse)

    fun recentNotes(count: Int): List<String> = readLines(INBOX)
        .filter { it.startsWith("- ") }
        .map { it.removePrefix("- ") }
        .takeLast(count)

    fun addNote(text: String) {
        val line = "- ${LocalDateTime.now().format(STAMP)} $text"
        append(INBOX, line)
        lastUndo = { removeLine(INBOX, line) }
    }

    fun addItem(list: String, text: String) {
        val line = "- [ ] $text"
        append(list, line)
        lastUndo = { removeLine(list, line) }
    }

    /** moves the line to trash.md instead of deleting it */
    fun removeItem(list: String, item: Item) {
        val trashLine = "${item.line}  <!-- aus/from $list -->"
        removeLine(list, item.line)
        append(TRASH, trashLine)
        lastUndo = {
            append(list, item.line)
            removeLine(TRASH, trashLine)
        }
    }

    // ---- file plumbing ----

    private fun file(name: String, create: Boolean): DocumentFile? {
        mdFiles.firstOrNull { it.name.equals("$name.md", ignoreCase = true) }?.let { return it }
        val r = root ?: return null
        if (!create) return null
        val path = r.uri.path
        val created = if (r.uri.scheme == "file" && path != null) {
            // plain folder: create it directly, DocumentFile would add an extension for the type
            java.io.File(path, "$name.md").let { f ->
                if (f.exists() || f.createNewFile()) DocumentFile.fromFile(f) else null
            }
        } else {
            // octet-stream keeps the name exactly as given, text/markdown may get a second extension
            r.createFile("application/octet-stream", "$name.md")
        }
        return created?.also { mdFiles.add(it) }
    }

    private fun readLines(name: String): List<String> {
        val f = file(name, create = false) ?: return emptyList()
        return context.contentResolver.openInputStream(f.uri)?.use {
            it.bufferedReader().readLines()
        }.orEmpty()
    }

    private fun write(name: String, lines: List<String>) {
        val f = file(name, create = true) ?: throw IllegalStateException("Can't create $name.md")
        context.contentResolver.openOutputStream(f.uri, "wt")?.use {
            it.write((lines.joinToString("\n") + "\n").toByteArray())
        } ?: throw IllegalStateException("Can't write $name.md")
    }

    private fun append(name: String, line: String) =
        write(name, readLines(name).dropLastWhile { it.isBlank() } + line)

    private fun removeLine(name: String, line: String) {
        val lines = readLines(name).toMutableList()
        if (lines.remove(line)) write(name, lines)
    }

    private fun parse(line: String): Item? {
        val l = line.trimStart()
        return when {
            l.startsWith("- [ ] ") -> Item(line, false, l.removePrefix("- [ ] ").trim())
            l.startsWith("- [x] ", ignoreCase = true) -> Item(line, true, l.substring(6).trim())
            l.startsWith("- ") -> Item(line, false, l.removePrefix("- ").trim())
            l.startsWith("* ") -> Item(line, false, l.removePrefix("* ").trim())
            else -> null
        }?.takeIf { it.text.isNotEmpty() }
    }

    companion object {
        /**
         * The folder chosen in the settings, else Documents/Notizen. Since Android 11 an app may
         * create and use its own files there without any permission. If that fails, a folder in
         * the app's own external storage is used.
         */
        fun open(context: Context, folderUri: String): NotesStore {
            if (folderUri.isNotEmpty()) {
                return NotesStore(context, DocumentFile.fromTreeUri(context, Uri.parse(folderUri)))
            }
            return NotesStore(context, DocumentFile.fromFile(defaultFolder(context)))
        }

        fun defaultFolder(context: Context): java.io.File {
            @Suppress("DEPRECATION")
            val documents = java.io.File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                DEFAULT_FOLDER,
            )
            if ((documents.isDirectory || documents.mkdirs()) && documents.canWrite()) {
                return documents
            }
            return java.io.File(context.getExternalFilesDir(null) ?: context.filesDir, DEFAULT_FOLDER)
                .also { it.mkdirs() }
        }

        private const val DEFAULT_FOLDER = "Notizen"
        const val INBOX = "inbox"
        const val TRASH = "trash"
        private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

        // in memory only: undoes the last change while the app process lives
        private var lastUndo: (() -> Unit)? = null

        fun undo(): Boolean {
            val undo = lastUndo ?: return false
            lastUndo = null
            undo()
            return true
        }
    }
}
