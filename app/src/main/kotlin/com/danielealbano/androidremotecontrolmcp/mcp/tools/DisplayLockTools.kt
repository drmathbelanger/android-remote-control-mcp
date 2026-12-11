package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.display.KeyguardDismissOutcome
import com.danielealbano.androidremotecontrolmcp.services.display.PinUnlockOutcome
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayToolDeps
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

/** The lock screen tools, in registration order. */
internal fun displayLockHandlers(deps: DisplayToolDeps): List<DisplayToolHandler> =
    listOf(LockScreenHandler(deps), DismissKeyguardHandler(deps), UnlockWithPinHandler(deps))

/** The error of `unlock_with_pin` when no PIN is configured, with the two ways to configure one. */
internal const val NO_UNLOCK_PIN_MESSAGE =
    "No unlock PIN is configured. Set it in the app (Settings > Unlock PIN), or over adb: adb shell am broadcast " +
        "-a com.danielealbano.androidremotecontrolmcp.ADB_CONFIGURE " +
        "-n <app-id>/com.danielealbano.androidremotecontrolmcp.services.mcp.AdbConfigReceiver --es unlock_pin <PIN>"

// ─────────────────────────────────────────────────────────────────────────────
// lock_screen
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `lock_screen`: locks the screen with the accessibility lock-screen action. */
class LockScreenHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    @Suppress("UnusedParameter")
    suspend fun execute(arguments: JsonObject?): CallToolResult =
        McpToolUtils.handleActionResult(deps.lock.keyguard.lockScreen(), "Screen locked")

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Locks the screen (accessibility lock action). Unlocking then needs the PIN when the lock is secure.",
            noParamsSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "lock_screen"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// dismiss_keyguard
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `dismiss_keyguard`: asks Android to dismiss the lock screen from a transparent activity. Works
 * when the lock screen is not secured, or when a trust agent (Smart Lock) keeps the device unlocked; on a secure lock
 * screen Android shows its credential prompt instead and the tool says to use `unlock_with_pin`.
 */
class DismissKeyguardHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val waitMs = McpToolUtils.optionalLong(arguments, PARAM_WAIT_MS, DEFAULT_WAIT_MS)
        if (waitMs !in MIN_WAIT_MS..MAX_WAIT_MS) {
            throw McpToolException.InvalidParams(
                "Parameter '$PARAM_WAIT_MS' must be between $MIN_WAIT_MS and $MAX_WAIT_MS, got: $waitMs",
            )
        }
        if (!deps.power.state().keyguardLocked) return McpToolUtils.textResult("No lock screen is showing")
        deps.power.wakeUp()
        val requestId = deps.lock.keyguard.requestDismiss()
        val outcome = requestId?.let { deps.lock.keyguard.awaitDismiss(it, waitMs) } ?: KeyguardDismissOutcome.ERROR
        return McpToolUtils.textResult(answer(outcome))
    }

    private fun answer(outcome: KeyguardDismissOutcome): String {
        val unlocked = !deps.power.state().keyguardLocked
        val failure =
            when {
                unlocked -> null
                outcome == KeyguardDismissOutcome.TIMED_OUT -> SECURE_MESSAGE
                outcome == KeyguardDismissOutcome.CANCELLED -> CANCELLED_MESSAGE
                else -> REFUSED_MESSAGE
            }
        if (failure != null) throw McpToolException.ActionFailed(failure)
        return "Lock screen dismissed"
    }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Dismisses the lock screen when it is not secured or Smart Lock keeps the device unlocked. " +
                "For a PIN lock use unlock_with_pin.",
            ToolSchema(
                properties =
                    buildJsonObject {
                        integerProperty(
                            PARAM_WAIT_MS,
                            "Milliseconds to wait for Android's answer ($MIN_WAIT_MS-$MAX_WAIT_MS). " +
                                "Default: $DEFAULT_WAIT_MS.",
                        )
                    },
                required = listOf(),
            ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "dismiss_keyguard"
        private const val PARAM_WAIT_MS = "wait_ms"
        private const val DEFAULT_WAIT_MS = 3_000L
        private const val MIN_WAIT_MS = 500L
        private const val MAX_WAIT_MS = 15_000L
        private const val CANCELLED_MESSAGE = "The dismissal was cancelled; the lock screen is still showing"
        private const val REFUSED_MESSAGE =
            "Android refused to dismiss the lock screen (or the dismiss activity is missing from this build)"
        private const val SECURE_MESSAGE =
            "The lock screen is secured: Android is showing its credential prompt. Use unlock_with_pin " +
                "(with an unlock PIN configured in the app)."
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// unlock_with_pin
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `unlock_with_pin`: turns the screen on, brings up the PIN pad, types the PIN configured in the
 * app (never received nor returned by any tool), confirms it and checks the device is unlocked. A PIN that does not
 * unlock is not retried.
 */
class UnlockWithPinHandler(
    private val deps: DisplayToolDeps,
) : DisplayToolHandler {
    override val toolName: String = TOOL_NAME

    @Suppress("UnusedParameter")
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        if (!deps.lock.unlockPinStore.isConfigured()) throw McpToolException.PermissionDenied(NO_UNLOCK_PIN_MESSAGE)
        if (!deps.lock.accessibilityServiceProvider.isReady()) {
            throw McpToolException.PermissionDenied(ACCESSIBILITY_NOT_ENABLED)
        }
        turnScreenOn(deps)
        val outcome =
            if (deps.power.state().keyguardLocked) deps.lock.unlocker.unlock() else PinUnlockOutcome.ALREADY_UNLOCKED
        return McpToolUtils.textResult(answer(outcome))
    }

    private fun answer(outcome: PinUnlockOutcome): String =
        when (outcome) {
            PinUnlockOutcome.UNLOCKED -> "Device unlocked (checked: the lock screen is gone)"
            PinUnlockOutcome.ALREADY_UNLOCKED -> "The device was already unlocked; nothing was typed"
            PinUnlockOutcome.NO_PIN -> throw McpToolException.PermissionDenied(NO_UNLOCK_PIN_MESSAGE)
            else -> throw McpToolException.ActionFailed(failureMessage(outcome))
        }

    private fun failureMessage(outcome: PinUnlockOutcome): String =
        when (outcome) {
            PinUnlockOutcome.PAD_NOT_FOUND -> {
                "The PIN pad did not appear; nothing was typed. A pattern or password lock cannot be unlocked " +
                    "by this tool. Check the screen with get_screen_state."
            }

            PinUnlockOutcome.KEY_PRESS_FAILED -> {
                "A PIN key could not be pressed; the PIN was typed only in part. It will not be typed again until " +
                    "the device is seen unlocked or the PIN is saved again. Check the screen with get_screen_state."
            }

            PinUnlockOutcome.SIM_PROMPT -> {
                "The SIM PIN prompt is showing, not the device PIN pad; nothing was typed (the device PIN is never " +
                    "typed into the SIM prompt)."
            }

            PinUnlockOutcome.BLOCKED_AFTER_FAILURE -> {
                "An earlier attempt with this PIN did not unlock the device, so it is not typed again (Android " +
                    "locks the device out after repeated failures). Unlock the device by hand once, or save the PIN " +
                    "again in the app (Settings > Unlock PIN) or over adb, then retry."
            }

            PinUnlockOutcome.BUSY -> {
                "Another unlock_with_pin call is typing the PIN right now; nothing was typed."
            }

            else -> {
                "The whole PIN was typed but the device is still locked: the PIN configured in the app is " +
                    "probably wrong. It will not be typed again until the device is seen unlocked or the PIN is " +
                    "saved again, as Android locks the device out after repeated failures."
            }
        }

    override fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            TOOL_NAME,
            "$toolNamePrefix$TOOL_NAME",
            "Unlocks the device by typing the PIN configured in the app on the lock screen, then checks it " +
                "unlocked. The PIN is never sent or returned.",
            noParamsSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "unlock_with_pin"
    }
}
