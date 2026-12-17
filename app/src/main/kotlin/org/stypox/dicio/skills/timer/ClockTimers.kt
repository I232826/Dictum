package org.stypox.dicio.skills.timer

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.util.Log
import kotlinx.coroutines.delay
import org.stypox.dicio.skills.notify.NotifyHandler
import java.time.Duration

/**
 * Fork: timers are handed to the phone's Clock app (notification, stop, pause, +1 min, editing,
 * survives Dicio being closed). Every function returns false if no app handles the request, so
 * that callers can fall back to Dicio's own in-memory timers.
 */
object ClockTimers {
    private val TAG = ClockTimers::class.simpleName
    private const val MAX_LENGTH_SECONDS = 86_400L // limit documented for EXTRA_LENGTH
    private const val SHOW_AFTER_DISMISS_MILLIS = 700L
    private const val AOSP_CLOCK_PACKAGE = "com.android.deskclock"
    private const val AOSP_EXPIRED_TIMERS_ID = Int.MAX_VALUE - 3
    private const val ACTION_DISMISS_TIMER = "android.intent.action.DISMISS_TIMER" // API 28

    fun set(context: Context, duration: Duration, name: String?): Boolean =
        start(context, Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, duration.seconds.coerceIn(1, MAX_LENGTH_SECONDS).toInt())
            if (!name.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, name)
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        })

    fun show(context: Context): Boolean =
        start(context, Intent(AlarmClock.ACTION_SHOW_TIMERS))

    enum class StopResult { STOPPED_RINGING, SHOWN, FAILED }

    /**
     * Stops a ringing timer if possible; otherwise sends the standard dismiss request and shows
     * the timer list, so that running timers can be stopped or edited there.
     */
    suspend fun stopRinging(context: Context): StopResult {
        if (pressStopOnRingingTimerNotification()) {
            return StopResult.STOPPED_RINGING
        }
        start(context, Intent(ACTION_DISMISS_TIMER))
        // the Clock app handles both requests in one single-instance activity: if SHOW_TIMERS
        // arrives while it is still handling DISMISS_TIMER, it is delivered there and ignored
        delay(SHOW_AFTER_DISMISS_MILLIS)
        return if (show(context)) StopResult.SHOWN else StopResult.FAILED
    }

    /**
     * AOSP's Clock ignores DISMISS_TIMER while a timer rings ("no expired timers"), so, when the
     * user granted notification access, press the first button ("Stop") of its ringing-timer
     * notification instead. That notification always has the ID Integer.MAX_VALUE - 3 in AOSP
     * DeskClock, which keeps ringing alarms (other IDs) untouched.
     */
    private fun pressStopOnRingingTimerNotification(): Boolean {
        val listener = NotifyHandler.Instance ?: return false
        val notification = try {
            listener.activeNotifications
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification access not granted", e)
            return false
        }.firstOrNull { it.packageName == AOSP_CLOCK_PACKAGE && it.id == AOSP_EXPIRED_TIMERS_ID }
            ?: return false

        val stopAction = notification.notification.actions?.firstOrNull() ?: return false
        return try {
            stopAction.actionIntent.send()
            true
        } catch (e: PendingIntent.CanceledException) {
            Log.w(TAG, "Clock stop action was canceled", e)
            false
        }
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "No clock app handles ${intent.action}", e)
        false
    } catch (e: SecurityException) {
        Log.w(TAG, "Not allowed to send ${intent.action}", e)
        false
    }
}
