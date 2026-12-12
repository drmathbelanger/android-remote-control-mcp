package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ReminderTimeParams.PARAM_AT
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ReminderTimeParams.PARAM_IN_SECONDS
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ReminderToolArguments.PARAM_ID
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ReminderToolArguments.PARAM_TITLE
import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotificationPoster
import com.danielealbano.androidremotecontrolmcp.services.reminders.MAX_PENDING_REMINDERS
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderClock
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderManager
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How far ahead a reminder can be set. */
private const val MAX_REMINDER_AHEAD_MS = 366L * 24 * 60 * 60 * 1000

/** What a reminder or an action whose alarm is inexact tells the agent. */
internal const val INEXACT_ALARM_NOTE =
    "Exact alarms are not allowed for this app, so Android may run this some minutes late. Allow them in Android " +
        "Settings, Apps, Special app access, Alarms & reminders, or with adb: " +
        "adb shell appops set <app package> SCHEDULE_EXACT_ALARM allow"

/** What [CreateReminderHandler] needs: the reminders, the poster that says whether they can show, the clock. */
class ReminderToolContext(
    val reminders: ReminderManager,
    val poster: AgentNotificationPoster,
    val substitutor: PlaceholderSubstitutor,
    val clock: ReminderClock,
)

/**
 * MCP tool handler for `create_reminder`: a notification posted at a set time by an alarm, which survives restarts and
 * reboots.
 */
class CreateReminderHandler(
    private val context: ReminderToolContext,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val notification = ReminderToolArguments.notificationOf(arguments, context.substitutor)
        val triggerAtMs = ReminderTimeParams.triggerAtMs(arguments, context.clock.nowMs(), MAX_REMINDER_AHEAD_MS)
        context.poster.unavailableReason(notification.importance)?.let { throw McpToolException.PermissionDenied(it) }
        val created =
            context.reminders.create(notification, triggerAtMs)
                ?: throw McpToolException.ActionFailed(
                    "$MAX_PENDING_REMINDERS reminders already wait; cancel some with " +
                        "${CancelReminderHandler.TOOL_NAME} first.",
                )
        val answer =
            buildJsonObject {
                put("id", created.reminder.id)
                put("trigger_at", ReminderToolJson.timeOf(created.reminder.triggerAtMs))
                put("exact", created.exact)
                if (!created.exact) put("note", INEXACT_ALARM_NOTE)
            }
        return McpToolUtils.textResult(answer.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Sets a reminder: a notification of this app posted at a time (up to 366 days ahead), kept across " +
                    "restarts and reboots. Returns its id.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            notificationProperties()
                            reminderProperty(PARAM_AT, "string", ReminderTimeParams.AT_DESCRIPTION)
                            reminderProperty(PARAM_IN_SECONDS, "integer", ReminderTimeParams.IN_SECONDS_DESCRIPTION)
                        },
                    required = listOf(PARAM_TITLE),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "create_reminder"
    }
}

/** MCP tool handler for `list_reminders`: the reminders still waiting, the soonest first. */
class ListRemindersHandler(
    private val reminders: ReminderManager,
) {
    suspend fun execute(): CallToolResult {
        val list = buildJsonArray { reminders.pending().forEach { add(ReminderToolJson.reminder(it)) } }
        return McpToolUtils.untrustedTextResult(buildJsonObject { put("reminders", list) }.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Lists the reminders still waiting to be posted, the soonest first.",
            inputSchema = ToolSchema(properties = buildJsonObject {}, required = listOf()),
        ) { execute() }
    }

    companion object {
        const val TOOL_NAME = "list_reminders"
    }
}

/** MCP tool handler for `cancel_reminder`: cancels a reminder still waiting. */
class CancelReminderHandler(
    private val reminders: ReminderManager,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val id = ReminderToolArguments.idOf(arguments)
        if (!reminders.cancel(id)) {
            throw McpToolException.ActionFailed("No reminder $id waits (it was cancelled, or already posted).")
        }
        return McpToolUtils.textResult("Reminder $id cancelled")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Cancels a reminder still waiting, by its id.",
            inputSchema =
                ToolSchema(
                    properties = buildJsonObject { reminderProperty(PARAM_ID, "integer", "The reminder's id.") },
                    required = listOf(PARAM_ID),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "cancel_reminder"
    }
}
