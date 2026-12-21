package org.stypox.dicio.io.speech

import java.util.Locale

/**
 * Fork: turns text written for the screen into text that TTS voices read naturally. Only what is
 * spoken changes; the screen keeps the written form. Pure Kotlin, so it is unit-testable.
 *
 * German: "19:48 Uhr" → "19 Uhr 48" (neunzehn Uhr achtundvierzig), "7:00" → "7 Uhr".
 * English: "19:48" → "19 48", "7:05 PM" → "7 oh 5 PM", "7:00 PM" → "7 PM", "19:00" → "19 hundred".
 * Both: degrees and km/h are spelled out.
 */
object SpokenText {

    // H:MM, optionally followed by am/pm or "Uhr"; not part of a longer number like 1:2:3 or 12:345
    private val TIME = Regex(
        """(?<![\d:])(\d{1,2}):(\d{2})(?![\d:])(\s*(?:[AaPp]\.?\s?[Mm]\.?|Uhr)(?![\p{L}]))?"""
    )
    private val DEGREES_C = Regex("""\s?°\s?C\b""")
    private val DEGREES_F = Regex("""\s?°\s?F\b""")
    private val DEGREES = Regex("""\s?°""")
    private val KMH = Regex("""\s?km/h\b""")

    fun forTts(text: String, locale: Locale?): String = when (locale?.language) {
        "de" -> german(text)
        "en" -> english(text)
        else -> text
    }

    private fun german(text: String): String = TIME.replace(text) { m ->
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h > 23 || min > 59) return@replace m.value
        if (min == 0) "$h Uhr" else "$h Uhr $min"
    }
        .replace(DEGREES_C, " Grad")
        .replace(DEGREES_F, " Grad Fahrenheit")
        .replace(DEGREES, " Grad")
        .replace(KMH, " Kilometer pro Stunde")

    private fun english(text: String): String = TIME.replace(text) { m ->
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        val suffix = m.groupValues[3]
        if (h > 23 || min > 59 || suffix.trim() == "Uhr") return@replace m.value
        val ampm = suffix.trim().replace(".", "").replace(" ", "").uppercase()
        val minutes = when {
            min == 0 && ampm.isNotEmpty() -> ""
            min == 0 -> " hundred"
            min < 10 -> " oh $min"
            else -> " $min"
        }
        "$h$minutes" + if (ampm.isNotEmpty()) " $ampm" else ""
    }
        .replace(DEGREES_C, " degrees Celsius")
        .replace(DEGREES_F, " degrees Fahrenheit")
        .replace(DEGREES, " degrees")
        .replace(KMH, " kilometers per hour")
}
