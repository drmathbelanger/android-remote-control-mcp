package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A `dumpsys` request, validated. */
internal data class DumpsysRequest(
    val service: String,
    val args: List<String>,
    val offset: Long,
)

/** Parses the arguments of `dumpsys` and builds its command line, every client value validated and quoted. */
internal object DumpsysParams {
    private const val MAX_OFFSET = 1_000_000_000L
    private const val SERVICE_EXPECTED = "a service name as list_dumpsys_services lists it, such as 'battery'"
    private const val ARG_EXPECTED = "1 to 200 letters, digits and _ . , : = @ / + % -"

    // A service name never starts with '-', which dumpsys would read as one of its own options
    private val SERVICE = Regex("[A-Za-z0-9_][A-Za-z0-9_.:@/\\-]{0,199}")
    private val ARG = Regex("[A-Za-z0-9_.,:=@/+%\\-]{1,200}")

    const val MAX_ARGS = 32
    val OFFSET = 0L..MAX_OFFSET

    fun parse(arguments: JsonObject?): DumpsysRequest =
        DumpsysRequest(
            service =
                ShellArgs.matching(
                    McpToolUtils.requireString(arguments, "service"),
                    SERVICE,
                    SERVICE_EXPECTED,
                    "service",
                ),
            args = args(arguments),
            offset = SensorToolParams.inRange(arguments, "offset", 0L, OFFSET),
        )

    /** `dumpsys <service> <args>`, piped through `tail -c '+<offset + 1>'` when [DumpsysRequest.offset] is not 0. */
    fun command(request: DumpsysRequest): String =
        buildString {
            append("dumpsys ")
            append(ShellArgs.quote(request.service))
            request.args.forEach { append(' ').append(ShellArgs.quote(it)) }
            if (request.offset > 0) append(" | tail -c ").append(ShellArgs.quote("+${request.offset + 1}"))
        }

    private fun args(arguments: JsonObject?): List<String> {
        val element = arguments?.get("args") ?: return emptyList()
        val array =
            element as? JsonArray
                ?: throw McpToolException.InvalidParams("Parameter 'args' must be an array of strings")
        if (array.size > MAX_ARGS) {
            throw McpToolException.InvalidParams("Parameter 'args' must hold at most $MAX_ARGS items")
        }
        return array.mapIndexed { index, item ->
            val text = (item as? JsonPrimitive)?.takeIf { it.isString }?.content
            ShellArgs.matching(text ?: "", ARG, ARG_EXPECTED, "args[$index]")
        }
    }
}
