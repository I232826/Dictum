package org.stypox.dicio.io.speech

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.util.Locale

class SpokenTextTest : StringSpec({
    fun de(s: String) = SpokenText.forTts(s, Locale.GERMANY)
    fun en(s: String) = SpokenText.forTts(s, Locale.US)

    "de time with Uhr" { de("Es ist 19:48 Uhr") shouldBe "Es ist 19 Uhr 48" }
    "de full hour" { de("Es ist 7:00 Uhr") shouldBe "Es ist 7 Uhr" }
    "de leading zero" { de("Wecker um 07:05") shouldBe "Wecker um 7 Uhr 5" }
    "de midnight" { de("um 0:30 Uhr") shouldBe "um 0 Uhr 30" }
    "de sentence end" { de("Der Wecker klingelt um 6:45.") shouldBe "Der Wecker klingelt um 6 Uhr 45." }
    "de degrees" { de("Es sind -3 °C") shouldBe "Es sind -3 Grad" }
    "de wind" { de("Wind 12 km/h") shouldBe "Wind 12 Kilometer pro Stunde" }
    "de no time" { de("Ein Verhältnis von 3:2") shouldBe "Ein Verhältnis von 3:2" }
    "de not a time" { de("Ergebnis 12:75") shouldBe "Ergebnis 12:75" }
    "de long" { de("Dauer 1:02:03") shouldBe "Dauer 1:02:03" }

    "en 24h" { en("Right now, it is 19:48") shouldBe "Right now, it is 19 48" }
    "en pm" { en("It is 7:48 PM") shouldBe "It is 7 48 PM" }
    "en oh" { en("Alarm at 7:05 am") shouldBe "Alarm at 7 oh 5 AM" }
    "en full hour pm" { en("It is 7:00 PM") shouldBe "It is 7 PM" }
    "en full hour 24h" { en("It is 19:00") shouldBe "It is 19 hundred" }
    "en degrees" { en("It is 5°C") shouldBe "It is 5 degrees Celsius" }
    "other language unchanged" { SpokenText.forTts("Sono le 19:48", Locale.ITALY) shouldBe "Sono le 19:48" }
})
