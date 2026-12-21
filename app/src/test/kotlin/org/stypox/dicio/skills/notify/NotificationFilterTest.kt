package org.stypox.dicio.skills.notify

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

class NotificationFilterTest : StringSpec({
    val anna = Notification("WhatsApp", "Anna Schmidt", "Kommst du heute?",
        packageName = "com.whatsapp", isMessage = true, postTime = 30)
    val waSummary = Notification("WhatsApp", "WhatsApp", "2 neue Nachrichten",
        packageName = "com.whatsapp", isGroupSummary = true, postTime = 31)
    val signal = Notification("Signal", "Ben", "Ok", // not marked, but a known messenger
        packageName = "org.thoughtcrime.securesms", postTime = 20)
    val update = Notification("System", "Update verfügbar", "Jetzt installieren",
        packageName = "com.google.android.gms", postTime = 40)
    val music = Notification("Metrolist", "Song", "Artist",
        packageName = "com.metrolist.music", isOngoing = true, postTime = 50)
    val sms = Notification("Messages", "+49 0000 000", "Dein Code",
        packageName = "org.example.sms", isMessage = true, postTime = 10)
    val all = listOf(sms, music, update, signal, waSummary, anna)

    "only messages, newest first, no summary" {
        NotificationFilter.messages(all) shouldBe listOf(anna, signal, sms)
    }
    "everything readable skips ongoing and summaries" {
        NotificationFilter.readable(all) shouldBe listOf(update, anna, signal, sms)
    }
    "lonely summary is kept" {
        NotificationFilter.readable(listOf(waSummary)) shouldBe listOf(waSummary)
    }
    "by app" { NotificationFilter.fromSource(all, "WhatsApp") shouldBe listOf(anna) }
    "by app with article" { NotificationFilter.fromSource(all, "meine signal") shouldBe listOf(signal) }
    "by first name" { NotificationFilter.fromSource(all, "anna") shouldBe listOf(anna) }
    "by misheard app" { NotificationFilter.fromSource(all, "whats app") shouldBe listOf(anna) }
    "unknown source" { NotificationFilter.fromSource(all, "Telegram") shouldBe listOf() }
    "empty source" { NotificationFilter.fromSource(all, "") shouldBe listOf() }
})
