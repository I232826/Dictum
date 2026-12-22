package org.stypox.dicio.skills.home_assistant

import org.stypox.dicio.skills.home_assistant.HomeAssistantRegistry.Device

/**
 * Fork: what can be said, in German and English: the general sentence shapes the skill
 * recognizes, and for each device examples that the skill recognizes and Assist understands.
 * They mirror `sentences/<lang>/home_assistant.yml`. Pure Kotlin.
 */
object HomeAssistantExamples {

    private fun german(language: String) = language == "de"

    /** the sentence shapes, one example each */
    fun general(language: String): List<String> = if (german(language)) listOf(
        "Schalte das Licht im Wohnzimmer ein / aus",
        "Mach den Fernseher an",
        "Öffne das Garagentor · Fahr die Rollos runter",
        "Schließ die Haustür ab",
        "Dimme das Licht in der Küche auf 30 Prozent",
        "Stell die Heizung im Bad auf 21 Grad",
        "Aktiviere die Szene Kino",
        "Ist die Haustür abgeschlossen?",
        "Wie warm ist es im Schlafzimmer?",
        "Home Assistant, … (alles andere, das Assist versteht)",
        "Welche Geräte kennt Home Assistant?",
    ) else listOf(
        "Turn on / off the living room light",
        "Switch the fan off",
        "Open the garage door · Lower the blinds",
        "Lock the front door",
        "Set the bedroom light to 50 percent",
        "Set the bathroom heating to 21 degrees",
        "Activate the scene movie night",
        "Is the back door locked?",
        "How warm is it in the bedroom?",
        "Ask Home Assistant to … (anything else Assist understands)",
        "Which devices does Home Assistant know?",
    )

    /** a short word for the kind of device */
    fun kind(domain: String, language: String): String {
        val de = german(language)
        return when (domain) {
            "light" -> if (de) "Licht" else "Light"
            "switch", "input_boolean" -> if (de) "Schalter" else "Switch"
            "cover" -> if (de) "Rollo / Tor / Fenster" else "Cover"
            "lock" -> if (de) "Schloss" else "Lock"
            "climate" -> if (de) "Heizung / Klima" else "Climate"
            "fan" -> if (de) "Ventilator" else "Fan"
            "media_player" -> if (de) "Mediaplayer" else "Media player"
            "scene" -> if (de) "Szene" else "Scene"
            "script" -> if (de) "Skript" else "Script"
            "vacuum" -> if (de) "Staubsauger" else "Vacuum"
            "humidifier" -> if (de) "Luftbefeuchter" else "Humidifier"
            "water_heater" -> if (de) "Warmwasser" else "Water heater"
            "valve" -> if (de) "Ventil" else "Valve"
            "todo" -> if (de) "Liste" else "List"
            "sensor", "binary_sensor" -> "Sensor"
            else -> domain
        }
    }

    private val STATES_DE = mapOf(
        "on" to "an", "off" to "aus", "open" to "offen", "closed" to "geschlossen",
        "opening" to "öffnet", "closing" to "schließt", "locked" to "abgeschlossen",
        "unlocked" to "aufgeschlossen", "locking" to "schließt ab", "unlocking" to "schließt auf",
        "jammed" to "blockiert", "heat" to "heizt", "cool" to "kühlt", "auto" to "automatisch",
        "heat_cool" to "heizt/kühlt", "dry" to "trocknet", "fan_only" to "nur Lüfter",
        "playing" to "spielt", "paused" to "pausiert", "idle" to "bereit", "standby" to "Standby",
        "cleaning" to "saugt", "docked" to "in der Station", "returning" to "fährt zurück",
        "home" to "zu Hause", "not_home" to "unterwegs",
        "unavailable" to "nicht verfügbar", "unknown" to "unbekannt",
    )
    private val STATES_EN = mapOf(
        "heat_cool" to "heat/cool", "fan_only" to "fan only", "not_home" to "away",
    )

    /**
     * the state as words, or null where it means nothing to the user (a scene's or script's
     * state is the time it last ran)
     */
    fun state(device: Device, language: String): String? {
        if (device.domain in setOf("scene", "script", "button", "todo") || device.state.isBlank()) {
            return null
        }
        val words = (if (german(language)) STATES_DE else STATES_EN)[device.state] ?: device.state
        return words + (device.unit?.let { " $it" } ?: "")
    }

    /** one or two things to say for [device] */
    fun forDevice(device: Device, language: String): List<String> {
        val n = device.name
        return if (german(language)) when (device.domain) {
            "light" -> listOf("Schalte $n ein", "Dimme $n auf 50 Prozent")
            "switch", "input_boolean", "fan", "media_player", "humidifier" ->
                listOf("Schalte $n ein", "Ist $n an?")
            "cover", "valve" -> listOf("Öffne $n", "Schließe $n")
            "lock" -> listOf("Schließ $n ab", "Ist $n abgeschlossen?")
            "climate", "water_heater" -> listOf("Stell $n auf 21 Grad")
            "scene" -> listOf("Aktiviere $n")
            "script", "vacuum" -> listOf("Home Assistant, starte $n")
            "todo" -> listOf("Home Assistant, füge Milch zu $n hinzu")
            else -> listOf("Home Assistant, wie ist der Status von $n?")
        } else when (device.domain) {
            "light" -> listOf("Turn on $n", "Set $n to 50 percent")
            "switch", "input_boolean", "fan", "media_player", "humidifier" ->
                listOf("Turn on $n", "Is $n on?")
            "cover", "valve" -> listOf("Open $n", "Close $n")
            "lock" -> listOf("Lock $n", "Is $n locked?")
            "climate", "water_heater" -> listOf("Set $n to 21 degrees")
            "scene" -> listOf("Activate $n")
            "script", "vacuum" -> listOf("Ask Home Assistant to start $n")
            "todo" -> listOf("Ask Home Assistant to add milk to $n")
            else -> listOf("Ask Home Assistant what the state of $n is")
        }
    }
}
