package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner

/** Runs the `settings` command lines through [runner], naming why the settings API was not enough when it was not. */
internal class SettingsElevation(
    private val runner: ElevatedCommandRunner,
) {
    /**
     * Runs [command] elevated. When [apiProblem] says why the settings API was not enough, a refusal or failure of the
     * elevated command keeps its type and says that problem first.
     */
    suspend fun run(
        command: String,
        justification: String,
        apiProblem: String?,
    ): ElevatedCommandResult =
        try {
            runner.run(command, justification)
        } catch (e: McpToolException.PermissionDenied) {
            throw McpToolException.PermissionDenied(withApiProblem(apiProblem, e), e)
        } catch (e: McpToolException.ActionFailed) {
            throw McpToolException.ActionFailed(withApiProblem(apiProblem, e), e)
        }

    /** The output of a `settings <verb>` command that ended with exit code 0; ActionFailed otherwise. */
    fun outputOf(
        result: ElevatedCommandResult,
        verb: String,
    ): String {
        if (result.exitCode != 0) {
            throw McpToolException.ActionFailed(
                "The elevated 'settings $verb' command exited with code ${result.exitCode}: " +
                    result.output.trim().take(MAX_ERROR_OUTPUT_CHARS),
            )
        }
        return result.output
    }

    private fun withApiProblem(
        apiProblem: String?,
        failure: McpToolException,
    ): String {
        val message = failure.message ?: "unknown error"
        return if (apiProblem == null) message else "$apiProblem. The elevated shell fallback failed: $message"
    }

    private companion object {
        /** The most of a failed command's output an error quotes. */
        const val MAX_ERROR_OUTPUT_CHARS = 500
    }
}

/** True when this app may write [namespace] through the settings API. */
internal fun SettingsPlatform.hasWriteAccess(namespace: SettingsNamespace): Boolean =
    when (namespace) {
        SettingsNamespace.SYSTEM -> canWriteSystemSettings()
        SettingsNamespace.SECURE, SettingsNamespace.GLOBAL -> canWriteSecureSettings()
    }

/** What this app lacks to write [namespace], with the adb command that grants it. */
internal fun SettingsPlatform.missingWriteAccess(namespace: SettingsNamespace): String =
    when (namespace) {
        SettingsNamespace.SYSTEM -> {
            "Writing system settings needs the Modify system settings access (WRITE_SETTINGS), which this app does " +
                "not hold: grant it once with 'adb shell appops set $packageName WRITE_SETTINGS allow', or in " +
                "Android Settings > Apps > Special app access > Modify system settings"
        }

        SettingsNamespace.SECURE, SettingsNamespace.GLOBAL -> {
            "Writing ${namespace.key} settings needs WRITE_SECURE_SETTINGS, which this app does not hold: grant it " +
                "once with 'adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS'"
        }
    }
