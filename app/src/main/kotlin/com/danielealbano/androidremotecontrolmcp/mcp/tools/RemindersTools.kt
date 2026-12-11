package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.services.mcp.RemindersToolDeps

/**
 * Registers the reminders and scheduling tools: the agent's notifications, reminders, the clock app's alarms and
 * timers, and scheduled actions. It first attaches this server's tools to the scheduled actions, which call them by
 * name, and arms again the alarms a stop of the app may have dropped.
 *
 * Called from [com.danielealbano.androidremotecontrolmcp.services.mcp.McpToolRegistration.registerAll].
 */
fun registerRemindersTools(
    registrar: LoggedToolRegistrar,
    deps: RemindersToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    deps.scheduling.toolDirectory.attach(toolNamePrefix, registrar::registeredHandler)
    deps.scheduling.rearmer.rearmInBackground()
    registerNotificationAndReminderTools(registrar, deps, toolNamePrefix, perms)
    registerClockTools(registrar, deps, toolNamePrefix, perms)
    registerScheduledActionTools(registrar, deps, toolNamePrefix, perms)
}

private fun registerNotificationAndReminderTools(
    registrar: LoggedToolRegistrar,
    deps: RemindersToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    val poster = deps.notificationPoster
    if (perms.isToolEnabled(PostNotificationHandler.TOOL_NAME)) {
        PostNotificationHandler(poster, deps.placeholderSubstitutor).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(CancelPostedNotificationHandler.TOOL_NAME)) {
        CancelPostedNotificationHandler(poster).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListPostedNotificationsHandler.TOOL_NAME)) {
        ListPostedNotificationsHandler(poster).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(CreateReminderHandler.TOOL_NAME)) {
        val context = ReminderToolContext(deps.reminderManager, poster, deps.placeholderSubstitutor, deps.clock)
        CreateReminderHandler(context).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListRemindersHandler.TOOL_NAME)) {
        ListRemindersHandler(deps.reminderManager).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(CancelReminderHandler.TOOL_NAME)) {
        CancelReminderHandler(deps.reminderManager).register(registrar, toolNamePrefix)
    }
}

private fun registerClockTools(
    registrar: LoggedToolRegistrar,
    deps: RemindersToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    val clockApp = deps.clockApp
    if (perms.isToolEnabled(SetAlarmHandler.TOOL_NAME)) {
        SetAlarmHandler(clockApp).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(SetTimerHandler.TOOL_NAME)) {
        SetTimerHandler(clockApp).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ShowAlarmsHandler.TOOL_NAME)) {
        ShowAlarmsHandler(clockApp).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(DismissAlarmHandler.TOOL_NAME)) {
        DismissAlarmHandler(clockApp).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(SnoozeAlarmHandler.TOOL_NAME)) {
        SnoozeAlarmHandler(clockApp).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(GetNextAlarmHandler.TOOL_NAME)) {
        GetNextAlarmHandler(clockApp, deps.clock).register(registrar, toolNamePrefix)
    }
}

private fun registerScheduledActionTools(
    registrar: LoggedToolRegistrar,
    deps: RemindersToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    val actions = deps.scheduling.scheduledActions
    if (perms.isToolEnabled(ScheduleActionHandler.TOOL_NAME)) {
        ScheduleActionHandler(deps.scheduling, deps.clock).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListScheduledActionsHandler.TOOL_NAME)) {
        ListScheduledActionsHandler(actions).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(CancelScheduledActionHandler.TOOL_NAME)) {
        CancelScheduledActionHandler(actions).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(GetScheduledActionResultHandler.TOOL_NAME)) {
        GetScheduledActionResultHandler(actions).register(registrar, toolNamePrefix)
    }
}
