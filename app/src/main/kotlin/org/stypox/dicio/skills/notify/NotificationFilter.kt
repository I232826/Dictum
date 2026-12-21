package org.stypox.dicio.skills.notify

import org.stypox.dicio.skills.notes.NameMatcher

/**
 * Fork: picks which notifications are worth reading out. Pure Kotlin, so it is unit-testable.
 * By default only messages (chats, SMS, mails, calls) are read, newest first: when using the
 * phone hands-free, "an update is available" or "USB debugging connected" don't matter.
 */
object NotificationFilter {

    /** Messengers and mail apps, for those that don't mark their notifications as messages. */
    val KNOWN_MESSENGERS = setOf(
        "com.whatsapp", "com.whatsapp.w4b",
        "org.thoughtcrime.securesms", // Signal
        "org.telegram.messenger", "org.telegram.messenger.web", "org.telegram.plus",
        "org.thunderdog.challegram", // Telegram X
        "ch.threema.app", "ch.threema.app.libre",
        "im.vector.app", "io.element.android.x", // Element
        "chat.schildi.android", "de.spiritcroc.riotx", // SchildiChat
        "com.facebook.orca", "com.instagram.android",
        "com.discord", "com.Slack", "com.microsoft.teams",
        "eu.siacs.conversations", "im.conversations.android", "chat.delta",
        "com.google.android.apps.messaging", "com.samsung.android.messaging",
        "org.fossify.messages", "com.simplemobiletools.smsmessenger", "com.moez.QKSMS",
        "com.google.android.gm", "com.fsck.k9", "net.thunderbird.android",
        "com.microsoft.office.outlook", "ch.protonmail.android", "de.tutao.tutanota",
        "com.google.android.dialer", "com.android.dialer",
    )

    fun isMessage(n: Notification): Boolean = n.isMessage || n.packageName in KNOWN_MESSENGERS

    /** Messages only, without ongoing ones and duplicate summaries, newest first. */
    fun messages(all: List<Notification>): List<Notification> =
        readable(all).filter(::isMessage)

    /** Everything that is not ongoing (music, navigation, ...), without summaries, newest first. */
    fun readable(all: List<Notification>): List<Notification> {
        val withChildren = all.filter { !it.isGroupSummary }.map { it.packageName }.toSet()
        return all
            .filter { !it.isOngoing }
            // "5 new messages" summaries repeat what the single notifications already say
            .filter { !(it.isGroupSummary && it.packageName in withChildren) }
            .sortedByDescending { it.postTime }
    }

    /**
     * Notifications from the app or the person (title) that was said, e.g. "WhatsApp" or "Anna".
     * Searches all readable ones, since the user asked for this source explicitly.
     */
    fun fromSource(all: List<Notification>, spoken: String): List<Notification> {
        val said = NameMatcher.key(cleanSource(spoken))
        if (said.isEmpty()) return listOf()
        val candidates = readable(all)
        val scores = candidates.map { n -> n to score(said, n) }
        val best = scores.maxOfOrNull { it.second } ?: return listOf()
        val threshold = if (best >= CLOSE) CLOSE else MAYBE
        if (best < threshold) return listOf()
        return scores.filter { it.second >= threshold }.map { it.first }
    }

    /** "meine WhatsApp", "the Signal" → "WhatsApp", "Signal" */
    fun cleanSource(spoken: String): String =
        spoken.trim().split(Regex("\\s+"))
            .dropWhile { it.lowercase() in FILLER_WORDS }
            .joinToString(" ")

    private val FILLER_WORDS = setOf(
        "my", "the", "from", "on", "in", "meine", "meinen", "mein", "die", "der", "den", "dem",
        "von", "aus", "auf",
    )

    private fun score(said: String, n: Notification): Float {
        val names = listOf(n.appName, n.title) +
            // "Anna" should also find "Anna Schmidt"
            n.title.split(' ').filter { it.length >= 3 }
        return names.maxOf { NameMatcher.similarity(said, NameMatcher.key(it)) }
    }

    private const val CLOSE = 0.75f
    private const val MAYBE = 0.6f
}
