package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.content.Intent
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.assistant.AssistantResolver
import com.danielealbano.androidremotecontrolmcp.services.assistant.AssistantTarget
import com.danielealbano.androidremotecontrolmcp.services.intents.IntentDispatcher
import com.danielealbano.androidremotecontrolmcp.services.intents.SendIntentRequest
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerClient
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerClientImpl
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerState
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerStatus
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * The installed Tasker package once [status] reaches [needed] (READY to run a task; past PERMISSION_MISSING to read
 * the task list), else the error that says what to do.
 */
private fun requireTasker(
    status: TaskerStatus,
    needed: TaskerState,
    appPackageName: String,
): String {
    val packageName = status.packageName
    if (packageName != null && status.state.ordinal >= needed.ordinal) return packageName
    throw when (status.state) {
        TaskerState.NOT_INSTALLED -> {
            McpToolException.ActionFailed("Tasker is not installed (${TaskerClientImpl.PACKAGES.first()})")
        }

        TaskerState.PERMISSION_MISSING -> {
            McpToolException.PermissionDenied(
                "Permission ${TaskerClientImpl.PERMISSION_RUN_TASKS} is not granted: run 'adb shell pm grant " +
                    "$appPackageName ${TaskerClientImpl.PERMISSION_RUN_TASKS}', or allow it in Android Settings, " +
                    "Apps, this app, Permissions",
            )
        }

        TaskerState.DISABLED -> {
            McpToolException.ActionFailed("Tasker is turned off: turn it on in Tasker")
        }

        TaskerState.EXTERNAL_ACCESS_OFF, TaskerState.READY -> {
            McpToolException.PermissionDenied(
                "Tasker refuses other apps: turn on Allow External Access in Tasker, Preferences, Misc",
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// run_tasker_task
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `run_tasker_task`: asks Tasker to run one of the user's tasks by name, with `parameters`
 * (Tasker's `%par1`, `%par2`...) and `variables` (other local variables, lower-case names) when given.
 */
class RunTaskerTaskHandler(
    private val tasker: TaskerClient,
) {
    fun execute(arguments: JsonObject?): CallToolResult {
        val task = McpToolUtils.requireString(arguments, PARAM_TASK)
        if (task.isBlank() || task.length > MAX_TEXT_LENGTH) {
            throw McpToolException.InvalidParams("Parameter '$PARAM_TASK' must be 1 to $MAX_TEXT_LENGTH characters")
        }
        val variables = readParameters(arguments) + readVariables(arguments)
        val packageName = requireTasker(tasker.status(), TaskerState.READY, tasker.appPackageName)
        tasker.runTask(packageName, task, variables)
        return McpToolUtils.textResult(
            "Task '$task' sent to Tasker, which runs it on its own; Tasker ignores a task name it does not have",
        )
    }

    private fun readParameters(arguments: JsonObject?): List<Pair<String, String>> {
        val element = arguments?.get(PARAM_PARAMETERS) ?: return emptyList()
        val values = (element as? JsonArray)?.map { stringOf(it) }
        if (values == null || values.size > MAX_PARAMETERS || values.any { it == null }) {
            throw McpToolException.InvalidParams(
                "Parameter '$PARAM_PARAMETERS' must be an array of at most $MAX_PARAMETERS strings of at most " +
                    "$MAX_TEXT_LENGTH characters",
            )
        }
        return values.filterNotNull().mapIndexed { index, value -> "%par${index + 1}" to value }
    }

    /** The string [element] holds when it is a JSON string of at most [MAX_TEXT_LENGTH] characters, else null. */
    private fun stringOf(element: JsonElement): String? =
        (element as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.length <= MAX_TEXT_LENGTH }

    private fun readVariables(arguments: JsonObject?): List<Pair<String, String>> {
        val element = arguments?.get(PARAM_VARIABLES) ?: return emptyList()
        val variables = element as? JsonObject
        if (variables == null || variables.size > MAX_VARIABLES) {
            throw McpToolException.InvalidParams(
                "Parameter '$PARAM_VARIABLES' must be an object of at most $MAX_VARIABLES variables",
            )
        }
        return variables.map { (name, value) ->
            ShellArgs.matching(name, VARIABLE_NAME, "lower-case variable names such as 'room'", PARAM_VARIABLES)
            val text =
                stringOf(value)
                    ?: throw McpToolException.InvalidParams(
                        "Variable '$name' must be a string of at most $MAX_TEXT_LENGTH characters",
                    )
            "%$name" to text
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
                "Runs a Tasker task by name. Needs Tasker, its Allow External Access preference, and this app " +
                    "granted Tasker's run tasks permission.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            putKeysProperty(PARAM_TASK, "string", "The task name, as in Tasker")
                            putJsonObject(PARAM_PARAMETERS) {
                                put("type", "array")
                                putJsonObject("items") { put("type", "string") }
                                put("maxItems", MAX_PARAMETERS)
                                put("description", "Values the task reads as %par1, %par2...")
                            }
                            putKeysProperty(
                                PARAM_VARIABLES,
                                "object",
                                "Local variables, lower-case name to string value, e.g. {\"room\": \"kitchen\"} " +
                                    "for %room",
                            )
                        },
                    required = listOf(PARAM_TASK),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "run_tasker_task"
        const val PARAM_TASK = "task"
        const val PARAM_PARAMETERS = "parameters"
        const val PARAM_VARIABLES = "variables"
        const val MAX_PARAMETERS = 10
        const val MAX_VARIABLES = 20
        const val MAX_TEXT_LENGTH = 4_000
        private val VARIABLE_NAME = Regex("[a-z][a-z0-9_]{0,63}")
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// list_tasker_tasks
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `list_tasker_tasks`: the user's named Tasker tasks, with their projects. */
class ListTaskerTasksHandler(
    private val tasker: TaskerClient,
) {
    @Suppress("UnusedParameter")
    fun execute(arguments: JsonObject?): CallToolResult {
        requireTasker(tasker.status(), TaskerState.DISABLED, tasker.appPackageName)
        val tasks =
            tasker.listTasks()
                ?: throw McpToolException.ActionFailed(
                    "Tasker did not give its task list: check that Allow External Access is on in Tasker, " +
                        "Preferences, Misc",
                )
        val json =
            buildJsonObject {
                put("count", tasks.size)
                putJsonArray("tasks") {
                    tasks.forEach { task ->
                        addJsonObject {
                            put("name", task.name)
                            put("project", task.projectName)
                        }
                    }
                }
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Lists the named Tasker tasks (name, project) that run_tasker_task can run.",
            inputSchema = ToolSchema(properties = buildJsonObject {}, required = listOf()),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "list_tasker_tasks"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// start_voice_assistant
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `start_voice_assistant`: starts the phone's assistant with [Intent.ACTION_ASSIST] (`assist`,
 * the default) or its voice command screen with [Intent.ACTION_VOICE_COMMAND] (`voice_command`). The action is
 * resolved first ([AssistantResolver]): with several assistant apps and no default for the action, Android would only
 * show its app chooser, so the default assistant app is started directly when it handles the action, and otherwise
 * nothing is started and the error says so.
 */
class StartVoiceAssistantHandler(
    private val intentDispatcher: IntentDispatcher,
    private val resolver: AssistantResolver,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val mode = McpToolUtils.optionalString(arguments, PARAM_MODE, MODE_ASSIST)
        val action = ShellArgs.keyword(mode, MODES.keys, PARAM_MODE).let { MODES.getValue(it) }
        val target = resolver.resolve(action)
        val packageName = launchPackage(target) ?: throw targetError(mode, target)
        val request = SendIntentRequest(type = "activity", action = action, packageName = packageName)
        val result = intentDispatcher.sendIntent(request)
        result.onFailure { error ->
            throw McpToolException.ActionFailed("The assistant did not start: ${error.message ?: "unknown error"}")
        }
        val how = if (target is AssistantTarget.DefaultAssistant) DEFAULT_ASSISTANT_NOTE else ""
        return McpToolUtils.textResult("Voice assistant started ($mode): $packageName$how")
    }

    private fun launchPackage(target: AssistantTarget): String? =
        when (target) {
            is AssistantTarget.Direct -> target.packageName
            is AssistantTarget.DefaultAssistant -> target.packageName
            is AssistantTarget.Chooser, AssistantTarget.Unhandled -> null
        }

    private fun targetError(
        mode: String,
        target: AssistantTarget,
    ): McpToolException =
        McpToolException.ActionFailed(
            if (target is AssistantTarget.Chooser) {
                "Nothing was started: for $mode, Android would only show its app chooser between " +
                    "${target.candidates.joinToString()}, as no default assistant app handles it. Set the digital " +
                    "assistant app in Android Settings, Apps, Default apps (or pick one with Always on the phone)"
            } else {
                "No app handles $mode: install an assistant app, or choose one in Android Settings, Apps, Default apps"
            },
        )

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description = "Starts the phone's voice assistant, as if its assistant button were pressed.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            putJsonObject(PARAM_MODE) {
                                put("type", "string")
                                put("enum", buildJsonArray { MODES.keys.forEach { add(it) } })
                                put("description", "assist (default): the assistant; voice_command: voice commands")
                            }
                        },
                    required = listOf(),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "start_voice_assistant"
        const val PARAM_MODE = "mode"
        const val MODE_ASSIST = "assist"
        const val MODE_VOICE_COMMAND = "voice_command"
        private const val DEFAULT_ASSISTANT_NOTE =
            ", the default assistant app (Android would otherwise have shown its app chooser)"
        private val MODES =
            mapOf(MODE_ASSIST to Intent.ACTION_ASSIST, MODE_VOICE_COMMAND to Intent.ACTION_VOICE_COMMAND)
    }
}
