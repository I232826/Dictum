package org.stypox.dicio.skills.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import org.stypox.dicio.MainActivity
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Fork: alarms are rung by this app (not the Clock app), so they can be turned off, snoozed and
 * deleted from the card or by voice, and vanish once they rang. They are scheduled with
 * [AlarmManager.setAlarmClock], which wakes the phone exactly and shows the alarm icon.
 */
object AlarmScheduler {
    private val TAG = AlarmScheduler::class.simpleName
    const val SNOOZE_MINUTES = 10L
    private const val MISSED_GRACE_MILLIS = 60_000L

    fun add(context: Context, time: LocalDateTime, label: String?, reminder: Boolean): AlarmEntry {
        val millis = time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val entry = AlarmRepository.add(context, millis, label, reminder)
        schedule(context, entry)
        return entry
    }

    /** deletes an upcoming alarm, or turns a ringing one off */
    fun delete(context: Context, id: Int) {
        Log.i(TAG, "Deleting alarm $id")
        cancel(context, id)
        AlarmRepository.remove(context, id)
        if (AlarmRepository.ringing.value == id) AlarmRingService.stop(context)
    }

    fun snooze(context: Context, id: Int) {
        Log.i(TAG, "Snoozing alarm $id")
        val entry = AlarmRepository.get(context, id) ?: return
        val later = entry.copy(epochMillis = System.currentTimeMillis() + SNOOZE_MINUTES * 60_000)
        AlarmRepository.update(context, later)
        schedule(context, later)
        if (AlarmRepository.ringing.value == id) AlarmRingService.stop(context)
    }

    /** after a reboot: alarms missed while the phone was off are dropped, the rest scheduled */
    fun rescheduleAll(context: Context) {
        val now = System.currentTimeMillis()
        for (entry in AlarmRepository.alarms(context).value) {
            if (entry.epochMillis < now - MISSED_GRACE_MILLIS) {
                AlarmRepository.remove(context, entry.id)
            } else {
                schedule(context, entry)
            }
        }
    }

    /** the alarm went off: ring it */
    fun fire(context: Context, id: Int) {
        if (AlarmRepository.get(context, id) == null) return // deleted in the meantime
        ContextCompat.startForegroundService(
            context,
            Intent(context, AlarmRingService::class.java).putExtra(EXTRA_ID, id),
        )
    }

    private fun schedule(context: Context, entry: AlarmEntry) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val operation = firePendingIntent(context, entry.id)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            manager.canScheduleExactAlarms()
        if (canExact) {
            val show = PendingIntent.getActivity(
                context, entry.id, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(entry.epochMillis, show), operation)
        } else {
            Log.w(TAG, "Exact alarms not allowed, the alarm may ring a little late")
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.epochMillis, operation)
        }
    }

    private fun cancel(context: Context, id: Int) =
        context.getSystemService(AlarmManager::class.java).cancel(firePendingIntent(context, id))

    private fun firePendingIntent(context: Context, id: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, id,
            Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE)
                .putExtra(EXTRA_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    const val EXTRA_ID = "org.stypox.dicio.skills.alarm.ID"
}
