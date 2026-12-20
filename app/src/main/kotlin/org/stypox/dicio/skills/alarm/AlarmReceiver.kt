package org.stypox.dicio.skills.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fork: the alarm going off, the notification's buttons, and rescheduling after a reboot. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, -1)
        when (intent.action) {
            ACTION_FIRE -> AlarmScheduler.fire(context, id)
            ACTION_OFF -> AlarmScheduler.dismiss(context, id)
            ACTION_SNOOZE -> AlarmScheduler.snooze(context, id)
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> AlarmScheduler.rescheduleAll(context)
        }
    }

    companion object {
        const val ACTION_FIRE = "org.stypox.dicio.skills.alarm.FIRE"
        const val ACTION_OFF = "org.stypox.dicio.skills.alarm.OFF"
        const val ACTION_SNOOZE = "org.stypox.dicio.skills.alarm.SNOOZE"
    }
}
