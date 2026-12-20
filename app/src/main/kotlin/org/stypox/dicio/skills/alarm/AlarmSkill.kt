package org.stypox.dicio.skills.alarm

import android.util.Log
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.Score
import org.dicio.skill.skill.SkillInfo
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.standard.StandardRecognizerData
import org.dicio.skill.standard.StandardRecognizerSkill
import org.stypox.dicio.sentences.Sentences.Alarm
import org.stypox.dicio.skills.timer.ClockTimerSetOutput
import org.stypox.dicio.skills.timer.ClockTimers
import java.time.Duration
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Fork: "weck mich morgen um 7", "stell einen Wecker auf halb acht", "erinnere mich um 18 Uhr an
 * den Müll", "Wecker aus", "schlummern". Clock times become alarms that this app rings itself
 * ([AlarmScheduler]), so they can be snoozed, turned off and deleted, and vanish once done.
 * Relative times ("in 20 Minuten") become a timer in the Clock app, like the timer skill does.
 */
class AlarmSkill(correspondingSkillInfo: SkillInfo, data: StandardRecognizerData<Alarm>) :
    StandardRecognizerSkill<Alarm>(correspondingSkillInfo, data) {

    // the duration of "in 20 Minuten" in the input last scored, which is the one being answered
    @Volatile
    private var lastRelative: Duration? = null

    override fun score(ctx: SkillContext, input: String): Pair<Score, Alarm> {
        lastRelative = relativeDuration(ctx, input)
        return super.score(ctx, input)
    }

    override suspend fun generateOutput(ctx: SkillContext, inputData: Alarm): SkillOutput {
        return when (inputData) {
            is Alarm.Stop -> stop(ctx)
            is Alarm.Snooze -> snooze(ctx)
            is Alarm.Set, is Alarm.Remind -> {
                val reminder = inputData is Alarm.Remind
                val label = cleanLabel(
                    if (inputData is Alarm.Set) inputData.text else (inputData as Alarm.Remind).text
                )
                val time = if (inputData is Alarm.Set) inputData.time
                    else (inputData as Alarm.Remind).time
                val relative = lastRelative
                if (time == null) {
                    // "stell einen Wecker" / "erinnere mich an X": ask for the time
                    AlarmOutput.AskTime(reminder) { t, rel -> set(ctx, t, rel, label, reminder) }
                } else {
                    set(ctx, time, relative, label, reminder)
                }
            }
        }
    }

    companion object {
        private val TAG = AlarmSkill::class.simpleName
        private val LEADING_WORDS = Regex(
            "^((den|die|das|dem|der|the|a|an|my|meinen|meine|mein)\\s+)+",
            RegexOption.IGNORE_CASE,
        )
        private val RELATIVE = Regex(
            "\\b(in|nach|after)\\s+(\\S+\\s+){1,3}?" +
                "(sekunden?|minuten?|stunden?|seconds?|minutes?|hours?)\\b",
            RegexOption.IGNORE_CASE,
        )

        fun set(
            ctx: SkillContext,
            time: LocalDateTime,
            relative: Duration?,
            label: String?,
            reminder: Boolean,
        ): SkillOutput {
            Log.i(TAG, "Setting ${if (reminder) "reminder" else "alarm"} for $time (relative $relative)")
            // "in 20 Minuten" is a timer: the Clock app counts it down and deletes it afterwards
            if (relative != null && ClockTimers.set(ctx.android, relative, label)) {
                return ClockTimerSetOutput(relative.toMillis(), label)
            }
            val now = LocalDateTime.now()
            val rings = if (relative != null) now.plus(relative) else ringTime(now, time)
            val entry = AlarmScheduler.add(ctx.android, rings, label, reminder)
            return AlarmOutput.Set(entry.id, rings, label, reminder, setAt = now)
        }

        private fun stop(ctx: SkillContext): SkillOutput {
            AlarmRepository.ringing.value?.let {
                AlarmScheduler.delete(ctx.android, it)
                return AlarmOutput.Stopped
            }
            val next = AlarmRepository.next(ctx.android) ?: return AlarmOutput.NoneSet
            AlarmScheduler.delete(ctx.android, next.id)
            return AlarmOutput.Deleted(next)
        }

        private fun snooze(ctx: SkillContext): SkillOutput {
            val ringing = AlarmRepository.ringing.value ?: return AlarmOutput.NotRinging
            AlarmScheduler.snooze(ctx.android, ringing)
            return AlarmOutput.Snoozed
        }

        /** "in 20 Minuten" as a duration, null for clock times like "um 7" */
        fun relativeDuration(ctx: SkillContext, input: String): Duration? {
            if (RELATIVE.find(input) == null) return null
            return ctx.parserFormatter?.extractDuration(input)?.parseFirst()?.toJavaDuration()
                ?.takeIf { !it.isZero && !it.isNegative }
        }

        /**
         * The asked-for time if it is still to come (also days ahead), else the next time it is
         * that hour and minute: "um 7" at 15:00 means tomorrow at 7.
         */
        fun ringTime(now: LocalDateTime, time: LocalDateTime): LocalDateTime {
            val t = time.truncatedTo(ChronoUnit.MINUTES)
            return if (t.isAfter(now)) t else nextOccurrence(now, t)
        }

        /** the next moment after [now] at the hour and minute of [time] */
        fun nextOccurrence(now: LocalDateTime, time: LocalDateTime): LocalDateTime {
            var rings = now.toLocalDate().atTime(time.hour, time.minute)
            if (!rings.isAfter(now.truncatedTo(ChronoUnit.MINUTES))) {
                rings = rings.plusDays(1)
            }
            return rings
        }

        /** "den Müll rausbringen." -> "Müll rausbringen" */
        fun cleanLabel(text: String?): String? = text?.trim()
            ?.trimEnd('.', '!', '?')
            ?.replace(LEADING_WORDS, "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.replaceFirstChar { it.uppercase() }
    }
}
