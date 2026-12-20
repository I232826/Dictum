package org.stypox.dicio.skills.notes

import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.AlwaysWorstScore
import org.dicio.skill.skill.Score
import org.dicio.skill.skill.SkillInfo
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.dicio.skill.standard.StandardRecognizerSkill
import org.stypox.dicio.sentences.Sentences.Notes
import org.stypox.dicio.sentences.Sentences.UtilYesNo
import org.stypox.dicio.skills.notes.NameMatcher.Match
import org.stypox.dicio.skills.notes.NotesInfo.notesDataStore

/**
 * Fork: "notiere ...", "setz Milch auf die Einkaufsliste", "was steht auf der Einkaufsliste",
 * "streich Milch von der Einkaufsliste", "zeig meine Notizen", "mach das rückgängig".
 * List and item names are matched loosely; when unsure it asks yes/no first.
 */
class NotesSkill(
    correspondingSkillInfo: SkillInfo,
    data: StandardRecognizerData<Notes>,
    private val yesNo: StandardRecognizerData<UtilYesNo>,
) : StandardRecognizerSkill<Notes>(correspondingSkillInfo, data) {

    override fun score(ctx: SkillContext, input: String): Pair<Score, Notes> {
        val result = super.score(ctx, input)
        // "zeig mir X" / "read X" only for lists, so other skills keep "zeig mir das Wetter"
        val read = result.second as? Notes.Read
        if (read != null) {
            val list = read.list.orEmpty().lowercase()
            if (!list.contains("list") || NameMatcher.key(list) in OVERVIEW_WORDS) {
                return Pair(AlwaysWorstScore, result.second)
            }
        }
        return result
    }

    override suspend fun generateOutput(ctx: SkillContext, inputData: Notes): SkillOutput {
        val uri = ctx.android.notesDataStore.data.first().folderUri
        if (uri.isEmpty()) return NotesOutput.NoFolder
        return withContext(Dispatchers.IO) {
            try {
                val store = NotesStore(ctx.android, Uri.parse(uri))
                if (!store.isUsable) NotesOutput.FolderUnusable else handle(store, inputData)
            } catch (e: Exception) {
                Log.e(TAG, "Notes failed", e)
                NotesOutput.FolderUnusable
            }
        }
    }

    private fun handle(store: NotesStore, input: Notes): SkillOutput = when (input) {
        is Notes.Note -> {
            val text = input.text?.trim().orEmpty()
            if (text.isEmpty()) {
                NotesOutput.Empty
            } else {
                store.addNote(text)
                NotesOutput.Saved(text)
            }
        }

        is Notes.Add -> {
            val item = cleanItem(input.item)
            if (item.isEmpty()) NotesOutput.Empty
            else withList(store, input.list, createIfMissing = true) { list ->
                store.addItem(list, item)
                NotesOutput.Added(item, list)
            }
        }

        is Notes.Read -> withList(store, input.list) { list ->
            val open = store.items(list).filter { !it.checked }.map { it.text }
            NotesOutput.ListContents(list, open)
        }

        is Notes.Remove -> withList(store, input.list) { list ->
            val spoken = cleanItem(input.item)
            val items = store.items(list)
            when (val m = NameMatcher.resolve(spoken, items.map { it.text })) {
                is Match.Close -> remove(store, list, items.first { it.text == m.name })
                is Match.Maybe -> NotesOutput.Confirm(
                    NotesOutput.Confirm.Kind.ITEM, m.name, yesNo
                ) { remove(store, list, items.first { it.text == m.name }) }
                Match.None -> NotesOutput.ItemNotFound(spoken, list)
            }
        }

        is Notes.ShowNotes -> NotesOutput.Overview(
            lists = store.listNames().map { it to store.items(it).count { i -> !i.checked } },
            recentNotes = store.recentNotes(RECENT_NOTES),
        )

        is Notes.Undo -> if (NotesStore.undo()) NotesOutput.Undone else NotesOutput.NothingToUndo
    }

    private fun remove(store: NotesStore, list: String, item: NotesStore.Item): SkillOutput {
        store.removeItem(list, item)
        return NotesOutput.Removed(item.text, list)
    }

    /** acts on the list if the name is close, asks if unsure, offers to create it if unknown */
    private fun withList(
        store: NotesStore,
        spokenList: String?,
        createIfMissing: Boolean = false,
        action: (String) -> SkillOutput,
    ): SkillOutput {
        val spoken = cleanListName(spokenList)
        val names = store.listNames()
        return when (val m = NameMatcher.resolve(spoken, names)) {
            is Match.Close -> action(m.name)
            is Match.Maybe -> NotesOutput.Confirm(NotesOutput.Confirm.Kind.LIST, m.name, yesNo) {
                action(m.name)
            }
            Match.None -> if (createIfMissing && spoken.isNotEmpty()) {
                NotesOutput.Confirm(NotesOutput.Confirm.Kind.CREATE, spoken, yesNo) {
                    action(spoken)
                }
            } else {
                NotesOutput.ListNotFound(spoken, names)
            }
        }
    }

    companion object {
        private val TAG = NotesSkill::class.simpleName
        private const val RECENT_NOTES = 5
        private val OVERVIEW_WORDS = setOf("", "notiz", "notizen", "note", "notes")
        private val LEADING_WORDS = Regex(
            "^((die|der|den|das|meine|meiner|unsere|unserer|my|the|our)\\s+)+",
            RegexOption.IGNORE_CASE,
        )
        private val TRAILING_WORDS = Regex(
            "\\s+(hinzu|drauf|runter|raus|weg|vor|please|bitte)$",
            RegexOption.IGNORE_CASE,
        )
        private val BAD_FILE_CHARS = Regex("[\\\\/:*?\"<>|]")

        /** "die Einkaufsliste" -> "Einkaufsliste", "my shopping list" -> "Shopping list" */
        fun cleanListName(spoken: String?): String = spoken.orEmpty().trim()
            .replace(LEADING_WORDS, "")
            .replace(TRAILING_WORDS, "")
            .replace(BAD_FILE_CHARS, "")
            .trim()
            .replaceFirstChar { it.uppercase() }

        fun cleanItem(spoken: String?): String = spoken.orEmpty().trim()
            .replace(TRAILING_WORDS, "")
            .trim()
            .replaceFirstChar { it.uppercase() }
    }
}
