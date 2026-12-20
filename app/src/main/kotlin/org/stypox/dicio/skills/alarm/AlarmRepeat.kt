package org.stypox.dicio.skills.alarm

import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * Fork: on which weekdays an alarm repeats. "werktags", "täglich", "am Wochenende", "jeden Montag",
 * "montags und donnerstags", "every day", "on weekdays", "every Monday", "mondays". A plain
 * "am Montag" / "on Monday" is a one-off and is left to the date parser.
 */
object AlarmRepeat {
    val EVERY_DAY: Set<DayOfWeek> = DayOfWeek.entries.toSet()
    val WORKDAYS: Set<DayOfWeek> = setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY)
    val WEEKEND: Set<DayOfWeek> = setOf(SATURDAY, SUNDAY)

    private class Rule(pattern: String, val days: Set<DayOfWeek>) {
        val regex = Regex("\\b(?:$pattern)\\b", RegexOption.IGNORE_CASE)
    }

    private val DAY_NAMES = listOf(
        MONDAY to "montag|monday",
        TUESDAY to "dienstag|tuesday",
        WEDNESDAY to "mittwoch|wednesday",
        THURSDAY to "donnerstag|thursday",
        FRIDAY to "freitag|friday",
        SATURDAY to "samstag|sonnabend|saturday",
        SUNDAY to "sonntag|sunday",
    )

    private val RULES = listOf(
        Rule("täglich|taeglich|jeden tag|alle tage|every ?day|daily|each day", EVERY_DAY),
        Rule(
            "werktags|wochentags|an werktagen|unter der woche|(?:von )?montags? bis freitags?|" +
                "(?:on |every )?weekdays?|(?:from )?mondays? to fridays?|during the week",
            WORKDAYS,
        ),
        Rule(
            "(?:am |an |jedes )?wochenende|wochenends|(?:on |at |every )?(?:the )?weekends?",
            WEEKEND,
        ),
    ) + DAY_NAMES.map { (day, names) ->
        // "jeden Montag", "montags", "every Monday", "on Mondays", "mondays"
        Rule("(?:jeden|jede|immer|every|each) (?:$names)|(?:$names)s", setOf(day))
    }

    /** the repeat days said in [input] and the input without those words, or null if none */
    fun parse(input: String): Pair<Set<DayOfWeek>, String>? {
        var rest = input
        val days = mutableSetOf<DayOfWeek>()
        for (rule in RULES) {
            if (rule.regex.containsMatchIn(rest)) {
                days += rule.days
                rest = rule.regex.replace(rest, " ")
            }
        }
        if (days.isEmpty()) return null
        rest = rest.replace(Regex("\\b(und|and|,)\\s+(?=\\b(und|and|um|at)\\b|$)"), " ")
            .replace(Regex("^\\s*(und|and)\\b|\\b(und|and)\\s*$"), " ")
            .replace(Regex("\\s+"), " ").trim()
        return Pair(days, rest)
    }

    /** the first time after [now] on one of [days] at [hour]:[minute] */
    fun next(now: LocalDateTime, hour: Int, minute: Int, days: Set<DayOfWeek>): LocalDateTime {
        for (i in 0..7) {
            val t = now.toLocalDate().plusDays(i.toLong()).atTime(hour, minute)
            if (t.dayOfWeek in days && t.isAfter(now)) return t
        }
        return now.toLocalDate().plusDays(1).atTime(hour, minute) // days empty: not reached
    }

    fun toMask(days: Set<DayOfWeek>): Int = days.fold(0) { m, d -> m or (1 shl d.ordinal) }

    fun fromMask(mask: Int): Set<DayOfWeek> =
        DayOfWeek.entries.filter { mask and (1 shl it.ordinal) != 0 }.toSet()

    /** "Mo, Mi" (the special sets are named by the caller) */
    fun shortNames(days: Set<DayOfWeek>, locale: Locale): String =
        days.sorted().joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
}
