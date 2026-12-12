package com.danielealbano.androidremotecontrolmcp.services.reminders

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** The name of the tool that schedules actions; it must be on for a scheduled action to run. */
const val SCHEDULE_ACTION_TOOL_NAME = "schedule_action"

/** The longest a scheduled action's tool may run before it is stopped and the action fails. */
const val SCHEDULED_ACTION_RUN_TIMEOUT_MS = 5 * 60 * 1000L

/** How late an action with an exact alarm may start; later, it is skipped (the phone was off, for example). */
const val EXACT_LATENESS_LIMIT_MS = 10 * 60 * 1000L

/** How late an action with an inexact alarm may start, Android delaying those alarms in Doze. */
const val INEXACT_LATENESS_LIMIT_MS = 60 * 60 * 1000L

/** How long a due action waits for the MCP server to run (it may be starting, after a reboot) before it is skipped. */
const val SERVER_WAIT_MS = 2 * 60 * 1000L

/** The most characters of a tool's result that are kept. */
const val MAX_RESULT_CHARS = 8000

private const val SERVER_STOPPED_TEXT =
    "Not run: the MCP server was not running at the scheduled time. A stopped server runs no tool, scheduled or not."
private const val LATE_TEXT =
    "Not run: the phone woke the app too late (it was off, or the alarm was delayed), so the action was stale."
private const val NOT_REGISTERED_TEXT =
    "Not run: the running MCP server has no such tool (it is turned off, or the permission it needs is missing)."
private const val TIMEOUT_TEXT = "The tool did not end within 5 minutes and was stopped."
private const val STOPPED_TEXT = "Android stopped the run before the tool ended; it is not run again."
private const val NOT_STARTED_TEXT = "Not run: the run stopped before the tool started; it is not run again."

/** How early a run request may come before the action's time (an alarm never fires early; this covers clock skew). */
private const val EARLY_TOLERANCE_MS = 60 * 1000L

/**
 * Runs a due scheduled action, at most once: it claims the action first, then checks, at the time of the run, that it
 * is not stale, that the MCP server runs, and that both [SCHEDULE_ACTION_TOOL_NAME] and the action's tool (and each of
 * its arguments) are on in Settings, MCP Tools. It then calls the tool's registered handler, logged like a client's
 * call, and keeps the result.
 */
class ScheduledActionRunner
    @Inject
    constructor(
        private val repository: ScheduledActionRepository,
        private val directory: ScheduledToolDirectory,
        private val serverState: McpServerState,
        private val settingsRepository: SettingsRepository,
        private val clock: ReminderClock,
    ) {
        /**
         * Runs the action [id] if it is due and still waiting; nothing when it is not due yet (a stale run request), or
         * already ran, was cancelled, or is unknown.
         */
        suspend fun runDue(id: Long) {
            val due = repository.get(id)?.takeIf { clock.nowMs() >= it.runAtMs - EARLY_TOLERANCE_MS } ?: return
            // The claim is saved whatever happens to this run, so an action never stays running in a live process
            val action = withContext(NonCancellable) { repository.claim(due.id) } ?: return
            val run = Run()
            try {
                repository.finish(id, outcomeOf(action, run))
                run.settled = true
            } finally {
                if (!run.settled) {
                    withContext(NonCancellable) {
                        repository.finish(id, if (run.toolStarted) STOPPED_OUTCOME else NOT_STARTED_OUTCOME)
                    }
                }
            }
        }

        // Where one run is: whether its tool started, and whether its outcome is saved
        private class Run {
            var toolStarted = false
            var settled = false
        }

        private suspend fun outcomeOf(
            action: ScheduledAction,
            run: Run,
        ): ScheduledActionOutcome {
            val skipReason = skipReasonOf(action)
            val handler = directory.handlerOf(action.toolName)
            return when {
                skipReason != null -> skipped(skipReason)
                handler == null -> skipped(NOT_REGISTERED_TEXT)
                else -> call(handler, action, run)
            }
        }

        private suspend fun skipReasonOf(action: ScheduledAction): String? {
            val limit = if (action.exact) EXACT_LATENESS_LIMIT_MS else INEXACT_LATENESS_LIMIT_MS
            return when {
                clock.nowMs() - action.runAtMs > limit -> LATE_TEXT
                !serverState.awaitRunning(SERVER_WAIT_MS) -> SERVER_STOPPED_TEXT
                else -> turnedOffReason(settingsRepository.serverConfig.first().toolPermissionsConfig, action)
            }
        }

        private suspend fun call(
            handler: ScheduledToolHandler,
            action: ScheduledAction,
            run: Run,
        ): ScheduledActionOutcome {
            val request = CallToolRequest(CallToolRequestParams(directory.prefixed(action.toolName), action.arguments))
            run.toolStarted = true
            val called =
                withTimeoutOrNull(SCHEDULED_ACTION_RUN_TIMEOUT_MS) {
                    // A cancellation of this run (its timeout, or Android stopping it) ends it; any other is a failure
                    runCatching { handler(request) }.onFailure {
                        if (it is CancellationException) currentCoroutineContext().ensureActive()
                    }
                }
            val result = called?.getOrNull()
            return when {
                called == null -> ScheduledActionOutcome(ScheduledActionStatus.FAILED, errorResult(TIMEOUT_TEXT))
                result == null -> failedWith(called.exceptionOrNull())
                else -> keptOutcome(result)
            }
        }

        private companion object {
            val STOPPED_OUTCOME = ScheduledActionOutcome(ScheduledActionStatus.INTERRUPTED, errorResult(STOPPED_TEXT))
            val NOT_STARTED_OUTCOME = skipped(NOT_STARTED_TEXT)

            fun errorResult(text: String) = ScheduledActionResult(isError = true, text = text)

            fun skipped(text: String): ScheduledActionOutcome {
                val result = ScheduledActionResult(isError = false, text = text)
                return ScheduledActionOutcome(ScheduledActionStatus.SKIPPED, result)
            }

            // A thrown tool error carries the message the SDK would have answered a client with
            fun failedWith(cause: Throwable?) =
                ScheduledActionOutcome(ScheduledActionStatus.FAILED, errorResult(cause?.message ?: "The tool failed."))

            fun keptOutcome(result: CallToolResult): ScheduledActionOutcome {
                val text =
                    result.content.joinToString("\n") { block ->
                        (block as? TextContent)?.text ?: "[non-text content not kept]"
                    }
                val failed = result.isError == true
                val kept = ScheduledActionResult(failed, text.take(MAX_RESULT_CHARS), text.length > MAX_RESULT_CHARS)
                return ScheduledActionOutcome(
                    if (failed) ScheduledActionStatus.FAILED else ScheduledActionStatus.SUCCEEDED,
                    kept,
                )
            }
        }
    }

/**
 * Why [action] must not run under [perms]: [SCHEDULE_ACTION_TOOL_NAME] or its tool is turned off, or one of the
 * arguments it passes is a parameter turned off; null when it may run.
 */
internal fun turnedOffReason(
    perms: ToolPermissionsConfig,
    action: ScheduledAction,
): String? {
    val turnedOffParam = action.arguments.keys.firstOrNull { !perms.isParamEnabled(action.toolName, it) }
    return when {
        !perms.isToolEnabled(SCHEDULE_ACTION_TOOL_NAME) -> {
            "Not run: $SCHEDULE_ACTION_TOOL_NAME is turned off in Settings, MCP Tools."
        }

        !perms.isToolEnabled(action.toolName) -> {
            "Not run: ${action.toolName} is turned off in Settings, MCP Tools."
        }

        turnedOffParam != null -> {
            "Not run: the parameter '$turnedOffParam' of ${action.toolName} is turned off in Settings, MCP Tools."
        }

        else -> {
            null
        }
    }
}
