package org.stypox.dicio.skills.alarm

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDateTime

class AlarmSkillTest : StringSpec({
    val now = LocalDateTime.of(2026, 12, 20, 22, 15, 30)

    "later today" {
        AlarmSkill.ringTime(now, LocalDateTime.of(2026, 12, 20, 23, 0)) shouldBe
            LocalDateTime.of(2026, 12, 20, 23, 0)
    }
    "already passed today rings tomorrow" {
        AlarmSkill.ringTime(now, LocalDateTime.of(2026, 12, 20, 7, 30)) shouldBe
            LocalDateTime.of(2026, 12, 21, 7, 30)
    }
    "same minute rings tomorrow" {
        AlarmSkill.ringTime(now, LocalDateTime.of(2026, 12, 20, 22, 15)) shouldBe
            LocalDateTime.of(2026, 12, 21, 22, 15)
    }
    "tomorrow stays tomorrow" {
        AlarmSkill.ringTime(now, LocalDateTime.of(2026, 12, 21, 6, 0)) shouldBe
            LocalDateTime.of(2026, 12, 21, 6, 0)
    }
    "day after tomorrow stays day after tomorrow" {
        AlarmSkill.ringTime(now, LocalDateTime.of(2026, 12, 22, 9, 0)) shouldBe
            LocalDateTime.of(2026, 12, 22, 9, 0)
    }
    "seconds are dropped" {
        AlarmSkill.ringTime(now, LocalDateTime.of(2026, 12, 21, 6, 0, 42)) shouldBe
            LocalDateTime.of(2026, 12, 21, 6, 0)
    }
    "labels lose articles and punctuation" {
        AlarmSkill.cleanLabel("den müll rausbringen.") shouldBe "Müll rausbringen"
        AlarmSkill.cleanLabel("  ") shouldBe null
    }
})
