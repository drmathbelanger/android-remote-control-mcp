package com.danielealbano.androidremotecontrolmcp.services.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** The action of the alarm broadcast that posts a due reminder. */
const val ACTION_REMINDER_DUE = "com.danielealbano.androidremotecontrolmcp.action.REMINDER_DUE"

/** The action of the alarm broadcast that runs a due scheduled action. */
const val ACTION_SCHEDULED_ACTION_DUE = "com.danielealbano.androidremotecontrolmcp.action.SCHEDULED_ACTION_DUE"

/** The extra of an alarm broadcast that carries the id of its reminder or scheduled action. */
const val EXTRA_ALARM_ID = "com.danielealbano.androidremotecontrolmcp.extra.ALARM_ID"

/** What an alarm of the app wakes the phone for. */
enum class AlarmKind(
    val action: String,
    val scheme: String,
) {
    REMINDER(ACTION_REMINDER_DUE, "arc-reminder"),
    SCHEDULED_ACTION(ACTION_SCHEDULED_ACTION_DUE, "arc-scheduled-action"),
}

/** Wakes the phone at a given time, through Android's alarms, which survive the app being stopped (not a reboot). */
interface AlarmScheduler {
    /** True when Android lets the app set exact alarms (Settings, Apps, Special app access, Alarms & reminders). */
    fun canScheduleExact(): Boolean

    /**
     * Arms, or arms again, the alarm of [kind] for [id] at [triggerAtMs] (epoch milliseconds); a time already past
     * fires at once. Returns true when the alarm is exact, false when Android may deliver it some minutes late.
     */
    fun schedule(
        kind: AlarmKind,
        id: Long,
        triggerAtMs: Long,
    ): Boolean

    /** Disarms the alarm of [kind] for [id]; nothing when it is not armed. */
    fun cancel(
        kind: AlarmKind,
        id: Long,
    )
}

/** [AlarmScheduler] on [AlarmManager], waking the phone even in Doze; inexact when exact alarms are not allowed. */
class AlarmSchedulerImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : AlarmScheduler {
        private val alarmManager: AlarmManager
            get() = context.getSystemService(AlarmManager::class.java)

        override fun canScheduleExact(): Boolean = alarmManager.canScheduleExactAlarms()

        override fun schedule(
            kind: AlarmKind,
            id: Long,
            triggerAtMs: Long,
        ): Boolean {
            val operation = pendingIntentOf(kind, id)
            val exact = canScheduleExact() && setExact(triggerAtMs, operation)
            if (!exact) alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, operation)
            return exact
        }

        override fun cancel(
            kind: AlarmKind,
            id: Long,
        ) {
            alarmManager.cancel(pendingIntentOf(kind, id))
        }

        private fun setExact(
            triggerAtMs: Long,
            operation: PendingIntent,
        ): Boolean =
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, operation)
                true
            } catch (_: SecurityException) {
                // The exact alarm access was withdrawn between the check and the call
                false
            }

        // One pending intent per alarm: its data URI makes it distinct, so arming again replaces it
        private fun pendingIntentOf(
            kind: AlarmKind,
            id: Long,
        ): PendingIntent {
            val intent =
                Intent(context, ReminderAlarmReceiver::class.java)
                    .setAction(kind.action)
                    .setData(Uri.parse("${kind.scheme}:$id"))
                    .putExtra(EXTRA_ALARM_ID, id)
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
