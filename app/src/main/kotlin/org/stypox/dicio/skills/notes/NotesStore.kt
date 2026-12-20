package org.stypox.dicio.skills.notes

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Fork: plain Markdown files in a folder the user chose (so Markor, Obsidian, Syncthing etc. can
 * use them): `inbox.md` for quick notes (one timestamped line each), `trash.md` for removed items,
 * and one `<Name>.md` checklist per list.
 */
class NotesStore(private val context: Context, treeUri: Uri) {
    data class Item(val line: String, val checked: Boolean, val text: String)

    private val root: DocumentFile? = DocumentFile.fromTreeUri(context, treeUri)
    val isUsable: Boolean get() = root?.let { it.isDirectory && it.canWrite() } == true

    private val mdFiles: List<DocumentFile> by lazy {
        root?.listFiles().orEmpty().filter { it.isFile && it.name?.endsWith(".md") == true }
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
        // octet-stream keeps the name exactly as given, text/markdown may get a second extension
        return if (create) r.createFile("application/octet-stream", "$name.md") else null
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
