package org.stypox.dicio.io.input.stt_popup

import org.dicio.skill.skill.SkillOutput
import org.stypox.dicio.eval.LocalizedOutput
import org.stypox.dicio.io.graphical.ErrorSkillOutput
import org.stypox.dicio.io.graphical.MissingPermissionsSkillOutput
import org.stypox.dicio.skills.alarm.AlarmOutput
import org.stypox.dicio.skills.lyrics.LyricsOutput
import org.stypox.dicio.skills.notes.NotesOutput
import org.stypox.dicio.skills.search.SearchOutput

/**
 * Fork: which answers the assistant popup can show itself, and which need the full app.
 * Short answers (media, timers, alarms, time, calculator, weather, ...) stay in the popup.
 * Long or interactive results (search results, note lists, the alarm list, lyrics) open the app,
 * and so do errors and missing permissions, since only the app can show details or ask for them.
 */
object PopupAnswerPolicy {
    fun needsApp(output: SkillOutput): Boolean =
        when (LocalizedOutput.unwrap(output)) {
            is SearchOutput.Results,
            is SearchOutput.RecaptchaRequested,
            is NotesOutput.ListContents,
            is NotesOutput.Overview,
            is AlarmOutput.ListAll,
            is LyricsOutput.Success,
            is ErrorSkillOutput,
            is MissingPermissionsSkillOutput -> true
            else -> false
        }
}
