package org.stypox.dicio.skills.notes

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStore
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.launch
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.Skill
import org.dicio.skill.skill.SkillInfo
import org.stypox.dicio.R
import org.stypox.dicio.sentences.Sentences
import org.stypox.dicio.settings.ui.SettingsItem

/** Fork: voice notes and lists as Markdown files in a folder the user chooses. */
object NotesInfo : SkillInfo("notes") {
    override fun name(context: Context) =
        context.getString(R.string.skill_name_notes)

    override fun sentenceExample(context: Context) =
        context.getString(R.string.skill_sentence_example_notes)

    @Composable
    override fun icon() = rememberVectorPainter(Icons.Default.EditNote)

    override fun build(ctx: SkillContext): Skill<*>? {
        val data = Sentences.Notes[ctx.sentencesLanguage] ?: return null
        val yesNo = Sentences.UtilYesNo[ctx.sentencesLanguage] ?: return null
        return NotesSkill(NotesInfo, data, yesNo)
    }

    // no need to use Hilt injection here, let DataStore take care of handling the singleton itself
    internal val Context.notesDataStore by dataStore(
        fileName = "skill_settings_notes.pb",
        serializer = SkillSettingsNotesSerializer,
        corruptionHandler = ReplaceFileCorruptionHandler {
            SkillSettingsNotesSerializer.defaultValue
        },
    )

    override val renderSettings: @Composable () -> Unit get() = @Composable {
        val context = LocalContext.current
        val dataStore = context.notesDataStore
        val data by dataStore.data.collectAsState(SkillSettingsNotesSerializer.defaultValue)
        val scope = rememberCoroutineScope()
        val picker = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocumentTree()
        ) { uri: Uri? ->
            if (uri != null) {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                scope.launch {
                    dataStore.updateData { it.toBuilder().setFolderUri(uri.toString()).build() }
                }
            }
        }
        val folderName = remember(data.folderUri) {
            data.folderUri.takeIf { it.isNotEmpty() }?.let {
                runCatching { DocumentFile.fromTreeUri(context, Uri.parse(it))?.name }.getOrNull()
                    ?: it
            }
        }
        val defaultFolder = remember {
            NotesStore.defaultFolder(context).absolutePath
                .removePrefix(android.os.Environment.getExternalStorageDirectory().absolutePath + "/")
        }

        SettingsItem(
            title = stringResource(R.string.pref_notes_folder),
            icon = Icons.Default.Folder,
            description = folderName ?: stringResource(R.string.pref_notes_folder_default, defaultFolder),
            modifier = Modifier.clickable { picker.launch(null) },
        )
    }
}
