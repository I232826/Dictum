package org.stypox.dicio.skills.alarm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmOff
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.dicio.skill.context.SkillContext
import org.dicio.skill.skill.AlwaysBestScore
import org.dicio.skill.skill.AlwaysWorstScore
import org.dicio.skill.skill.InteractionPlan
import org.dicio.skill.skill.Score
import org.dicio.skill.skill.Skill
import org.dicio.skill.skill.SkillOutput
import org.dicio.skill.skill.Specificity
import org.stypox.dicio.R
import org.stypox.dicio.io.graphical.HeadlineSpeechSkillOutput
import org.stypox.dicio.util.getString
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Fork: what the alarm skill says, and the alarm card (looks like the timer's). */
sealed interface AlarmOutput : SkillOutput {
    /** "Für wann?": the answer is read as a time, like the timer asks "Wie lange?" */
    class AskTime(
        private val reminder: Boolean,
        private val onGotTime: (LocalDateTime, Duration?) -> SkillOutput,
    ) : AlarmOutput, HeadlineSpeechSkillOutput {
        override fun getSpeechOutput(ctx: SkillContext) = ctx.getString(
            if (reminder) R.string.skill_alarm_ask_reminder_time else R.string.skill_alarm_no_time
        )

        override fun getInteractionPlan(ctx: SkillContext): InteractionPlan {
            val timeSkill = object : Skill<Pair<LocalDateTime, Duration?>?>(
                AlarmInfo, Specificity.HIGH
            ) {
                override fun score(
                    ctx: SkillContext,
                    input: String,
                ): Pair<Score, Pair<LocalDateTime, Duration?>?> {
                    val time = ctx.parserFormatter?.extractDateTime(input)
                        ?.now(LocalDateTime.now())
                        ?.parseFirst()
                    val relative = AlarmSkill.relativeDuration(ctx, input)
                    val result = when {
                        relative != null -> Pair(LocalDateTime.now().plus(relative), relative)
                        time != null -> Pair(time, null)
                        else -> null
                    }
                    // only take the answer if it has a time, else it goes to the other skills
                    return Pair(if (result == null) AlwaysWorstScore else AlwaysBestScore, result)
                }

                override suspend fun generateOutput(
                    ctx: SkillContext,
                    inputData: Pair<LocalDateTime, Duration?>?,
                ): SkillOutput = inputData?.let { onGotTime(it.first, it.second) } ?: NoneSet
            }
            return InteractionPlan.StartSubInteraction(
                reopenMicrophone = true,
                nextSkills = listOf(timeSkill),
            )
        }
    }

    data object Stopped : AlarmOutput, HeadlineSpeechSkillOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_alarm_stopped)
    }

    data object Snoozed : AlarmOutput, HeadlineSpeechSkillOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_alarm_snoozed, AlarmScheduler.SNOOZE_MINUTES.toInt())
    }

    data object NoneSet : AlarmOutput, HeadlineSpeechSkillOutput {
        override fun getSpeechOutput(ctx: SkillContext) = ctx.getString(R.string.skill_alarm_none)
    }

    data object NotRinging : AlarmOutput, HeadlineSpeechSkillOutput {
        override fun getSpeechOutput(ctx: SkillContext) =
            ctx.getString(R.string.skill_alarm_not_ringing)
    }

    class Deleted(private val entry: AlarmEntry) : AlarmOutput, HeadlineSpeechSkillOutput {
        override fun getSpeechOutput(ctx: SkillContext) = ctx.getString(
            R.string.skill_alarm_deleted_speech,
            entryWhen(ctx, entry),
        )
    }

    /** "zeig meine Wecker": all alarms, the next first, each with a delete button. */
    data object ListAll : AlarmOutput {
        override fun getSpeechOutput(ctx: SkillContext): String {
            val alarms = AlarmRepository.alarms(ctx.android).value
            val next = alarms.firstOrNull() ?: return ctx.getString(R.string.skill_alarm_none)
            return ctx.android.resources.getQuantityString(
                R.plurals.skill_alarm_list, alarms.size, alarms.size, entryWhen(ctx, next)
            )
        }

        @Composable
        override fun GraphicalOutput(ctx: SkillContext) {
            val alarms by AlarmRepository.alarms(ctx.android).collectAsState()
            val ringingId by AlarmRepository.ringing.collectAsState()
            if (alarms.isEmpty()) {
                Text(
                    text = ctx.getString(R.string.skill_alarm_none),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(8.dp),
                )
                return
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                for (entry in alarms) {
                    key(entry.id) {
                        AlarmRow(ctx, entry, ringing = ringingId == entry.id)
                    }
                }
            }
        }

        @Composable
        private fun AlarmRow(ctx: SkillContext, entry: AlarmEntry, ringing: Boolean) {
            val time = entry.localTime()
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = when {
                        ringing -> Icons.Default.AlarmOn
                        entry.repeat.isNotEmpty() -> Icons.Default.Repeat
                        entry.reminder -> Icons.Default.NotificationsActive
                        else -> Icons.Default.Alarm
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatTime(ctx, time),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = listOfNotNull(
                            entry.label ?: ctx.getString(
                                if (entry.reminder) R.string.skill_alarm_reminder_name
                                else R.string.skill_alarm_default_name
                            ),
                            entry.repeat.takeIf { it.isNotEmpty() }?.let { repeatText(ctx, it) },
                            if (ringing) ctx.getString(R.string.skill_alarm_due)
                                else dayText(ctx, time, LocalDateTime.now()),
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
                IconButton(onClick = { AlarmScheduler.delete(ctx.android, entry.id) }) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = ctx.getString(R.string.skill_alarm_delete),
                    )
                }
            }
        }
    }

    /** The alarm card: counts down, can be deleted, and snoozed or turned off while ringing. */
    class Set(
        private val id: Int,
        private val rings: LocalDateTime,
        private val label: String?,
        private val reminder: Boolean,
        private val repeat: kotlin.collections.Set<DayOfWeek>,
        private val setAt: LocalDateTime,
    ) : AlarmOutput {
        override fun getSpeechOutput(ctx: SkillContext): String {
            val whenText = if (repeat.isEmpty()) whenText(ctx, rings) else ctx.getString(
                R.string.skill_alarm_when, repeatText(ctx, repeat), formatTime(ctx, rings)
            )
            return when {
                reminder && label != null ->
                    ctx.getString(R.string.skill_alarm_remind, whenText, label)
                reminder -> ctx.getString(R.string.skill_alarm_remind_plain, whenText)
                label != null -> ctx.getString(R.string.skill_alarm_set_label, whenText, label)
                else -> ctx.getString(R.string.skill_alarm_set, whenText)
            }
        }

        @Composable
        override fun GraphicalOutput(ctx: SkillContext) {
            val alarms by AlarmRepository.alarms(ctx.android).collectAsState()
            val ringingId by AlarmRepository.ringing.collectAsState()
            val entry = alarms.firstOrNull { it.id == id }
            val ringing = ringingId == id
            // snoozing moves the alarm, so follow the stored time
            val ringsAt = entry?.localTime() ?: rings
            var deletedHere by remember { mutableStateOf(false) }

            var now by remember { mutableStateOf(LocalDateTime.now()) }
            LaunchedEffect(ringsAt, entry != null) {
                while (entry != null) {
                    now = LocalDateTime.now()
                    val left = Duration.between(now, ringsAt).toMillis()
                    delay(if (left in 1..TICK_MILLIS) left + 50 else TICK_MILLIS)
                }
            }
            val snoozed = entry != null && ringsAt.isAfter(rings)
            val total = Duration.between(if (snoozed) ringsAt.minusMinutes(
                AlarmScheduler.SNOOZE_MINUTES) else setAt, ringsAt).toMillis().coerceAtLeast(1)
            val remaining = Duration.between(now, ringsAt).toMillis().coerceAtLeast(0)
            val gone = entry == null

            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(76.dp)) {
                        CircularProgressIndicator(
                            progress = {
                                if (gone || ringing) 0f
                                else (remaining.toFloat() / total).coerceIn(0f, 1f)
                            },
                            modifier = Modifier.size(76.dp),
                            strokeWidth = 6.dp,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Icon(
                            imageVector = when {
                                gone -> Icons.Default.AlarmOff
                                ringing -> Icons.Default.AlarmOn
                                reminder -> Icons.Default.NotificationsActive
                                else -> Icons.Default.Alarm
                            },
                            contentDescription = null,
                            tint = if (gone) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(Modifier.width(20.dp))
                    Column {
                        Text(
                            text = label ?: ctx.getString(
                                if (reminder) R.string.skill_alarm_reminder_name
                                else R.string.skill_alarm_default_name
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                        Text(
                            text = formatTime(ctx, ringsAt),
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontFeatureSettings = "tnum",
                                textDecoration = if (gone) TextDecoration.LineThrough else null,
                            ),
                            fontWeight = FontWeight.Medium,
                            color = when {
                                gone -> MaterialTheme.colorScheme.onSurfaceVariant
                                ringing -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                        )
                        Text(
                            text = when {
                                gone -> ctx.getString(
                                    if (deletedHere) R.string.skill_alarm_deleted
                                    else R.string.skill_alarm_done
                                )
                                ringing -> ctx.getString(R.string.skill_alarm_due)
                                snoozed -> ctx.getString(
                                    R.string.skill_alarm_snoozed_until, formatTime(ctx, ringsAt)
                                ) + " · " + untilText(ctx, remaining)
                                else -> listOfNotNull(
                                    repeat.takeIf { it.isNotEmpty() }?.let { repeatText(ctx, it) },
                                    dayText(ctx, ringsAt, now),
                                ).joinToString(" · ").replaceFirstChar { it.uppercase() } +
                                    " · " + untilText(ctx, remaining)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (!gone) {
                    Row(
                        modifier = Modifier.align(Alignment.End),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (ringing) {
                            OutlinedButton(onClick = { AlarmScheduler.snooze(ctx.android, id) }) {
                                ButtonIcon(Icons.Default.Snooze)
                                Text(ctx.getString(R.string.skill_alarm_snooze))
                            }
                            Button(onClick = { AlarmScheduler.dismiss(ctx.android, id) }) {
                                ButtonIcon(Icons.Default.AlarmOff)
                                Text(ctx.getString(R.string.skill_alarm_off))
                            }
                        } else {
                            FilledTonalButton(
                                onClick = {
                                    deletedHere = true
                                    AlarmScheduler.delete(ctx.android, id)
                                },
                                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                            ) {
                                ButtonIcon(Icons.Default.Delete)
                                Text(ctx.getString(R.string.skill_alarm_delete))
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        private const val TICK_MILLIS = 15_000L

        @Composable
        private fun ButtonIcon(icon: ImageVector) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        }

        fun AlarmEntry.localTime(): LocalDateTime = LocalDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(epochMillis), java.time.ZoneId.systemDefault()
        )

        fun formatTime(ctx: SkillContext, time: LocalDateTime): String =
            time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(ctx.locale))

        /** "werktags", "täglich", "am Wochenende", "Mo, Mi" */
        fun repeatText(ctx: SkillContext, days: kotlin.collections.Set<DayOfWeek>): String = when (days) {
            AlarmRepeat.EVERY_DAY -> ctx.getString(R.string.skill_alarm_every_day)
            AlarmRepeat.WORKDAYS -> ctx.getString(R.string.skill_alarm_workdays)
            AlarmRepeat.WEEKEND -> ctx.getString(R.string.skill_alarm_weekend)
            else -> ctx.getString(
                R.string.skill_alarm_on_days, AlarmRepeat.shortNames(days, ctx.locale)
            )
        }

        /** "morgen um 07:30", for a repeating alarm "werktags um 07:30" */
        fun entryWhen(ctx: SkillContext, entry: AlarmEntry): String =
            if (entry.repeat.isEmpty()) whenText(ctx, entry.localTime()) else ctx.getString(
                R.string.skill_alarm_when, repeatText(ctx, entry.repeat),
                formatTime(ctx, entry.localTime()),
            )

        /** "heute" / "morgen" / "am Montag" */
        fun dayText(ctx: SkillContext, time: LocalDateTime, now: LocalDateTime): String {
            val days = java.time.temporal.ChronoUnit.DAYS
                .between(now.toLocalDate(), time.toLocalDate())
            return when (days) {
                0L -> ctx.getString(R.string.skill_alarm_today)
                1L -> ctx.getString(R.string.skill_alarm_tomorrow)
                else -> ctx.getString(
                    R.string.skill_alarm_on_day,
                    time.format(DateTimeFormatter.ofPattern("EEEE", ctx.locale)),
                )
            }
        }

        /** "morgen um 07:30" */
        fun whenText(ctx: SkillContext, time: LocalDateTime): String = ctx.getString(
            R.string.skill_alarm_when,
            dayText(ctx, time, LocalDateTime.now()),
            formatTime(ctx, time),
        )

        /** "in 9 Std. 15 Min." */
        fun untilText(ctx: SkillContext, remainingMillis: Long): String {
            val minutes = (remainingMillis + 59_999) / 60_000 // round up
            return when {
                minutes < 1 -> ctx.getString(R.string.skill_alarm_in_less)
                minutes < 60 -> ctx.getString(R.string.skill_alarm_in_minutes, minutes.toInt())
                else -> ctx.getString(
                    R.string.skill_alarm_in_hours_minutes,
                    (minutes / 60).toInt(),
                    (minutes % 60).toInt(),
                )
            }
        }
    }
}
