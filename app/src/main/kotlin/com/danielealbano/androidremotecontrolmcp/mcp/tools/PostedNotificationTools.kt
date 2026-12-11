package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ReminderToolArguments.PARAM_ID
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ReminderToolArguments.PARAM_TITLE
import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotificationPoster
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// The id the agent may give a notification: positive, and small enough for Android's int ids
private const val MAX_NOTIFICATION_ID = 1_000_000L

/**
 * MCP tool handler for `post_notification`: posts a notification of this app on the phone, in the notification
 * category of its importance, and returns its id; giving an id replaces the notification showing with it.
 */
class PostNotificationHandler(
    private val poster: AgentNotificationPoster,
    private val substitutor: PlaceholderSubstitutor,
) {
    fun execute(arguments: JsonObject?): CallToolResult {
        val notification = ReminderToolArguments.notificationOf(arguments, substitutor)
        val id = arguments?.get(PARAM_ID)?.let { notificationIdOf(arguments) }
        poster.unavailableReason(notification.importance)?.let { throw McpToolException.PermissionDenied(it) }
        val posted = poster.post(notification, id)
        return McpToolUtils.textResult(buildJsonObject { put("id", posted) }.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Posts a notification of this app on the phone. Returns its id; pass id again to replace it, " +
                    "or to $toolNamePrefix${CancelPostedNotificationHandler.TOOL_NAME} to remove it.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            notificationProperties()
                            reminderProperty(PARAM_ID, "integer", "Id of a notification of this app to replace.")
                        },
                    required = listOf(PARAM_TITLE),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "post_notification"
    }
}

/** MCP tool handler for `cancel_posted_notification`: removes a notification the agent posted. */
class CancelPostedNotificationHandler(
    private val poster: AgentNotificationPoster,
) {
    fun execute(arguments: JsonObject?): CallToolResult {
        val id = notificationIdOf(arguments)
        if (!poster.cancel(id)) {
            throw McpToolException.ActionFailed(
                "No notification posted by this server with id $id is showing (removed, or tapped away).",
            )
        }
        return McpToolUtils.textResult("Notification $id removed")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Removes a notification $toolNamePrefix${PostNotificationHandler.TOOL_NAME} or a reminder posted, " +
                    "by its id.",
            inputSchema =
                ToolSchema(
                    properties = buildJsonObject { reminderProperty(PARAM_ID, "integer", "The notification's id.") },
                    required = listOf(PARAM_ID),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "cancel_posted_notification"
    }
}

/** MCP tool handler for `list_posted_notifications`: the notifications of the agent still showing. */
class ListPostedNotificationsHandler(
    private val poster: AgentNotificationPoster,
) {
    fun execute(): CallToolResult {
        val notifications = buildJsonArray { poster.list().forEach { add(ReminderToolJson.postedNotification(it)) } }
        return McpToolUtils.untrustedTextResult(buildJsonObject { put("notifications", notifications) }.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Lists the notifications $toolNamePrefix${PostNotificationHandler.TOOL_NAME} and reminders posted " +
                    "that still show, newest first.",
            inputSchema = ToolSchema(properties = buildJsonObject {}, required = listOf()),
        ) { execute() }
    }

    companion object {
        const val TOOL_NAME = "list_posted_notifications"
    }
}

private fun notificationIdOf(arguments: JsonObject?): Int {
    val id = ReminderToolArguments.idOf(arguments)
    if (id > MAX_NOTIFICATION_ID) {
        throw McpToolException.InvalidParams("'$PARAM_ID' must be at most $MAX_NOTIFICATION_ID")
    }
    return id.toInt()
}
