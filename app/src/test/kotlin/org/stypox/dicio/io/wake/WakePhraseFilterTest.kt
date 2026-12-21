package org.stypox.dicio.io.wake

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

class WakePhraseFilterTest : StringSpec({
    val phrases = listOf("Hey Computer")

    "only the wake phrase leaves nothing" {
        WakePhraseFilter.strip("Hey Computer.", phrases) shouldBe ""
        WakePhraseFilter.strip("Hey Computer!", phrases) shouldBe ""
        WakePhraseFilter.strip("hey, computer", phrases) shouldBe ""
    }

    "the command after the wake phrase is kept" {
        WakePhraseFilter.strip("Hey Computer, stell einen Timer.", phrases) shouldBe
            "stell einen Timer."
        WakePhraseFilter.strip("Excuse me. Hey Computer. Timer.", phrases) shouldBe "Timer."
        WakePhraseFilter.strip("Computer, wie spät ist es?", phrases) shouldBe "wie spät ist es?"
    }

    "text without the wake phrase near the start is unchanged" {
        WakePhraseFilter.strip("Stelle einen Timer.", phrases) shouldBe "Stelle einen Timer."
        WakePhraseFilter.strip("Time of 10 Minuten.", phrases) shouldBe "Time of 10 Minuten."
        WakePhraseFilter.strip("suche nach einem neuen Computer", phrases) shouldBe
            "suche nach einem neuen Computer"
        WakePhraseFilter.strip("Hallo", listOf()) shouldBe "Hallo"
    }

    "alternatives that only held the wake phrase are dropped" {
        WakePhraseFilter.strip(
            listOf(Pair("Hey Computer.", 0.9f), Pair("Hey Computer Timer", 0.5f)),
            phrases,
        ) shouldBe listOf(Pair("Timer", 0.5f))
    }
})
