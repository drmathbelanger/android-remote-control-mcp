package com.danielealbano.androidremotecontrolmcp.services.reminders

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Where a scheduled action is in its life; it runs at most once. */
enum class ScheduledActionStatus(
    val wireName: String,
) {
    /** Waiting for its time. */
    PENDING("pending"),

    /** Its tool is running now. */
    RUNNING("running"),

    /** Its tool ran and returned a result. */
    SUCCEEDED("succeeded"),

    /** Its tool ran and returned an error, threw, or did not end in time. */
    FAILED("failed"),

    /** It was not run at its time; its result says why. */
    SKIPPED("skipped"),

    /** The app stopped while its tool was running; it is never run again. */
    INTERRUPTED("interrupted"),

    /** It was cancelled before its time. */
    CANCELLED("cancelled"),
    ;

    /** True once the action can no longer run. */
    val finished: Boolean
        get() = this != PENDING && this != RUNNING

    companion object {
        /** The status named [wireName], or null for an unknown name. */
        fun of(wireName: String): ScheduledActionStatus? = entries.firstOrNull { it.wireName == wireName }
    }
}

/** What a finished action left: the tool's text, or why it was not run; [truncated] when the text was cut. */
@Serializable
data class ScheduledActionResult(
    val isError: Boolean,
    val text: String,
    val truncated: Boolean = false,
)

/**
 * A call of the tool [toolName] (un-prefixed) with [arguments], due at [runAtMs] (epoch milliseconds); [exact] when
 * its alarm is exact.
 */
@Serializable
data class ScheduledAction(
    val id: Long,
    val toolName: String,
    val arguments: JsonObject,
    val runAtMs: Long,
    val createdAtMs: Long,
    val exact: Boolean,
    val status: ScheduledActionStatus = ScheduledActionStatus.PENDING,
    val startedAtMs: Long? = null,
    val finishedAtMs: Long? = null,
    val result: ScheduledActionResult? = null,
)

/** How an action ended: its final [status] and what it left. */
data class ScheduledActionOutcome(
    val status: ScheduledActionStatus,
    val result: ScheduledActionResult,
)

/** The scheduled actions, waiting and finished, and the id the next one gets. */
@Serializable
internal data class ScheduledActionsState(
    val nextId: Long = 1,
    val actions: List<ScheduledAction> = emptyList(),
)
