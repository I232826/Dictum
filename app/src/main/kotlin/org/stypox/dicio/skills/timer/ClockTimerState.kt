package org.stypox.dicio.skills.timer

import androidx.annotation.RequiresApi
import android.os.Build
import android.content.Context
import android.graphics.drawable.Icon
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import org.stypox.dicio.skills.notify.NotifyHandler

/** Fork: what the Clock app's timer notification says right now. */
sealed interface ClockTimerState {
    /** One timer, running: it rings at [endElapsedRealtime] (see [SystemClock.elapsedRealtime]). */
    data class Running(val endElapsedRealtime: Long) : ClockTimerState

    /** One timer, paused with [remainingMillis] left. */
    data class Paused(val remainingMillis: Long) : ClockTimerState

    /**
     * Several timers: the notification shows the countdown of the one that ends first, at
     * [firstEndElapsedRealtime], but can't say which timer that is or whether it is paused.
     */
    data class Several(val firstEndElapsedRealtime: Long?) : ClockTimerState

    /** A timer is ringing. */
    data object Ringing : ClockTimerState

    /** No timer notification: no timer is running or paused. */
    data object NoTimer : ClockTimerState

    /** Can't tell: no notification access, or a Clock app other than AOSP's. */
    data object Unknown : ClockTimerState
}

/**
 * Fork: reads the state of the Clock app's timers from its notification, so that the timer
 * bubble follows pause, "+1 min" and stop done in the Clock app. Only AOSP DeskClock
 * (`com.android.deskclock`) is understood, and only with notification access.
 *
 * AOSP DeskClock shows unexpired timers in one notification (ID `Int.MAX_VALUE - 2`) with a custom
 * layout holding a count-down [Chronometer], whose base is the end time in elapsed realtime. The
 * layout is rebuilt here with the public [android.widget.RemoteViews.apply]. Whether the timer is
 * paused or there are several timers is told by the action icons (pause / start / reset), which
 * doesn't depend on the language.
 */
object ClockTimerStateReader {
    private val TAG = ClockTimerStateReader::class.simpleName
    private const val AOSP_CLOCK_PACKAGE = "com.android.deskclock"
    private const val AOSP_UNEXPIRED_TIMERS_ID = Int.MAX_VALUE - 2
    private const val AOSP_EXPIRED_TIMERS_ID = Int.MAX_VALUE - 3

    // rebuilding the layout is not free: reuse the result while the notification is unchanged
    private var cachedKey: Pair<String, Long>? = null
    private var cachedState: ClockTimerState = ClockTimerState.Unknown

    /** Must be called on the main thread, since it inflates the notification's views. */
    fun read(context: Context): ClockTimerState {
        val listener = NotifyHandler.Instance ?: return ClockTimerState.Unknown
        val notifications = try {
            listener.activeNotifications ?: return ClockTimerState.Unknown
        } catch (e: SecurityException) {
            return ClockTimerState.Unknown
        }
        if (!isInstalled(context, AOSP_CLOCK_PACKAGE)) {
            return ClockTimerState.Unknown
        }

        val clock = notifications.filter { it.packageName == AOSP_CLOCK_PACKAGE }
        if (clock.any { it.id == AOSP_EXPIRED_TIMERS_ID }) {
            return ClockTimerState.Ringing
        }
        val unexpired = clock.firstOrNull { it.id == AOSP_UNEXPIRED_TIMERS_ID }
            ?: return ClockTimerState.NoTimer

        val key = Pair(unexpired.key, unexpired.postTime)
        if (key != cachedKey) {
            // fork: reading the Clock's timer needs Android 9 (icon details); older versions
            // count down on their own, as without notification access
            cachedState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                parse(context, unexpired)
            } else {
                ClockTimerState.Unknown
            }
            cachedKey = key
        }
        return cachedState
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun parse(context: Context, sbn: StatusBarNotification): ClockTimerState {
        val iconNames = sbn.notification.actions.orEmpty()
            .mapNotNull { iconName(context, it.getIcon(), sbn.packageName) }
        val paused = when {
            iconNames.any { it.contains("pause") } -> false
            iconNames.any { it.contains("start") || it.contains("play") } -> true
            else -> null // several timers: a single "reset all" action
        }

        @Suppress("DEPRECATION") // still where custom layouts are, also with DecoratedCustomViewStyle
        val remoteViews = sbn.notification.contentView ?: return ClockTimerState.Unknown
        val chronometer = try {
            findChronometer(remoteViews.apply(context, FrameLayout(context)))
        } catch (e: Exception) {
            Log.w(TAG, "Could not read the Clock's timer notification", e)
            null
        } ?: return if (paused == null) ClockTimerState.Several(null) else ClockTimerState.Unknown
        if (!chronometer.isCountDown) {
            return if (paused == null) ClockTimerState.Several(null) else ClockTimerState.Unknown
        }

        return if (paused == null) {
            ClockTimerState.Several(chronometer.base)
        } else if (paused) {
            // the base was computed when the notification was posted, and stays still while paused
            val elapsedAtPost = SystemClock.elapsedRealtime() -
                (System.currentTimeMillis() - sbn.postTime)
            ClockTimerState.Paused((chronometer.base - elapsedAtPost).coerceAtLeast(0))
        } else {
            ClockTimerState.Running(chronometer.base)
        }
    }

    private fun findChronometer(view: View): Chronometer? {
        if (view is Chronometer) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findChronometer(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun iconName(context: Context, icon: Icon?, notificationPackage: String): String? {
        if (icon == null || icon.type != Icon.TYPE_RESOURCE) return null
        // the package is empty when the icon came through the notification as a plain id
        val pkg = icon.resPackage.takeUnless { it.isNullOrEmpty() } ?: notificationPackage
        return try {
            context.packageManager.getResourcesForApplication(pkg)
                .getResourceEntryName(icon.resId)
        } catch (e: Exception) {
            null
        }
    }

    private fun isInstalled(context: Context, pkg: String): Boolean = try {
        context.packageManager.getApplicationInfo(pkg, 0)
        true
    } catch (e: Exception) {
        false
    }
}
