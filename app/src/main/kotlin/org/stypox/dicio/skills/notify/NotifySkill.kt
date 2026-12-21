package org.stypox.dicio.skills.notify

import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.SkillInfo
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.dicio.skill.standard.StandardRecognizerSkill
import org.stypox.dicio.sentences.Sentences.Notify

class NotifySkill(correspondingSkillInfo: SkillInfo, data: StandardRecognizerData<Notify>) :
    StandardRecognizerSkill<Notify>(correspondingSkillInfo, data) {
    override suspend fun generateOutput(ctx: SkillContext, inputData: Notify): SkillOutput {
        val all = NotifyHandler.Instance?.getActiveNotificationsList()
            ?: return NotifyOutput(null)
        // Fork: only messages by default; a source, the latest one, or everything on request
        return when (inputData) {
            is Notify.Notifications ->
                NotifyOutput(NotificationFilter.messages(all), onlyMessages = true)
            is Notify.From -> {
                val source = inputData.source?.trim().orEmpty()
                NotifyOutput(NotificationFilter.fromSource(all, source), source = source)
            }
            is Notify.Latest ->
                NotifyOutput(NotificationFilter.messages(all).take(1), onlyMessages = true)
            is Notify.All -> NotifyOutput(NotificationFilter.readable(all))
        }
    }
}
