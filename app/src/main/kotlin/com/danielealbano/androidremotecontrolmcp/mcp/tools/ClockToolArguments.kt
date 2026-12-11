package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.reminders.AlarmDay
import com.danielealbano.androidremotecontrolmcp.services.reminders.AlarmSelector
import com.danielealbano.androidremotecontrolmcp.services.reminders.ClockAlarmRequest
import com.danielealbano.androidremotecontrolmcp.services.reminders.ClockTimerRequest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MAX_HOUR = 23
private const val MAX_MINUTE = 59
private const val MAX_LABEL_CHARS = 200
private const val MAX_TIMER_SECONDS = 24 * 60 * 60
private const val MAX_SNOOZE_MINUTES = 60

/** The arguments of the clock app tools, validated into the requests of the clock app service. */
internal object ClockToolArguments {
    const val PARAM_HOUR = "hour"
    const val PARAM_MINUTES = "minutes"
    const val PARAM_LABEL = "label"
    const val PARAM_DAYS = "days"
    const val PARAM_VIBRATE = "vibrate"
    const val PARAM_SKIP_UI = "skip_ui"
    const val PARAM_SECONDS = "seconds"
    const val PARAM_MODE = "mode"

    const val MODE_NEXT = "next"
    const val MODE_ALL = "all"
    const val MODE_TIME = "time"
    const val MODE_LABEL = "label"
    val MODES = listOf(MODE_NEXT, MODE_ALL, MODE_TIME, MODE_LABEL)

    fun alarmOf(arguments: JsonObject?): ClockAlarmRequest =
        ClockAlarmRequest(
            hour = inRange(arguments, PARAM_HOUR, 0..MAX_HOUR),
            minutes = inRange(arguments, PARAM_MINUTES, 0..MAX_MINUTE),
            label = labelOf(arguments),
            days = daysOf(arguments),
            vibrate = vibrateOf(arguments),
            skipUi = McpToolUtils.optionalBoolean(arguments, PARAM_SKIP_UI, true),
        )

    fun timerOf(arguments: JsonObject?): ClockTimerRequest =
        ClockTimerRequest(
            seconds = inRange(arguments, PARAM_SECONDS, 1..MAX_TIMER_SECONDS),
            label = labelOf(arguments),
            skipUi = McpToolUtils.optionalBoolean(arguments, PARAM_SKIP_UI, true),
        )

    /** The alarm `mode` selects (default `next`); `hour` and `minutes` go with `time` only, `label` with `label`. */
    fun selectorOf(arguments: JsonObject?): AlarmSelector {
        val mode = McpToolUtils.optionalString(arguments, PARAM_MODE, MODE_NEXT)
        if (mode !in MODES) invalid("'$PARAM_MODE' must be one of: ${MODES.joinToString()}")
        val timed = mode == MODE_TIME
        listOf(PARAM_HOUR, PARAM_MINUTES).forEach { refuseUnless(arguments, it, timed, MODE_TIME) }
        refuseUnless(arguments, PARAM_LABEL, mode == MODE_LABEL, MODE_LABEL)
        return when (mode) {
            MODE_TIME -> {
                AlarmSelector.AtTime(
                    inRange(arguments, PARAM_HOUR, 0..MAX_HOUR),
                    inRange(arguments, PARAM_MINUTES, 0..MAX_MINUTE),
                )
            }

            MODE_LABEL -> {
                AlarmSelector.WithLabel(labelOf(arguments) ?: invalid("'$PARAM_LABEL' is required with mode label"))
            }

            MODE_ALL -> {
                AlarmSelector.All
            }

            else -> {
                AlarmSelector.Next
            }
        }
    }

    /** The snooze length in minutes, or null for the clock app's own. */
    fun snoozeMinutesOf(arguments: JsonObject?): Int? =
        arguments?.get(PARAM_MINUTES)?.let { inRange(arguments, PARAM_MINUTES, 1..MAX_SNOOZE_MINUTES) }

    /** The bounds the schemas state. */
    const val HOUR_DESCRIPTION = "Hour, 0 to $MAX_HOUR."
    const val MINUTES_DESCRIPTION = "Minutes, 0 to $MAX_MINUTE."
    const val LABEL_DESCRIPTION = "Label shown by the clock app, up to $MAX_LABEL_CHARS characters."
    const val SECONDS_DESCRIPTION = "Length, 1 to $MAX_TIMER_SECONDS seconds."
    const val SNOOZE_DESCRIPTION = "Snooze length, 1 to $MAX_SNOOZE_MINUTES minutes; default the clock app's."

    private fun inRange(
        arguments: JsonObject?,
        name: String,
        range: IntRange,
    ): Int {
        val value = McpToolUtils.requireInt(arguments, name)
        return if (value in range) value else invalid("'$name' must be between ${range.first} and ${range.last}")
    }

    // Null when not given: the clock app then keeps its own vibration setting
    private fun vibrateOf(arguments: JsonObject?): Boolean? =
        arguments?.get(PARAM_VIBRATE)?.let { McpToolUtils.optionalBoolean(arguments, PARAM_VIBRATE, false) }

    private fun labelOf(arguments: JsonObject?): String? {
        val label = arguments?.get(PARAM_LABEL)?.let { McpToolUtils.requireString(arguments, PARAM_LABEL) }
        if (label != null && label.length > MAX_LABEL_CHARS) {
            invalid("'$PARAM_LABEL' must hold at most $MAX_LABEL_CHARS characters")
        }
        return label?.ifBlank { null }
    }

    private fun daysOf(arguments: JsonObject?): List<AlarmDay> {
        val element = arguments?.get(PARAM_DAYS) ?: return emptyList()
        val names = (element as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        val days = names?.map { name -> name?.let { AlarmDay.of(it) } }
        if (days == null || days.any { it == null }) {
            invalid("'$PARAM_DAYS' must be an array of: ${AlarmDay.entries.joinToString { it.wireName }}")
        }
        return days.filterNotNull().distinct()
    }

    private fun refuseUnless(
        arguments: JsonObject?,
        name: String,
        allowed: Boolean,
        mode: String,
    ) {
        if (!allowed && arguments?.get(name) != null) invalid("'$name' goes only with mode $mode")
    }

    private fun invalid(message: String): Nothing = throw McpToolException.InvalidParams(message)
}
