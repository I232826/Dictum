package org.stypox.dicio.skills.notes

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.stypox.dicio.skills.notes.NameMatcher.Match

class NameMatcherTest : StringSpec({
    val lists = listOf("Einkaufsliste", "Todo", "Shopping list", "Geschenke")

    "same name" { NameMatcher.resolve("einkaufsliste", lists) shouldBe Match.Close("Einkaufsliste") }
    "spaced compound" { NameMatcher.resolve("Einkaufs Liste", lists) shouldBe Match.Close("Einkaufsliste") }
    "without liste" { NameMatcher.resolve("Einkauf", lists) shouldBe Match.Close("Einkaufsliste") }
    "todo liste" { NameMatcher.resolve("todo liste", lists) shouldBe Match.Close("Todo") }
    "english list" { NameMatcher.resolve("shopping", lists) shouldBe Match.Close("Shopping list") }
    "typo" { NameMatcher.resolve("shoping list", lists) shouldBe Match.Close("Shopping list") }
    "umlaut-free" { NameMatcher.resolve("geschenkeliste", lists) shouldBe Match.Close("Geschenke") }
    "unrelated" { NameMatcher.resolve("Fitnessliste", lists) shouldBe Match.None }
    "empty" { NameMatcher.resolve("", lists) shouldBe Match.None }
    "no lists" { NameMatcher.resolve("todo", emptyList()) shouldBe Match.None }
    "item typo" { NameMatcher.resolve("eier", listOf("Milch", "Eier", "Brot")) shouldBe Match.Close("Eier") }
    "item plural" { NameMatcher.resolve("egg", listOf("Milk", "Eggs")) shouldBe Match.Close("Eggs") }
    "item maybe" { NameMatcher.resolve("Bort", listOf("Milch", "Brot")) shouldBe Match.Maybe("Brot") }

    "clean list name" {
        NotesSkill.cleanListName("die Einkaufsliste") shouldBe "Einkaufsliste"
        NotesSkill.cleanListName("my shopping list") shouldBe "Shopping list"
        NotesSkill.cleanListName("meine todo liste hinzu") shouldBe "Todo liste"
    }
})
