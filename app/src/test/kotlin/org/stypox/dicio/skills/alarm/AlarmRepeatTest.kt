package org.stypox.dicio.skills.alarm

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.LocalDateTime

class AlarmRepeatTest : StringSpec({
    "werktags" {
        AlarmRepeat.parse("weck mich werktags um 6") shouldBe
            Pair(AlarmRepeat.WORKDAYS, "weck mich um 6")
    }
    "täglich and jeden Tag" {
        AlarmRepeat.parse("weck mich täglich um 7")?.first shouldBe AlarmRepeat.EVERY_DAY
        AlarmRepeat.parse("stell einen wecker für jeden tag um 7")?.first shouldBe
            AlarmRepeat.EVERY_DAY
    }
    "am Wochenende" {
        AlarmRepeat.parse("weck mich am wochenende um 9") shouldBe
            Pair(AlarmRepeat.WEEKEND, "weck mich um 9")
    }
    "jeden Montag, montags und donnerstags" {
        AlarmRepeat.parse("erinnere mich jeden montag um 8 an den müll")?.first shouldBe
            setOf(MONDAY)
        AlarmRepeat.parse("weck mich montags und donnerstags um 6") shouldBe
            Pair(setOf(MONDAY, THURSDAY), "weck mich um 6")
    }
    "a plain weekday is a one-off" {
        AlarmRepeat.parse("weck mich am montag um 7") shouldBe null
        AlarmRepeat.parse("wake me up on monday at 7") shouldBe null
    }
    "english" {
        AlarmRepeat.parse("wake me up every day at 7")?.first shouldBe AlarmRepeat.EVERY_DAY
        AlarmRepeat.parse("set an alarm for 6 on weekdays") shouldBe
            Pair(AlarmRepeat.WORKDAYS, "set an alarm for 6")
        AlarmRepeat.parse("wake me up mondays at 7")?.first shouldBe setOf(MONDAY)
    }
    "next repeat" {
        // Sunday 2026-12-20 22:15
        val now = LocalDateTime.of(2026, 12, 20, 22, 15)
        AlarmRepeat.next(now, 6, 0, AlarmRepeat.WORKDAYS) shouldBe LocalDateTime.of(2026, 12, 21, 6, 0)
        AlarmRepeat.next(now, 23, 0, AlarmRepeat.WEEKEND) shouldBe LocalDateTime.of(2026, 12, 20, 23, 0)
        AlarmRepeat.next(now, 7, 0, AlarmRepeat.WEEKEND) shouldBe LocalDateTime.of(2026, 12, 26, 7, 0)
        AlarmRepeat.next(now, 22, 15, setOf(java.time.DayOfWeek.SUNDAY)) shouldBe
            LocalDateTime.of(2026, 12, 27, 22, 15)
    }
    "mask round trip" {
        AlarmRepeat.fromMask(AlarmRepeat.toMask(AlarmRepeat.WEEKEND)) shouldBe AlarmRepeat.WEEKEND
    }
})
