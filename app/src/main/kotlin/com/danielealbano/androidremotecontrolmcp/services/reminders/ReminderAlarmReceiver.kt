package com.danielealbano.androidremotecontrolmcp.services.reminders

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.danielealbano.androidremotecontrolmcp.utils.Logger
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val NO_ID = -1L

/**
 * Receives the app's own alarms (not exported): a due reminder is posted at once, in [goAsync]'s time; a due scheduled
 * action is handed to WorkManager, whose time budget a tool call needs.
 */
@AndroidEntryPoint
class ReminderAlarmReceiver : BroadcastReceiver() {
    @Inject lateinit var reminderManager: ReminderManager

    @Inject lateinit var scheduledActionLauncher: ScheduledActionLauncher

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val id = intent.getLongExtra(EXTRA_ALARM_ID, NO_ID)
        if (id == NO_ID) return
        when (intent.action) {
            ACTION_SCHEDULED_ACTION_DUE -> scheduledActionLauncher.launch(id)
            ACTION_REMINDER_DUE -> postReminder(id)
        }
    }

    private fun postReminder(id: Long) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { reminderManager.fire(id) }.onFailure { Logger.e(TAG, "Could not post reminder $id", it) }
            pendingResult.finish()
        }
    }

    private companion object {
        const val TAG = "MCP:ReminderAlarm"
    }
}

/**
 * Arms the alarms again when Android may have dropped them, or may now make them exact: after a reboot, after an app
 * update, and when the user grants the exact alarm access.
 */
@AndroidEntryPoint
class ReminderRearmReceiver : BroadcastReceiver() {
    @Inject lateinit var rearmer: RemindersRearmer

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action !in REARM_ACTIONS) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching { rearmer.rearm() }.onFailure { Logger.e(TAG, "Could not arm the alarms again", it) }
            pendingResult.finish()
        }
    }

    private companion object {
        const val TAG = "MCP:ReminderRearm"
        val REARM_ACTIONS =
            setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            )
    }
}
