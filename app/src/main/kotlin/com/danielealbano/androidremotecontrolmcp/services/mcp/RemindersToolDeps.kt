package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotificationPoster
import com.danielealbano.androidremotecontrolmcp.services.reminders.ClockApp
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderClock
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderManager
import com.danielealbano.androidremotecontrolmcp.services.reminders.RemindersRearmer
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionManager
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledToolDirectory
import javax.inject.Inject

/**
 * What the reminders and scheduling tools act through: the agent's notifications, the reminders, the clock app, the
 * placeholders the agent holds, the clock, and the scheduled actions.
 */
class RemindersToolDeps
    @Inject
    constructor(
        val notificationPoster: AgentNotificationPoster,
        val reminderManager: ReminderManager,
        val clockApp: ClockApp,
        val placeholderSubstitutor: PlaceholderSubstitutor,
        val clock: ReminderClock,
        val scheduling: ScheduledActionToolDeps,
    )

/** What the scheduled action tools act through: the actions, the server's tools by name, and the alarms' re-arming. */
class ScheduledActionToolDeps
    @Inject
    constructor(
        val scheduledActions: ScheduledActionManager,
        val toolDirectory: ScheduledToolDirectory,
        val rearmer: RemindersRearmer,
    )
