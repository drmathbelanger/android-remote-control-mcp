package com.danielealbano.androidremotecontrolmcp.services.shell

import android.util.Log
import com.danielealbano.androidremotecontrolmcp.data.model.ShellConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ShellLimit
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.ShellToolParams
import javax.inject.Inject
import kotlin.time.TimeSource

private const val TAG = "MCP:ElevatedCommandRunner"
private const val MILLIS_PER_SECOND = 1000L
private const val KILL_SETTLE_MS = 2_000L
private const val ROOT_WORKDIR = "/"

/** Runs one elevated shell command (Shizuku or root) under the same rules as the elevated shell tools. */
interface ElevatedCommandRunner {
    /**
     * Runs [command] elevated and waits for it to end, within the shell foreground wait budget.
     *
     * A non-zero exit code is returned in the result, never thrown: the caller decides what it means.
     *
     * @param command the full shell command line, e.g. "svc wifi enable"
     * @param justification one short sentence the user sees when asked to approve the command
     * @throws McpToolException.InvalidParams the command is blank, holds a NUL character or is too long, or the
     *   justification is blank or too long
     * @throws McpToolException.PermissionDenied elevation disabled, command blocklisted, denied or not answered, or
     *   no elevated backend available (Shizuku not ready and su not found)
     * @throws McpToolException.ActionFailed the command could not start, or ended without an exit code
     * @throws McpToolException.Timeout the command did not end within the budget and was stopped
     */
    suspend fun run(
        command: String,
        justification: String,
    ): ElevatedCommandResult
}

/**
 * The end of an elevated command.
 *
 * @property exitCode the command's exit code, zero or not
 * @property output stdout and stderr together; it comes from outside the server
 * @property truncated true when [output] holds only part of what the command printed
 */
data class ElevatedCommandResult(
    val exitCode: Int,
    val output: String,
    val truncated: Boolean,
)

class ElevatedCommandRunnerImpl internal constructor(
    private val authorizer: ShellCommandAuthorizer,
    private val processManager: ShellProcessManager,
    private val settingsRepository: SettingsRepository,
    private val timeSource: TimeSource,
) : ElevatedCommandRunner {
    @Inject
    constructor(
        authorizer: ShellCommandAuthorizer,
        processManager: ShellProcessManager,
        settingsRepository: SettingsRepository,
    ) : this(authorizer, processManager, settingsRepository, TimeSource.Monotonic)

    override suspend fun run(
        command: String,
        justification: String,
    ): ElevatedCommandResult {
        val mark = timeSource.markNow()
        checkCommand(command)
        val reason = checkJustification(justification)
        val config = settingsRepository.getServerConfig().shellConfig
        val budgetMs = config.limit(ShellLimit.FOREGROUND_WAIT_SECONDS) * MILLIS_PER_SECOND
        val request = ShellAuthorizationRequest(command, reason, elevated = true)
        val grant =
            checkNotNull(authorizer.authorize(request, config, budgetMs)) {
                "An elevated authorization returned no grant"
            }
        val waitMs = budgetMs - mark.elapsedNow().inWholeMilliseconds
        if (waitMs <= 0) {
            throw McpToolException.Timeout(
                "The elevated command did not start: its approval used the whole ${seconds(budgetMs)}-second " +
                    "budget (the Shell foreground wait setting)",
            )
        }
        val launch =
            ShellLaunch(
                command = command,
                workdir = ROOT_WORKDIR,
                envs = emptyMap(),
                timeoutMinutes = config.backgroundTimeoutDefaultMinutes,
                elevation = ShellElevation(reason, grant),
            )
        return resultOf(processManager.startAndAwait(launch, config, waitMs, perCallBytes(config)), budgetMs)
    }

    private suspend fun resultOf(
        page: ShellProcessPage,
        budgetMs: Long,
    ): ElevatedCommandResult {
        val snapshot = page.snapshot
        val exitCode = snapshot.exitCode
        if (snapshot.state == ShellProcessState.EXITED && exitCode != null) {
            return ElevatedCommandResult(exitCode, page.chunk.text, page.chunk.nextOffset < page.chunk.totalBytes)
        }
        if (snapshot.state == ShellProcessState.RUNNING) stop(snapshot.id)
        throw notEnded(snapshot, budgetMs)
    }

    private suspend fun stop(id: Int) {
        try {
            processManager.killAndAwait(id, KILL_SETTLE_MS)
        } catch (e: McpToolException.InvalidParams) {
            Log.d(TAG, "Process $id ended and left the process table before it could be stopped", e)
        }
    }

    private fun notEnded(
        snapshot: ShellProcessSnapshot,
        budgetMs: Long,
    ): McpToolException =
        when (snapshot.state) {
            ShellProcessState.RUNNING, ShellProcessState.TIMED_OUT -> {
                McpToolException.Timeout(
                    "The elevated command did not end within the ${seconds(budgetMs)}-second budget (the Shell " +
                        "foreground wait setting, approval time included), so it was stopped",
                )
            }

            else -> {
                McpToolException.ActionFailed(
                    "The elevated command did not finish normally (${snapshot.state.wireName}): " +
                        (snapshot.failure ?: "no reason given"),
                )
            }
        }

    private fun checkCommand(command: String) {
        if (command.isBlank() || ShellScriptBuilder.hasNul(command)) {
            throw McpToolException.InvalidParams("The elevated command must be non-empty, without NUL characters")
        }
        val bytes = ShellScriptBuilder().build(command, ROOT_WORKDIR, emptyMap()).toByteArray(Charsets.UTF_8).size
        if (bytes > ShellToolParams.MAX_SCRIPT_BYTES) {
            throw McpToolException.InvalidParams(
                "The elevated command is too long: $bytes bytes once quoted for the shell, the limit is " +
                    "${ShellToolParams.MAX_SCRIPT_BYTES}",
            )
        }
    }

    private fun checkJustification(justification: String): String {
        val reason = justification.trim()
        if (reason.length !in 1..ShellToolParams.MAX_JUSTIFICATION_CHARS) {
            throw McpToolException.InvalidParams(
                "The justification of an elevated command must be 1 to ${ShellToolParams.MAX_JUSTIFICATION_CHARS} " +
                    "characters, got: ${reason.length}",
            )
        }
        return reason
    }

    private fun seconds(budgetMs: Long): Long = budgetMs / MILLIS_PER_SECOND

    private fun perCallBytes(config: ShellConfig): Int = config.limit(ShellLimit.OUTPUT_PER_CALL_KIB) * BYTES_PER_KIB
}
