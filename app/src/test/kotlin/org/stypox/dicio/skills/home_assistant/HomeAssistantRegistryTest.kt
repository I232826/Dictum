package org.stypox.dicio.skills.home_assistant

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.dicio.skill.standard.util.MatchHelper
import org.stypox.dicio.sentences.Sentences
import org.stypox.dicio.sentences.Sentences.HomeAssistant

/** Fork: building the device list from Home Assistant's WebSocket answers. */
class HomeAssistantRegistryTest : StringSpec({
    fun arr(s: String) = Json.parseToJsonElement(s) as JsonArray
    fun obj(s: String) = Json.parseToJsonElement(s) as JsonObject

    val states = arr("""[
        {"entity_id":"light.ceiling","state":"on","attributes":{"friendly_name":"Deckenlicht"}},
        {"entity_id":"cover.awning","state":"closed","attributes":{"friendly_name":"Markise"}},
        {"entity_id":"sensor.temp","state":"21.5","attributes":{"friendly_name":"Temperatur","unit_of_measurement":"°C"}},
        {"entity_id":"switch.hidden","state":"off","attributes":{"friendly_name":"Versteckt"}},
        {"entity_id":"scene.movie","state":"unknown","attributes":{"friendly_name":"Kino"}}
    ]""")
    val entities = arr("""[
        {"entity_id":"light.ceiling","area_id":null,"device_id":"d1"},
        {"entity_id":"cover.awning","area_id":"terrace","device_id":null},
        {"entity_id":"switch.hidden","area_id":null,"device_id":null,"hidden_by":"user"}
    ]""")
    val devices = arr("""[{"id":"d1","area_id":"living"}]""")
    val areas = arr("""[{"area_id":"living","name":"Wohnzimmer"},{"area_id":"terrace","name":"Terrasse"}]""")

    "exposed list decides, areas come from the entity or its device, aliases are added" {
        val exposed = obj("""{"light.ceiling":{"conversation":true},"cover.awning":{"conversation":true,"cloud.alexa":true},"sensor.temp":{"cloud.alexa":true}}""")
        HomeAssistantRegistry.exposedIds(exposed) shouldBe listOf("light.ceiling", "cover.awning")
        val details = obj("""{"light.ceiling":{"aliases":["Hauptlicht",""]},"cover.awning":null}""")
        val o = HomeAssistantRegistry.build(states, entities, devices, areas, exposed, details)
        o.exposureKnown shouldBe true
        o.devices.map { Triple(it.name, it.area, it.aliases) } shouldBe listOf(
            Triple("Markise", "Terrasse", listOf()),
            Triple("Deckenlicht", "Wohnzimmer", listOf("Hauptlicht")),
        )
    }

    "without the exposed list (no admin): the default domains, not hidden ones" {
        val o = HomeAssistantRegistry.build(states, entities, devices, areas, null, null)
        o.exposureKnown shouldBe false
        o.devices.map { it.entityId } shouldBe listOf("cover.awning", "light.ceiling", "scene.movie")
        o.areas shouldBe listOf("Terrasse", "Wohnzimmer", null)
    }

    "known names let covers and scenes through without a door or scene word" {
        HomeAssistantFilter.matchesKnown("die Markise", listOf("Markise")) shouldBe true
        HomeAssistantFilter.matchesKnown("Kino", listOf("Kino")) shouldBe true
        HomeAssistantFilter.matchesKnown("die Markise auf der Terrasse", listOf("Markise")) shouldBe true
        HomeAssistantFilter.matchesKnown("WhatsApp", listOf("Markise", "Kino")) shouldBe false
        HomeAssistantFilter.matchesKnown("die", listOf("Die")) shouldBe false
        HomeAssistantFilter.mentionsScene("aktiviere die Szene Kino") shouldBe true
        HomeAssistantFilter.mentionsScene("aktiviere Kino") shouldBe false
    }

    "examples exist for every device kind, in both languages" {
        val o = HomeAssistantRegistry.build(states, entities, devices, areas, null, null)
        for (d in o.devices) {
            HomeAssistantExamples.forDevice(d, "de").isNotEmpty() shouldBe true
            HomeAssistantExamples.forDevice(d, "en").isNotEmpty() shouldBe true
        }
        HomeAssistantExamples.forDevice(o.devices[0], "de") shouldBe listOf("Öffne Markise", "Schließe Markise")
        HomeAssistantExamples.state(o.devices[0], "de") shouldBe "geschlossen"
        HomeAssistantExamples.state(o.devices[0], "en") shouldBe "closed"
        HomeAssistantExamples.state(o.devices[2], "de") shouldBe null // scene
        val temp = HomeAssistantRegistry.Device("sensor.t", "T", null, listOf(), "21.5", "°C")
        HomeAssistantExamples.state(temp, "de") shouldBe "21.5 °C"
    }

    "scene and device list sentences" {
        fun best(lang: String, input: String): Pair<Float, HomeAssistant> {
            val (score, result) = Sentences.HomeAssistant[lang]!!.score(MatchHelper(null, input), input)
            return score.scoreIn01Range() to result
        }
        for ((lang, input) in listOf(
            "de" to "aktiviere die Szene Kino", "de" to "aktiviere Kino",
            "en" to "activate the scene movie night",
        )) {
            val (score, r) = best(lang, input)
            (r is HomeAssistant.Scene) shouldBe true
            score shouldBeGreaterThan 0.8f
        }
        for ((lang, input) in listOf(
            "de" to "welche Geräte kennt Home Assistant", "de" to "was kann Home Assistant steuern",
            "de" to "zeig mir die Home Assistant Befehle",
            "en" to "which devices can home assistant control", "en" to "what can home assistant do",
        )) {
            val (score, r) = best(lang, input)
            (r is HomeAssistant.Devices) shouldBe true
            score shouldBeGreaterThan 0.8f
        }
    }
})
