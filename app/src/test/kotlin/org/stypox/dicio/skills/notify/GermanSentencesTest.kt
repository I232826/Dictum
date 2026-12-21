package org.stypox.dicio.skills.notify

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.floats.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import org.dicio.skill.standard.StandardRecognizerData
import org.dicio.skill.standard.util.MatchHelper
import org.stypox.dicio.sentences.Sentences

/** Fork: the German (and new English) phrasings of joke, flashlight and notify are recognized. */
class GermanSentencesTest : StringSpec({
    fun <T> best(data: StandardRecognizerData<T>, input: String): Pair<Float, T> {
        val (score, result) = data.score(MatchHelper(null, input), input)
        return score.scoreIn01Range() to result
    }

    fun <T> check(data: StandardRecognizerData<T>, input: String, expected: T) {
        val (score, result) = best(data, input)
        // captures keep the surrounding spaces, NotifySkill trims them
        (if (result is Sentences.Notify.From) Sentences.Notify.From(result.source?.trim()) else result) shouldBe expected
        score shouldBeGreaterThan 0.8f
    }

    val joke = Sentences.Joke["de"]!!
    val flash = Sentences.Flashlight["de"]!!
    val notifyDe = Sentences.Notify["de"]!!
    val notifyEn = Sentences.Notify["en"]!!

    "Erzähle mir einen Witz" { check(joke, "Erzähle mir einen Witz", Sentences.Joke.Command) }
    "erzähl noch einen witz" { check(joke, "erzähl noch einen witz", Sentences.Joke.Command) }
    "kennst du einen guten Witz" { check(joke, "kennst du einen guten Witz", Sentences.Joke.Command) }
    "bring mich zum lachen" { check(joke, "bring mich zum lachen", Sentences.Joke.Command) }

    "Taschenlampe einschalten" { check(flash, "Taschenlampe einschalten", Sentences.Flashlight.TurnOn) }
    "mach die Taschenlampe an" { check(flash, "mach die Taschenlampe an", Sentences.Flashlight.TurnOn) }
    "Taschenlampe aus" { check(flash, "Taschenlampe aus", Sentences.Flashlight.TurnOff) }
    "schalte das licht aus" { check(flash, "schalte das licht aus", Sentences.Flashlight.TurnOff) }

    "Wie lautet meine Benachrichtigung?" {
        check(notifyDe, "Wie lautet meine Benachrichtigung?", Sentences.Notify.Notifications)
    }
    "lies meine Nachrichten vor" { check(notifyDe, "lies meine Nachrichten vor", Sentences.Notify.Notifications) }
    "habe ich neue Nachrichten" { check(notifyDe, "habe ich neue Nachrichten", Sentences.Notify.Notifications) }
    "lies die Nachrichten von Anna vor" {
        check(notifyDe, "lies die Nachrichten von Anna vor", Sentences.Notify.From("Anna"))
    }
    "lies meine WhatsApp Nachrichten vor" {
        check(notifyDe, "lies meine WhatsApp Nachrichten vor", Sentences.Notify.From("WhatsApp"))
    }
    "was hat Ben geschrieben" { check(notifyDe, "was hat Ben geschrieben", Sentences.Notify.From("Ben")) }
    "lies die letzte Nachricht vor" {
        check(notifyDe, "lies die letzte Nachricht vor", Sentences.Notify.Latest)
    }
    "lies alle Benachrichtigungen vor" {
        check(notifyDe, "lies alle Benachrichtigungen vor", Sentences.Notify.All)
    }

    "read my notifications" { check(notifyEn, "read my notifications", Sentences.Notify.Notifications) }
    "read my messages from Anna" {
        check(notifyEn, "read my messages from Anna", Sentences.Notify.From("Anna"))
    }
    "what did Ben write" { check(notifyEn, "what did Ben write", Sentences.Notify.From("Ben")) }
    "read my latest message" { check(notifyEn, "read my latest message", Sentences.Notify.Latest) }
    "read all my notifications" { check(notifyEn, "read all my notifications", Sentences.Notify.All) }
})
