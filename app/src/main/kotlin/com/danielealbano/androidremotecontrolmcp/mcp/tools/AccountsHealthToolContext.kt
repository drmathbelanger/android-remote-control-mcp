package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.health.HEALTH_CONNECT_TIMEOUT_MS
import com.danielealbano.androidremotecontrolmcp.services.health.HealthConnectFailure
import com.danielealbano.androidremotecontrolmcp.services.health.HealthConnectGateway
import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordType
import com.danielealbano.androidremotecontrolmcp.services.mcp.AccountsHealthToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps
import kotlinx.serialization.json.JsonObject
import java.time.Clock

/** The API level from which Health Connect is part of Android (Android 14). */
internal const val HEALTH_CONNECT_MIN_SDK = 34

private const val MILLIS_PER_SECOND = 1000

/**
 * What every accounts & health tool shares: the strict arguments (an unresolved placeholder is refused only with
 * Privacy Mode on, as in the contacts tools), the Health Connect checks and the mapping of its failures to tool
 * errors, which never carry a cause: Health Connect's messages can hold health data.
 */
internal class AccountsHealthToolContext(
    val deps: AccountsHealthToolDeps,
    val privacy: PrivacyToolDeps,
    val prefix: String,
    private val clockSource: () -> Clock = { Clock.systemDefaultZone() },
) {
    val health: HealthConnectGateway get() = deps.healthConnect

    /** The clock in the phone's current time zone, read on each call so a zone change is followed. */
    val clock: Clock get() = clockSource()

    /** Whether Privacy Mode is on: when it is off, nothing is detected, redacted or refused. */
    suspend fun privacyEnabled(): Boolean = deps.privacyModeManager.currentConfig().enabled

    /** The arguments with every known placeholder resolved; with Privacy Mode on, an unresolved one is refused. */
    suspend fun strict(arguments: JsonObject?): ContactArgumentReader =
        ContactArgumentReader(
            StrictArguments.substitute(
                arguments ?: JsonObject(emptyMap()),
                privacy.placeholderSubstitutor,
                refuseUnresolved = privacyEnabled(),
            ),
        )

    /** Refuses the call when Health Connect cannot be used on this phone. */
    fun requireHealthConnect() {
        if (!health.isAvailable()) throw McpToolException.ActionFailed(notAvailableMessage())
    }

    /** Refuses the call when the read permission of [type] is not granted, naming how to grant it. */
    fun requireGranted(type: HealthRecordType) {
        if (!health.isGranted(type.permission)) {
            throw McpToolException.PermissionDenied(
                "Health Connect permission ${type.permission} is not granted: grant it with " +
                    "${prefix}${OpenHealthPermissionsHandler.TOOL_NAME}, or with " +
                    "'adb shell pm grant ${health.packageName} ${type.permission}'",
            )
        }
    }

    /** Runs [block], turning a [HealthConnectFailure] into its tool error. */
    suspend fun <T> healthCall(block: suspend () -> T): T =
        try {
            block()
        } catch (failure: HealthConnectFailure) {
            throw toolErrorOf(failure)
        }

    private fun toolErrorOf(failure: HealthConnectFailure): McpToolException =
        when (failure) {
            is HealthConnectFailure.NotAvailable -> {
                McpToolException.ActionFailed(notAvailableMessage())
            }

            is HealthConnectFailure.PermissionDenied -> {
                McpToolException.PermissionDenied(
                    "Health Connect refused the read: check the permissions with " +
                        "${prefix}${GetHealthConnectStatusHandler.TOOL_NAME} and grant them with " +
                        "${prefix}${OpenHealthPermissionsHandler.TOOL_NAME}",
                )
            }

            is HealthConnectFailure.RateLimited -> {
                McpToolException.ActionFailed("Health Connect's rate limit was reached: retry in a few minutes")
            }

            is HealthConnectFailure.ScreenRefused -> {
                McpToolException.PermissionDenied(
                    "Android refused to open Health Connect's screens to this app: on the phone, open Settings, " +
                        "Security & privacy, Privacy controls, Health Connect, App permissions",
                )
            }

            is HealthConnectFailure.Unsupported -> {
                McpToolException.ActionFailed(
                    "This phone's Health Connect cannot compute these metrics (blood pressure needs Android 15, or " +
                        "Android 14 with SDK extension 10): read the records with " +
                        "${prefix}${ReadHealthRecordsHandler.TOOL_NAME}",
                )
            }

            is HealthConnectFailure.TimedOut -> {
                McpToolException.Timeout(
                    "Health Connect did not answer within ${HEALTH_CONNECT_TIMEOUT_MS / MILLIS_PER_SECOND} seconds",
                )
            }

            is HealthConnectFailure.Failed -> {
                McpToolException.ActionFailed("Health Connect failed with error code ${failure.code}")
            }
        }

    /** Why Health Connect cannot be used on this phone. */
    fun notAvailableMessage(): String =
        if (health.sdkInt < HEALTH_CONNECT_MIN_SDK) {
            "Health Connect is part of Android from Android 14 (API $HEALTH_CONNECT_MIN_SDK); this phone runs API " +
                "${health.sdkInt}"
        } else {
            "Health Connect is not available on this phone"
        }
}
