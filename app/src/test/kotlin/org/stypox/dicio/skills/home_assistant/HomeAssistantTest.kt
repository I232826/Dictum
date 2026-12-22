package org.stypox.dicio.skills.home_assistant

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.dicio.skill.standard.StandardRecognizerData
import org.dicio.skill.standard.util.MatchHelper
import org.stypox.dicio.sentences.Sentences
import org.stypox.dicio.sentences.Sentences.HomeAssistant

/** Fork: Home Assistant sentences, the filter against other skills, and the address parsing. */
class HomeAssistantTest : StringSpec({
    fun <T> best(data: StandardRecognizerData<T>, input: String): Pair<Float, T> {
        val (score, result) = data.score(MatchHelper(null, input), input)
        return score.scoreIn01Range() to result
    }

    val de = Sentences.HomeAssistant["de"]!!
    val en = Sentences.HomeAssistant["en"]!!

    fun target(sentence: HomeAssistant): String? = when (sentence) {
        is HomeAssistant.Command -> sentence.command
        is HomeAssistant.OnOff -> sentence.target
        is HomeAssistant.OpenClose -> sentence.target
        is HomeAssistant.Lock -> sentence.target
        is HomeAssistant.Set -> sentence.target
        is HomeAssistant.Query -> sentence.target
        is HomeAssistant.Scene -> sentence.target
        is HomeAssistant.Devices -> null
    }?.trim()

    // short sentences with a one-word capture score lower ("Licht im Flur an": 0.75); the
    // ranker still takes a high-specificity skill above 0.7 when nothing else matches better
    fun check(
        data: StandardRecognizerData<HomeAssistant>,
        input: String,
        type: Class<*>,
        what: String,
        minScore: Float = 0.8f,
    ) {
        val (score, result) = best(data, input)
        result::class.java shouldBe type
        target(result) shouldBe what
        score shouldBeGreaterThan minScore
    }

    "schalte das Licht im Wohnzimmer ein" {
        check(de, "schalte das Licht im Wohnzimmer ein", HomeAssistant.OnOff::class.java, "das Licht im Wohnzimmer")
    }
    "mach den Fernseher aus" {
        check(de, "mach den Fernseher aus", HomeAssistant.OnOff::class.java, "den Fernseher")
    }
    "Licht im Flur an" { check(de, "Licht im Flur an", HomeAssistant.OnOff::class.java, "Flur", 0.7f) }
    "Kaffeemaschine einschalten" {
        check(de, "Kaffeemaschine einschalten", HomeAssistant.OnOff::class.java, "Kaffeemaschine")
    }
    "öffne das Garagentor" {
        check(de, "öffne das Garagentor", HomeAssistant.OpenClose::class.java, "das Garagentor")
    }
    "fahr die Rollos runter" {
        check(de, "fahr die Rollos runter", HomeAssistant.OpenClose::class.java, "die Rollos")
    }
    "schließ die Haustür ab" {
        check(de, "schließ die Haustür ab", HomeAssistant.Lock::class.java, "die Haustür")
    }
    "dimme das Licht in der Küche auf 30 Prozent" {
        check(de, "dimme das Licht in der Küche auf 30 Prozent", HomeAssistant.Set::class.java, "das Licht in der Küche")
    }
    "ist die Haustür abgeschlossen" {
        check(de, "ist die Haustür abgeschlossen", HomeAssistant.Query::class.java, "die Haustür")
    }
    "wie warm ist es im Schlafzimmer" {
        check(de, "wie warm ist es im Schlafzimmer", HomeAssistant.Query::class.java, "Schlafzimmer")
    }
    "Home Assistant starte den Staubsauger" {
        check(de, "Home Assistant starte den Staubsauger", HomeAssistant.Command::class.java, "starte den Staubsauger")
    }

    "turn on the living room light" {
        check(en, "turn on the living room light", HomeAssistant.OnOff::class.java, "living room light")
    }
    "switch the fan off" { check(en, "switch the fan off", HomeAssistant.OnOff::class.java, "fan") }
    "close the garage door" {
        check(en, "close the garage door", HomeAssistant.OpenClose::class.java, "garage door")
    }
    "lock the front door" { check(en, "lock the front door", HomeAssistant.Lock::class.java, "front door") }
    "set the bedroom light to 50 percent" {
        check(en, "set the bedroom light to 50 percent", HomeAssistant.Set::class.java, "bedroom light")
    }
    "is the back door locked" { check(en, "is the back door locked", HomeAssistant.Query::class.java, "back door") }
    "ask home assistant to start the vacuum" {
        check(en, "ask home assistant to start the vacuum", HomeAssistant.Command::class.java, "start the vacuum")
    }

    "plain 'Licht an' stays the flashlight's" {
        // either Home Assistant scores lower, or its target is a bare light, which the skill drops
        val flash = Sentences.Flashlight["de"]!!
        for (input in listOf("schalte das licht aus", "mach das licht an", "licht an")) {
            val flashScore = best(flash, input).first
            val (haScore, ha) = best(de, input)
            val dropped = ha is HomeAssistant.OnOff && HomeAssistantFilter.isBareLight(ha.target.orEmpty())
            (dropped || haScore < flashScore) shouldBe true
        }
        HomeAssistantFilter.isBareLight("das Licht im Flur") shouldBe false
        HomeAssistantFilter.isBareLight(" the light ") shouldBe true
    }

    "filter keeps other skills' commands" {
        HomeAssistantFilter.isHomeTarget("die Taschenlampe") shouldBe false
        HomeAssistantFilter.isHomeTarget("den Wecker") shouldBe false
        HomeAssistantFilter.isHomeTarget("die Musik") shouldBe false
        HomeAssistantFilter.isHomeTarget("das Licht im Flur") shouldBe true
        HomeAssistantFilter.isCover("WhatsApp") shouldBe false
        HomeAssistantFilter.isCover("den Editor") shouldBe false
        HomeAssistantFilter.isCover("das Garagentor") shouldBe true
        HomeAssistantFilter.isCover("die Haustür") shouldBe true
        HomeAssistantFilter.isCover("das Wohnzimmerfenster") shouldBe true
        HomeAssistantFilter.isCover("the garage door") shouldBe true
        HomeAssistantFilter.isCover("the blinds") shouldBe true
    }

    "address parsing" {
        HomeAssistantApi.parseUrl("192.168.1.10:8123").toString() shouldBe "http://192.168.1.10:8123/"
        HomeAssistantApi.parseUrl("homeassistant.local:8123/").toString() shouldBe
            "http://homeassistant.local:8123/"
        HomeAssistantApi.parseUrl("https://ha.example.org/api").toString() shouldBe
            "https://ha.example.org/"
        HomeAssistantApi.parseUrl("  ") shouldBe null
        HomeAssistantApi.parseUrl("http://") shouldBe null
    }
})
