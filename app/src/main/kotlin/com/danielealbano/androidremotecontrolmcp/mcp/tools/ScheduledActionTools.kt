package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ReminderTimeParams.PARAM_AT
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ReminderTimeParams.PARAM_IN_SECONDS
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ReminderToolArguments.PARAM_ID
import com.danielealbano.androidremotecontrolmcp.services.mcp.ScheduledActionToolDeps
import com.danielealbano.androidremotecontrolmcp.services.reminders.MAX_FINISHED_SCHEDULED_ACTIONS
import com.danielealbano.androidremotecontrolmcp.services.reminders.MAX_PENDING_SCHEDULED_ACTIONS
import com.danielealbano.androidremotecontrolmcp.services.reminders.MAX_RESULT_CHARS
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderClock
import com.danielealbano.androidremotecontrolmcp.services.reminders.SCHEDULE_ACTION_TOOL_NAME
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionManager
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledActionStatus
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** How far ahead an action can be scheduled. */
private const val MAX_SCHEDULE_AHEAD_MS = 31L * 24 * 60 * 60 * 1000

/** The largest arguments an action may keep, as JSON text. */
private const val MAX_ARGUMENTS_CHARS = 16_000

private const val PARAM_TOOL = "tool"
private const val PARAM_ARGUMENTS = "arguments"
private const val PARAM_STATUS = "status"

private const val ELEVATED_REFUSAL =
    "Elevated shell commands cannot be scheduled: their approval belongs to the moment an agent asks for them, and " +
        "at the scheduled time no agent is connected to answer for the command. Schedule it without elevation, or " +
        "run it elevated yourself when it is due."

/** The tools an action never calls: an action does not schedule, cancel or read other actions. */
private val UNSCHEDULABLE_TOOLS =
    setOf(
        SCHEDULE_ACTION_TOOL_NAME,
        "list_scheduled_actions",
        "cancel_scheduled_action",
        "get_scheduled_action_result",
    )

/** The shell tools that run a command elevated when asked to. */
private val ELEVATABLE_SHELL_TOOLS = setOf(ShellToolNames.EXEC, ShellToolNames.START)

/**
 * MCP tool handler for `schedule_action`: a call of one of this server's tools, with its arguments, run later by the
 * app itself, with no client connected; the result is kept for `get_scheduled_action_result`.
 */
class ScheduleActionHandler(
    private val scheduling: ScheduledActionToolDeps,
    private val clock: ReminderClock,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val toolName = targetOf(arguments)
        val toolArguments = toolArgumentsOf(arguments, toolName)
        val runAtMs = ReminderTimeParams.triggerAtMs(arguments, clock.nowMs(), MAX_SCHEDULE_AHEAD_MS)
        val action =
            scheduling.scheduledActions.schedule(toolName, toolArguments, runAtMs)
                ?: throw McpToolException.ActionFailed(
                    "$MAX_PENDING_SCHEDULED_ACTIONS actions already wait; cancel some with " +
                        "${CancelScheduledActionHandler.TOOL_NAME} first.",
                )
        val answer =
            buildJsonObject {
                put("id", action.id)
                put("tool", action.toolName)
                put("run_at", ReminderToolJson.timeOf(action.runAtMs))
                put("exact", action.exact)
                if (!action.exact) put("note", INEXACT_ALARM_NOTE)
            }
        return McpToolUtils.textResult(answer.toString())
    }

    // The un-prefixed name of a tool this server has, which an action may call
    private fun targetOf(arguments: JsonObject?): String {
        val directory = scheduling.toolDirectory
        val name = directory.unprefixed(McpToolUtils.requireString(arguments, PARAM_TOOL).trim())
        return when {
            name in UNSCHEDULABLE_TOOLS -> {
                invalid("'$name' cannot be scheduled: an action never schedules, cancels or reads other actions")
            }

            directory.handlerOf(name) == null -> {
                invalid(
                    "This server has no tool '$name' (unknown, turned off in Settings, MCP Tools, or missing the " +
                        "permission it needs)",
                )
            }

            else -> {
                name
            }
        }
    }

    private fun toolArgumentsOf(
        arguments: JsonObject?,
        toolName: String,
    ): JsonObject {
        val element = arguments?.get(PARAM_ARGUMENTS) ?: return JsonObject(emptyMap())
        val toolArguments = element as? JsonObject ?: invalid("'$PARAM_ARGUMENTS' must be a JSON object")
        val elevated = (toolArguments["elevated"] as? JsonPrimitive)?.booleanOrNull == true
        return when {
            toolArguments.toString().length > MAX_ARGUMENTS_CHARS -> {
                invalid("'$PARAM_ARGUMENTS' must be at most $MAX_ARGUMENTS_CHARS characters of JSON")
            }

            toolName in ELEVATABLE_SHELL_TOOLS && elevated -> {
                throw McpToolException.PermissionDenied(ELEVATED_REFUSAL)
            }

            else -> {
                toolArguments
            }
        }
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Schedules a call of one of this server's tools, with its arguments, run by the phone later (up to " +
                    "31 days) with no client connected, once. Its result is kept: " +
                    "$toolNamePrefix${GetScheduledActionResultHandler.TOOL_NAME}. Not run if the server is stopped " +
                    "or the tool turned off then. Elevated shell commands are refused.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            reminderProperty(PARAM_TOOL, "string", "The tool's name, with or without its prefix.")
                            putJsonObject(PARAM_ARGUMENTS) {
                                put("type", "object")
                                put("description", "The tool's arguments, as its own schema gives them.")
                            }
                            reminderProperty(PARAM_AT, "string", ReminderTimeParams.AT_DESCRIPTION)
                            reminderProperty(PARAM_IN_SECONDS, "integer", ReminderTimeParams.IN_SECONDS_DESCRIPTION)
                        },
                    required = listOf(PARAM_TOOL),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = SCHEDULE_ACTION_TOOL_NAME

        private fun invalid(message: String): Nothing = throw McpToolException.InvalidParams(message)
    }
}

/** MCP tool handler for `list_scheduled_actions`: the actions kept, waiting and finished, optionally by status. */
class ListScheduledActionsHandler(
    private val actions: ScheduledActionManager,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val status = arguments?.get(PARAM_STATUS)?.let { statusOf(McpToolUtils.requireString(arguments, PARAM_STATUS)) }
        val listed = actions.all().filter { status == null || it.status == status }
        val list = buildJsonArray { listed.forEach { add(ReminderToolJson.scheduledAction(it)) } }
        return McpToolUtils.textResult(buildJsonObject { put("actions", list) }.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Lists the scheduled actions kept (waiting, and the last $MAX_FINISHED_SCHEDULED_ACTIONS finished), " +
                    "latest run time first.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            putJsonObject(PARAM_STATUS) {
                                put("type", "string")
                                putJsonArray("enum") { ScheduledActionStatus.entries.forEach { add(it.wireName) } }
                                put("description", "Only the actions in this status.")
                            }
                        },
                    required = listOf(),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "list_scheduled_actions"

        private fun statusOf(name: String): ScheduledActionStatus =
            ScheduledActionStatus.of(name)
                ?: throw McpToolException.InvalidParams(
                    "'$PARAM_STATUS' must be one of: ${ScheduledActionStatus.entries.joinToString { it.wireName }}",
                )
    }
}

/** MCP tool handler for `cancel_scheduled_action`: cancels an action still waiting. */
class CancelScheduledActionHandler(
    private val actions: ScheduledActionManager,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val id = ReminderToolArguments.idOf(arguments)
        val action = actions.cancel(id) ?: throw McpToolException.ActionFailed("No scheduled action $id is kept.")
        if (action.status != ScheduledActionStatus.CANCELLED) {
            throw McpToolException.ActionFailed(
                "Scheduled action $id is ${action.status.wireName}; only a pending action can be cancelled.",
            )
        }
        return McpToolUtils.textResult("Scheduled action $id cancelled")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Cancels a scheduled action still waiting, by its id.",
            inputSchema =
                ToolSchema(
                    properties = buildJsonObject { reminderProperty(PARAM_ID, "integer", "The action's id.") },
                    required = listOf(PARAM_ID),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "cancel_scheduled_action"
    }
}

/** MCP tool handler for `get_scheduled_action_result`: one action with its arguments, status and kept result. */
class GetScheduledActionResultHandler(
    private val actions: ScheduledActionManager,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val id = ReminderToolArguments.idOf(arguments)
        val action = actions.get(id) ?: throw McpToolException.ActionFailed("No scheduled action $id is kept.")
        return McpToolUtils.untrustedTextResult(ReminderToolJson.scheduledActionDetails(action).toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Returns a scheduled action by id: its tool, arguments, status and, once run, the tool's result " +
                    "(at most $MAX_RESULT_CHARS characters kept).",
            inputSchema =
                ToolSchema(
                    properties = buildJsonObject { reminderProperty(PARAM_ID, "integer", "The action's id.") },
                    required = listOf(PARAM_ID),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "get_scheduled_action_result"
    }
}
