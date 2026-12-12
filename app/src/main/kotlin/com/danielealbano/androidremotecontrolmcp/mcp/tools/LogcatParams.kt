package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import kotlinx.serialization.json.JsonObject
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** A `read_logcat` query, validated: every value is safe as a logcat argument. */
internal data class LogcatQuery(
    val priority: Char,
    val tag: String?,
    val packageName: String?,
    val sinceEpochMs: Long?,
    val lines: Int,
    val buffers: List<String>,
    val elevated: Boolean?,
)

/** Parses the arguments of `read_logcat` and turns a query into logcat's arguments. */
internal object LogcatParams {
    private const val MAX_LINES = 5_000L
    private const val MILLIS_PER_SECOND = 1_000L
    private const val MILLIS_DIGITS = 3
    private const val DEFAULT_PRIORITY = "info"
    private const val TAG_EXPECTED = "a log tag of 1 to 128 letters, digits and _ . - \$ /"
    private val TAG = Regex("[A-Za-z0-9_.$/\\-]{1,128}")

    const val DEFAULT_LINES = 200L
    val LINES = 1L..MAX_LINES

    val PRIORITIES =
        mapOf(
            "verbose" to 'V',
            "debug" to 'D',
            "info" to 'I',
            "warn" to 'W',
            "error" to 'E',
            "fatal" to 'F',
        )

    val BUFFERS: Map<String, List<String>> =
        mapOf(
            "default" to emptyList(),
            "main" to listOf("main"),
            "system" to listOf("system"),
            "crash" to listOf("crash"),
            "events" to listOf("events"),
            "radio" to listOf("radio"),
            "all" to listOf("all"),
        )

    fun parse(arguments: JsonObject?): LogcatQuery =
        LogcatQuery(
            priority = PRIORITIES.getValue(keyword(arguments, "priority", DEFAULT_PRIORITY, PRIORITIES.keys)),
            tag = optional(arguments, "tag")?.let { ShellArgs.matching(it, TAG, TAG_EXPECTED, "tag") },
            packageName = optional(arguments, "package_name")?.let { ShellArgs.packageName(it) },
            sinceEpochMs = optional(arguments, "since")?.let { sinceOf(it) },
            lines = SensorToolParams.inRange(arguments, "lines", DEFAULT_LINES, LINES).toInt(),
            buffers = BUFFERS.getValue(keyword(arguments, "buffer", "default", BUFFERS.keys)),
            elevated = elevated(arguments),
        )

    /**
     * logcat's arguments for [query], the logs of [uid] only when it is given: a dump (`-d`, from `-T <since>` when it
     * is given) of every line the filters let through, in threadtime format. Never `-t <count>`: logcat counts those
     * lines before the priority and tag filters, so the caller keeps the newest [LogcatQuery.lines] of the filtered
     * output itself.
     */
    fun args(
        query: LogcatQuery,
        uid: Int?,
    ): List<String> =
        buildList {
            query.buffers.forEach { buffer ->
                add("-b")
                add(buffer)
            }
            add("-v")
            add("threadtime")
            add("-d")
            if (query.sinceEpochMs != null) {
                add("-T")
                add(epochSeconds(query.sinceEpochMs))
            }
            if (uid != null) add("--uid=$uid")
            if (query.tag != null) {
                add("${query.tag}:${query.priority}")
                add("*:S")
            } else {
                add("*:${query.priority}")
            }
        }

    private fun elevated(arguments: JsonObject?): Boolean? =
        arguments?.takeIf { it.containsKey("elevated") }?.let { McpToolUtils.optionalBoolean(it, "elevated", false) }

    private fun optional(
        arguments: JsonObject?,
        name: String,
    ): String? = arguments?.takeIf { it.containsKey(name) }?.let { McpToolUtils.requireString(it, name) }

    private fun keyword(
        arguments: JsonObject?,
        name: String,
        default: String,
        allowed: Set<String>,
    ): String = ShellArgs.keyword(McpToolUtils.optionalString(arguments, name, default), allowed, name)

    private fun sinceOf(text: String): Long {
        val millis =
            parseMillis(text)
                ?: throw McpToolException.InvalidParams(
                    "Parameter 'since' must be an ISO-8601 date-time with offset, such as 2026-12-11T09:30:00-05:00",
                )
        if (millis <= 0) throw McpToolException.InvalidParams("Parameter 'since' must be after 1970-01-01")
        return millis
    }

    private fun parseMillis(text: String): Long? =
        try {
            OffsetDateTime.parse(text).toInstant().toEpochMilli()
        } catch (_: DateTimeParseException) {
            null
        } catch (_: ArithmeticException) {
            null
        }

    private fun epochSeconds(millis: Long): String =
        "${millis / MILLIS_PER_SECOND}.${(millis % MILLIS_PER_SECOND).toString().padStart(MILLIS_DIGITS, '0')}"
}
