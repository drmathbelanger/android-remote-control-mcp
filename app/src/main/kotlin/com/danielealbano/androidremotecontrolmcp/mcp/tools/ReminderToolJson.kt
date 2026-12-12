package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.reminders.NextAlarm
import com.danielealbano.androidremotecontrolmcp.services.reminders.PostedNotification
import com.danielealbano.androidremotecontrolmcp.services.reminders.Reminder
import com.danielealbano.androidremotecontrolmcp.services.reminders.ScheduledAction
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId

private const val MILLIS_PER_SECOND = 1000L

/** The JSON the reminders and scheduling tools answer with; times in the phone's time zone, with their offset. */
internal object ReminderToolJson {
    /** [epochMs] as an ISO-8601 date-time with offset, in the phone's time zone. */
    fun timeOf(epochMs: Long): String {
        val instant = Instant.ofEpochMilli(epochMs)
        return OffsetDateTime.ofInstant(instant, ZoneId.systemDefault()).toString()
    }

    fun postedNotification(notification: PostedNotification): JsonObject =
        buildJsonObject {
            put("id", notification.id)
            put("title", notification.title)
            put("text", notification.text)
            put("importance", notification.importance?.wireName)
            put("posted_at", timeOf(notification.postedAtMs))
        }

    fun reminder(reminder: Reminder): JsonObject =
        buildJsonObject {
            put("id", reminder.id)
            put("title", reminder.notification.title)
            put("text", reminder.notification.text)
            put("importance", reminder.notification.importance.wireName)
            put("open_uri", reminder.notification.openUri)
            put("trigger_at", timeOf(reminder.triggerAtMs))
        }

    /** The next alarm clock, with the seconds left until it rings from [nowMs]. */
    fun nextAlarm(
        alarm: NextAlarm,
        nowMs: Long,
    ): JsonObject =
        buildJsonObject {
            put("trigger_at", timeOf(alarm.triggerAtMs))
            put("trigger_at_ms", alarm.triggerAtMs)
            put("in_seconds", (alarm.triggerAtMs - nowMs) / MILLIS_PER_SECOND)
            put("set_by_package", alarm.packageName)
        }

    /** A scheduled action in a list: no arguments and no result, which [scheduledActionDetails] gives. */
    fun scheduledAction(action: ScheduledAction): JsonObject =
        buildJsonObject {
            put("id", action.id)
            put("tool", action.toolName)
            put("run_at", timeOf(action.runAtMs))
            put("status", action.status.wireName)
            put("exact", action.exact)
            action.finishedAtMs?.let { put("finished_at", timeOf(it)) }
        }

    /** A scheduled action with its arguments, its run times and what it left. */
    fun scheduledActionDetails(action: ScheduledAction): JsonObject =
        buildJsonObject {
            scheduledAction(action).forEach { (key, value) -> put(key, value) }
            put("arguments", action.arguments)
            put("created_at", timeOf(action.createdAtMs))
            action.startedAtMs?.let { put("started_at", timeOf(it)) }
            action.result?.let { result ->
                put("is_error", result.isError)
                put("result", result.text)
                put("result_truncated", result.truncated)
            }
        }
}
