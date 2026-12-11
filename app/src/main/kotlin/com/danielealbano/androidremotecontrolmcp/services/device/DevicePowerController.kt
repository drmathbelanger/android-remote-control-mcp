package com.danielealbano.androidremotecontrolmcp.services.device

import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.CommandPatterns
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** The power actions the device tools run elevated, with the sentence the user sees when asked to approve one. */
enum class PowerAction(
    val command: String,
    val justification: String,
) {
    REBOOT("svc power reboot", "Restart the phone, as the MCP client asked with reboot_device"),
    SHUTDOWN("svc power shutdown", "Turn the phone off, as the MCP client asked with shutdown_device"),
}

/** What became of a power request within the window a tool waits for it. */
sealed interface PowerOutcome {
    /** Still running: waiting for the user's approval, or in its start delay before the phone goes down. */
    data object Pending : PowerOutcome

    /** The command already ended: the power action did not happen, or failed. */
    data class Ended(
        val result: ElevatedCommandResult,
    ) : PowerOutcome
}

/** Reboots or turns off the phone through the elevated shell, so that the tool can answer before the server stops. */
interface DevicePowerController {
    /**
     * Starts [action]: its command runs elevated after a [DevicePowerControllerImpl.START_DELAY_SECONDS]-second
     * delay, in a scope that outlives the call, and this returns once the command ended or the early window passed,
     * whichever comes first. A refusal within the window (elevation off, blocklist, no backend) is thrown as the
     * runner throws it; the bare command (`svc power reboot`) matching the Shell blocklist is refused first, as the
     * blocklist would not match the command with its delay.
     */
    suspend fun request(action: PowerAction): PowerOutcome
}

@Singleton
class DevicePowerControllerImpl internal constructor(
    private val runner: ElevatedCommandRunner,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
    private val earlyOutcomeMs: Long,
) : DevicePowerController {
    @Inject
    constructor(
        runner: ElevatedCommandRunner,
        settings: SettingsRepository,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ) : this(runner, settings, CoroutineScope(SupervisorJob() + ioDispatcher), EARLY_OUTCOME_MS)

    override suspend fun request(action: PowerAction): PowerOutcome {
        val blocklist = settings.getServerConfig().shellConfig.blocklist
        CommandPatterns.firstBlocklistMatch(blocklist, action.command)?.let { pattern ->
            throw McpToolException.PermissionDenied(
                "Refused: the command matches the shell blocklist pattern '$pattern'.",
            )
        }
        val run = scope.async { runner.run(commandOf(action), action.justification) }
        val result = withTimeoutOrNull(earlyOutcomeMs) { run.await() }
        return if (result == null) PowerOutcome.Pending else PowerOutcome.Ended(result)
    }

    companion object {
        /** The delay between the approval and the power action, in which the tool's answer reaches the client. */
        const val START_DELAY_SECONDS = 2

        /** How long a tool waits for an early refusal; shorter than [START_DELAY_SECONDS]. */
        const val EARLY_OUTCOME_MS = 1_500L

        /** The command line run for [action], as the user sees it in the approval request and the allowlist. */
        fun commandOf(action: PowerAction): String = "sleep $START_DELAY_SECONDS; ${action.command}"
    }
}
