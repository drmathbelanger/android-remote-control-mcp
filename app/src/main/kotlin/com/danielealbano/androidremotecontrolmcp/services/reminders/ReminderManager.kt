package com.danielealbano.androidremotecontrolmcp.services.reminders

import com.danielealbano.androidremotecontrolmcp.utils.Logger
import javax.inject.Inject

private const val TAG = "MCP:Reminders"

/** A reminder just created, and whether its alarm is exact (false: Android may post it some minutes late). */
data class CreatedReminder(
    val reminder: Reminder,
    val exact: Boolean,
)

/** Reminders: notifications posted at a set time by an alarm, kept across restarts and reboots. */
interface ReminderManager {
    /** Creates a reminder for [notification] at [triggerAtMs]; null when [MAX_PENDING_REMINDERS] already wait. */
    suspend fun create(
        notification: AgentNotification,
        triggerAtMs: Long,
    ): CreatedReminder?

    /** The reminders still waiting, the soonest first. */
    suspend fun pending(): List<Reminder>

    /** Cancels the waiting reminder [id]; false when no reminder [id] waits. */
    suspend fun cancel(id: Long): Boolean

    /** Posts the due reminder [id] and forgets it; nothing when it no longer waits (cancelled, or already posted). */
    suspend fun fire(id: Long)

    /** Arms again the alarm of every waiting reminder, after a reboot, an app update or a stop of the app. */
    suspend fun rearm()
}

/** [ReminderManager] on the stored reminders, Android's alarms and the agent's notification categories. */
class ReminderManagerImpl
    @Inject
    constructor(
        private val repository: ReminderRepository,
        private val alarms: AlarmScheduler,
        private val poster: AgentNotificationPoster,
        private val clock: ReminderClock,
    ) : ReminderManager {
        override suspend fun create(
            notification: AgentNotification,
            triggerAtMs: Long,
        ): CreatedReminder? {
            val reminder = repository.add(notification, triggerAtMs, clock.nowMs()) ?: return null
            return CreatedReminder(reminder, alarms.schedule(AlarmKind.REMINDER, reminder.id, reminder.triggerAtMs))
        }

        override suspend fun pending(): List<Reminder> = repository.all()

        override suspend fun cancel(id: Long): Boolean {
            val removed = repository.remove(id) != null
            if (removed) alarms.cancel(AlarmKind.REMINDER, id)
            return removed
        }

        override suspend fun fire(id: Long) {
            val reminder = repository.remove(id) ?: return
            poster.unavailableReason(reminder.notification.importance)?.let { reason ->
                Logger.w(TAG, "Reminder $id is due but cannot show: $reason")
            }
            poster.post(reminder.notification, null)
        }

        override suspend fun rearm() {
            repository.all().forEach { alarms.schedule(AlarmKind.REMINDER, it.id, it.triggerAtMs) }
        }
    }
