package org.stypox.dicio.skills.notify

import android.app.Notification.CATEGORY_CALL
import android.app.Notification.CATEGORY_EMAIL
import android.app.Notification.CATEGORY_MESSAGE
import android.app.Notification.FLAG_GROUP_SUMMARY
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat

open class NotifyHandler: NotificationListenerService() {
    companion object Companion {
        private const val TAG: String = "NotifyHandler"
        var Instance: NotifyHandler? = null
        /** Fork: how many of the latest messages of a conversation are read out */
        private const val MESSAGES_PER_CONVERSATION = 3
    }

    override fun onCreate() {
        super.onCreate()
        Instance = this
    }

    override fun onDestroy() {
        super.onDestroy()
        Instance = null
    }

    /** All active notifications, unfiltered; see [NotificationFilter] for picking from them. */
    fun getActiveNotificationsList(): List<Notification> {
        // getActiveNotifications() can only be run in NotificationListenerService() class
        return getActiveNotifications().mapNotNull(::toNotification)
    }

    private fun toNotification(sbn: StatusBarNotification): Notification? {
        val extras = sbn.notification.extras
        // Fork: messengers often use styled text (CharSequence), which getString() returns as null
        val title = extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString()
        var message = extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString()

        val style = try {
            NotificationCompat.MessagingStyle
                .extractMessagingStyleFromNotification(sbn.notification)
        } catch (e: Exception) {
            null
        }
        if (style != null && style.messages.isNotEmpty()) {
            // read the last few messages of the conversation, with the sender in group chats
            message = style.messages.takeLast(MESSAGES_PER_CONVERSATION).joinToString(". ") {
                val sender = it.person?.name?.toString()
                if (style.isGroupConversation && !sender.isNullOrBlank()) {
                    "$sender: ${it.text}"
                } else {
                    it.text.toString()
                }
            }
        }

        if (title.isNullOrBlank() && message.isNullOrBlank()) {
            return null // skip empty notifications (like from android_system)
        }

        val appName = try {
            val appInfo = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            Log.e(TAG, "Could not get app name", e)
            ""
        }

        val category = sbn.notification.category
        return Notification(
            appName = appName,
            title = title ?: "",
            message = message ?: "",
            packageName = sbn.packageName,
            isMessage = style != null || category in MESSAGE_CATEGORIES,
            isOngoing = sbn.isOngoing,
            isGroupSummary = (sbn.notification.flags and FLAG_GROUP_SUMMARY) != 0,
            postTime = sbn.postTime,
        )
    }
}

/** Fork: categories that come from people (messages, mails, calls), not from apps or the system */
private val MESSAGE_CATEGORIES = setOf(
    CATEGORY_MESSAGE, CATEGORY_EMAIL, CATEGORY_CALL, "missed_call",
)

/**
 * Either [message] or [title] will be non-empty
 */
data class Notification(
    val appName: String,
    val title: String,
    val message: String,
    // Fork: used to pick the notifications worth reading out
    val packageName: String = "",
    /** the app marked it as a message, mail or call (category or messaging style) */
    val isMessage: Boolean = false,
    val isOngoing: Boolean = false,
    val isGroupSummary: Boolean = false,
    val postTime: Long = 0,
)
