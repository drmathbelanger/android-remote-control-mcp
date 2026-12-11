package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ClockToolArguments.PARAM_DAYS
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ClockToolArguments.PARAM_HOUR
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ClockToolArguments.PARAM_LABEL
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ClockToolArguments.PARAM_MINUTES
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ClockToolArguments.PARAM_MODE
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ClockToolArguments.PARAM_SECONDS
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ClockToolArguments.PARAM_SKIP_UI
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ClockToolArguments.PARAM_VIBRATE
import com.danielealbano.androidremotecontrolmcp.services.reminders.AlarmDay
import com.danielealbano.androidremotecontrolmcp.services.reminders.ClockApp
import com.danielealbano.androidremotecontrolmcp.services.reminders.ReminderClock
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Locale

private const val SKIP_UI_DESCRIPTION = "Do it without showing the clock app's screen, when it allows (default true)."
private const val CHECK_HINT = "The clock app decides what it does with the request; get_next_alarm shows the result."

/** The result of a request the clock app received, or the error it failed with. */
private fun clockResult(
    result: Result<Unit>,
    done: String,
): CallToolResult {
    result.onFailure { throw McpToolException.ActionFailed(it.message ?: "The clock app could not be started") }
    return McpToolUtils.textResult(done)
}

private fun noArgumentsSchema() = ToolSchema(properties = buildJsonObject {}, required = listOf())

/** MCP tool handler for `set_alarm`: asks the clock app to set an alarm, once or repeating on some days. */
class SetAlarmHandler(
    private val clockApp: ClockApp,
) {
    fun execute(arguments: JsonObject?): CallToolResult {
        val request = ClockToolArguments.alarmOf(arguments)
        val time = "%02d:%02d".format(Locale.ROOT, request.hour, request.minutes)
        return clockResult(clockApp.setAlarm(request), "The clock app received the alarm for $time. $CHECK_HINT")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Sets an alarm in the phone's clock app (24-hour time), once or repeating on some days.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            reminderProperty(PARAM_HOUR, "integer", ClockToolArguments.HOUR_DESCRIPTION)
                            reminderProperty(PARAM_MINUTES, "integer", ClockToolArguments.MINUTES_DESCRIPTION)
                            reminderProperty(PARAM_LABEL, "string", ClockToolArguments.LABEL_DESCRIPTION)
                            putJsonObject(PARAM_DAYS) {
                                put("type", "array")
                                putJsonObject("items") {
                                    put("type", "string")
                                    putJsonArray("enum") { AlarmDay.entries.forEach { add(it.wireName) } }
                                }
                                put("description", "Days it repeats on; none for a one-time alarm.")
                            }
                            reminderProperty(PARAM_VIBRATE, "boolean", "Vibrate when it rings.")
                            reminderProperty(PARAM_SKIP_UI, "boolean", SKIP_UI_DESCRIPTION)
                        },
                    required = listOf(PARAM_HOUR, PARAM_MINUTES),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "set_alarm"
    }
}

/** MCP tool handler for `set_timer`: asks the clock app to start a countdown timer. */
class SetTimerHandler(
    private val clockApp: ClockApp,
) {
    fun execute(arguments: JsonObject?): CallToolResult {
        val request = ClockToolArguments.timerOf(arguments)
        return clockResult(clockApp.setTimer(request), "The clock app received a ${request.seconds} s timer.")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Starts a countdown timer in the phone's clock app.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            reminderProperty(PARAM_SECONDS, "integer", ClockToolArguments.SECONDS_DESCRIPTION)
                            reminderProperty(PARAM_LABEL, "string", ClockToolArguments.LABEL_DESCRIPTION)
                            reminderProperty(PARAM_SKIP_UI, "boolean", SKIP_UI_DESCRIPTION)
                        },
                    required = listOf(PARAM_SECONDS),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "set_timer"
    }
}

/** MCP tool handler for `show_alarms`: opens the alarm list of the clock app on the screen. */
class ShowAlarmsHandler(
    private val clockApp: ClockApp,
) {
    fun execute(): CallToolResult = clockResult(clockApp.showAlarms(), "The clock app's alarm list was opened.")

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Opens the alarm list of the phone's clock app on the screen.",
            inputSchema = noArgumentsSchema(),
        ) { execute() }
    }

    companion object {
        const val TOOL_NAME = "show_alarms"
    }
}

/** MCP tool handler for `dismiss_alarm`: asks the clock app to dismiss the next alarm, all, or one by time or label. */
class DismissAlarmHandler(
    private val clockApp: ClockApp,
) {
    fun execute(arguments: JsonObject?): CallToolResult {
        val selector = ClockToolArguments.selectorOf(arguments)
        return clockResult(clockApp.dismissAlarm(selector), "The clock app received the dismissal. $CHECK_HINT")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Dismisses an alarm of the phone's clock app: the next one, all, the one at a time, or by label. " +
                    "The clock app may ask on screen.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            putJsonObject(PARAM_MODE) {
                                put("type", "string")
                                putJsonArray("enum") { ClockToolArguments.MODES.forEach { add(it) } }
                                put("description", "Which alarm: next (default), all, time (hour, minutes), label.")
                            }
                            reminderProperty(PARAM_HOUR, "integer", ClockToolArguments.HOUR_DESCRIPTION)
                            reminderProperty(PARAM_MINUTES, "integer", ClockToolArguments.MINUTES_DESCRIPTION)
                            reminderProperty(PARAM_LABEL, "string", "The label of the alarm, with mode label.")
                        },
                    required = listOf(),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "dismiss_alarm"
    }
}

/** MCP tool handler for `snooze_alarm`: asks the clock app to snooze the alarm ringing now. */
class SnoozeAlarmHandler(
    private val clockApp: ClockApp,
) {
    fun execute(arguments: JsonObject?): CallToolResult {
        val minutes = ClockToolArguments.snoozeMinutesOf(arguments)
        return clockResult(clockApp.snoozeAlarm(minutes), "The clock app received the snooze of the ringing alarm.")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Snoozes the alarm ringing now in the phone's clock app; nothing happens if none rings.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            reminderProperty(PARAM_MINUTES, "integer", ClockToolArguments.SNOOZE_DESCRIPTION)
                        },
                    required = listOf(),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "snooze_alarm"
    }
}

/** MCP tool handler for `get_next_alarm`: the next alarm clock set on the phone, by any app. */
class GetNextAlarmHandler(
    private val clockApp: ClockApp,
    private val clock: ReminderClock,
) {
    fun execute(): CallToolResult {
        val next = clockApp.nextAlarm()?.let { ReminderToolJson.nextAlarm(it, clock.nowMs()) }
        return McpToolUtils.untrustedTextResult(buildJsonObject { put("next_alarm", next ?: JsonNull) }.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Returns the next alarm clock set on the phone, by any app, or null when none is set.",
            inputSchema = noArgumentsSchema(),
        ) { execute() }
    }

    companion object {
        const val TOOL_NAME = "get_next_alarm"
    }
}
