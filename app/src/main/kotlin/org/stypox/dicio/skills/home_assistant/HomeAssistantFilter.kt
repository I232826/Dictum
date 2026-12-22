package org.stypox.dicio.skills.home_assistant

import java.util.Locale

/**
 * Fork: keeps the Home Assistant skill away from commands of other skills that share its sentence
 * shapes ("öffne WhatsApp", "stell den Wecker auf 7", "schalte die Taschenlampe ein"). Pure Kotlin,
 * so it is unit-testable.
 */
object HomeAssistantFilter {

    /** words that belong to other skills: never sent to Home Assistant */
    private val OTHER_SKILLS = setOf(
        "taschenlampe", "flashlight", "torch", "wecker", "alarm", "timer", "erinnerung",
        "reminder", "musik", "music", "lied", "song", "playlist", "video", "app", "anwendung",
        "browser", "notiz", "note", "liste", "list", "metrolist",
    )

    /** what can be opened and closed in a home; German compounds end with them */
    private val COVER_ENDINGS = listOf(
        "tür", "tuer", "türe", "garagentor", "gartentor", "hoftor", "einfahrtstor", "rollo",
        "rollos", "rollladen", "rolladen", "jalousie", "jalousien", "markise", "fenster",
        "vorhang", "vorhänge", "vorhaenge", "gardine", "gardinen", "ventil", "garage",
        "door", "doors",
    )
    private val COVER_WORDS = setOf(
        "tor", "gate", "garage", "blind", "blinds", "shutter", "shutters", "curtain", "curtains",
        "window", "windows", "cover", "covers", "awning", "valve", "shade", "shades",
    )

    private fun words(text: String) = text.lowercase(Locale.ROOT)
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() }

    /** false if the target names something another skill handles */
    fun isHomeTarget(target: String): Boolean {
        val words = words(target)
        return words.isNotEmpty() && words.none { it in OTHER_SKILLS }
    }

    private val BARE_LIGHT = Regex("""^(?:(?:das|die|den|the|my|meine?n?)\s+)?(?:licht|lampe|light|lamp|flash)$""")

    /**
     * true for a light without room or name ("das Licht", "the light"): that is the flashlight
     * skill's ("mach das Licht an"); "das Licht im Flur" goes to Home Assistant
     */
    fun isBareLight(target: String): Boolean =
        BARE_LIGHT.matches(words(target).joinToString(" "))

    /** true if the target is something that opens and closes (doors, blinds, ...) */
    fun isCover(target: String): Boolean = words(target).any { word ->
        word in COVER_WORDS || COVER_ENDINGS.any { word.endsWith(it) }
    }

    private val FILLERS = setOf(
        "der", "die", "das", "den", "dem", "des", "mein", "meine", "meinen", "meinem", "the", "my",
        "szene", "scene",
    )

    private fun normalized(text: String) = words(text).filter { it !in FILLERS }.joinToString(" ")

    /**
     * true if [target] names one of [names] (device names and aliases from Home Assistant), so that
     * e.g. "öffne die Markise" or "aktiviere Kino" reach it even without a door or scene word
     */
    fun matchesKnown(target: String, names: Collection<String>): Boolean {
        val said = normalized(target)
        if (said.isEmpty()) return false
        return names.any { name ->
            val known = normalized(name)
            known.isNotEmpty() && (said == known ||
                (known.length >= 4 && said.contains(known)) ||
                (said.length >= 4 && known.contains(said)))
        }
    }

    /** true if [target] says it is a scene ("die Szene Kino", "the movie scene") */
    fun mentionsScene(target: String) = words(target).any { it == "szene" || it == "scene" }

    /** the language code Home Assistant expects ("de", "en") */
    fun language(locale: Locale): String = locale.language.ifEmpty { "en" }
}
