package org.stypox.dicio.skills.notes

import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.InteractionPlan
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.stypox.dicio.R
import org.stypox.dicio.io.graphical.Body
import org.stypox.dicio.io.graphical.Headline
import org.stypox.dicio.io.graphical.HeadlineSpeechSkillOutput
import org.stypox.dicio.sentences.Sentences.UtilYesNo
import org.stypox.dicio.util.RecognizeYesNoSkill
import org.stypox.dicio.util.getString

/** Fork: what the notes skill says and shows. */
sealed interface NotesOutput : SkillOutput {
    /** a single spoken line, also shown as the headline */
    sealed interface Simple : NotesOutput, HeadlineSpeechSkillOutput

    data object NoFolder : Simple {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_notes_no_folder)
    }

    data object FolderUnusable : Simple {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_notes_folder_unusable)
    }

    data object Empty : Simple {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_notes_empty)
    }

    data class Saved(val text: String) : Simple {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_notes_saved, text)
    }

    data class Added(val item: String, val list: String) : Simple {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_notes_added, item, list)
    }

    data class Removed(val item: String, val list: String) : Simple {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_notes_removed, item, list)
    }

    data class ItemNotFound(val item: String, val list: String) : Simple {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_notes_item_not_found, item, list)
    }

    data class ListNotFound(val list: String, val names: List<String>) : Simple {
        override fun getSpeechOutput(ctx: SkillContext) = if (names.isEmpty()) {
            ctx.getString(R.string.skill_notes_list_not_found_none, list)
        } else {
            ctx.getString(R.string.skill_notes_list_not_found, list, names.joinToString(", "))
        }
    }

    data object Undone : Simple {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_notes_undone)
    }

    data object NothingToUndo : Simple {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_notes_nothing_to_undo)
    }

    data object Declined : Simple {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_notes_ok)
    }

    data class ListContents(val list: String, val items: List<String>) : NotesOutput {
        override fun getSpeechOutput(ctx: SkillContext) = if (items.isEmpty()) {
            ctx.getString(R.string.skill_notes_list_empty, list)
        } else {
            ctx.getString(R.string.skill_notes_list_contents, list, items.joinToString(", "))
        }

        @Composable
        override fun GraphicalOutput(ctx: SkillContext) {
            Column {
                Headline(text = list)
                Spacer(modifier = Modifier.height(4.dp))
                if (items.isEmpty()) {
                    Body(text = getSpeechOutput(ctx))
                } else {
                    items.forEach { Body(text = "☐ $it") }
                }
            }
        }
    }

    /** "zeig meine Notizen": each list with its open items, plus the latest quick notes */
    data class Overview(
        val lists: List<Pair<String, Int>>,
        val recentNotes: List<String>,
    ) : NotesOutput {
        override fun getSpeechOutput(ctx: SkillContext) = if (lists.isEmpty()) {
            ctx.getString(R.string.skill_notes_overview_empty, recentNotes.size)
        } else {
            ctx.getString(
                R.string.skill_notes_overview,
                lists.size,
                lists.joinToString(", ") { it.first },
                recentNotes.size,
            )
        }

        @Composable
        override fun GraphicalOutput(ctx: SkillContext) {
            Column {
                Headline(text = ctx.getString(R.string.skill_name_notes))
                Spacer(modifier = Modifier.height(4.dp))
                lists.forEach { (name, open) -> Body(text = "📋 $name ($open)") }
                if (recentNotes.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    recentNotes.forEach { Body(text = "📝 $it") }
                }
            }
        }
    }

    /** asks yes/no, then runs [onYes] */
    class Confirm(
        private val kind: Kind,
        private val name: String,
        private val yesNo: StandardRecognizerData<UtilYesNo>,
        private val onYes: () -> SkillOutput,
    ) : Simple {
        enum class Kind { LIST, ITEM, CREATE }

        override fun getSpeechOutput(ctx: SkillContext) = ctx.getString(
            when (kind) {
                Kind.LIST -> R.string.skill_notes_confirm_list
                Kind.ITEM -> R.string.skill_notes_confirm_item
                Kind.CREATE -> R.string.skill_notes_confirm_create
            },
            name,
        )

        override fun getInteractionPlan(ctx: SkillContext): InteractionPlan {
            val confirm = object : RecognizeYesNoSkill(NotesInfo, yesNo) {
                override suspend fun generateOutput(ctx: SkillContext, inputData: Boolean) =
                    if (!inputData) {
                        Declined
                    } else {
                        withContext(Dispatchers.IO) {
                            try {
                                onYes()
                            } catch (e: Exception) {
                                Log.e("NotesOutput", "Notes failed", e)
                                FolderUnusable
                            }
                        }
                    }
            }
            return InteractionPlan.ReplaceSubInteraction(
                reopenMicrophone = true,
                nextSkills = listOf(confirm),
            )
        }
    }
}
