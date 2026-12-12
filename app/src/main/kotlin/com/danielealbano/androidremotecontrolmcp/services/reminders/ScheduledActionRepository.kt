package com.danielealbano.androidremotecontrolmcp.services.reminders

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject
import javax.inject.Singleton

/** The most actions that can wait at once. */
const val MAX_PENDING_SCHEDULED_ACTIONS = 50

/** The most finished actions kept with their results; the oldest are forgotten first. */
const val MAX_FINISHED_SCHEDULED_ACTIONS = 50

private const val INTERRUPTED_TEXT =
    "The app stopped while the tool was running, so its result is unknown; it is not run again."
private const val CANCELLED_TEXT = "Cancelled before its time."

/** The scheduled actions, kept across restarts and reboots, each claimed at most once. */
interface ScheduledActionRepository {
    /** Stores a waiting action; null when [MAX_PENDING_SCHEDULED_ACTIONS] already wait. */
    suspend fun add(
        toolName: String,
        arguments: JsonObject,
        runAtMs: Long,
        exact: Boolean,
    ): ScheduledAction?

    /** Every action, waiting and finished, the most recent run time first. */
    suspend fun all(): List<ScheduledAction>

    suspend fun get(id: Long): ScheduledAction?

    /** Cancels the action [id] if it waits; returns it as it is now, or null when there is no action [id]. */
    suspend fun cancel(id: Long): ScheduledAction?

    /** Marks the waiting action [id] as running and returns it; null when it does not wait, so it never runs twice. */
    suspend fun claim(id: Long): ScheduledAction?

    /** Ends the running action [id] with [outcome]; nothing when it is not running. */
    suspend fun finish(
        id: Long,
        outcome: ScheduledActionOutcome,
    )

    /** Records whether the alarm of the waiting action [id] is exact. */
    suspend fun setExact(
        id: Long,
        exact: Boolean,
    )
}

/**
 * [ScheduledActionRepository] in a JSON file of the app's private storage. An action found running when the file is
 * first read in a process was cut short by the app stopping: it becomes interrupted, never pending again.
 */
@Singleton
class ScheduledActionRepositoryImpl
    @Inject
    constructor(
        locator: RemindersFileLocator,
        private val clock: ReminderClock,
    ) : ScheduledActionRepository {
        private val file =
            JsonStateFile(locator.fileOf(FILE_NAME), ScheduledActionsState.serializer()) { ScheduledActionsState() }
        private val mutex = Mutex()
        private var cached: ScheduledActionsState? = null

        override suspend fun add(
            toolName: String,
            arguments: JsonObject,
            runAtMs: Long,
            exact: Boolean,
        ): ScheduledAction? =
            update { state ->
                val waiting = state.actions.count { it.status == ScheduledActionStatus.PENDING }
                if (waiting >= MAX_PENDING_SCHEDULED_ACTIONS) {
                    state to null
                } else {
                    val action = ScheduledAction(state.nextId, toolName, arguments, runAtMs, clock.nowMs(), exact)
                    state.copy(nextId = state.nextId + 1, actions = state.actions + action) to action
                }
            }

        override suspend fun all(): List<ScheduledAction> {
            val actions = update { it to it.actions }
            return actions.sortedByDescending { it.runAtMs }
        }

        override suspend fun get(id: Long): ScheduledAction? = update { state -> state to state.find(id) }

        override suspend fun cancel(id: Long): ScheduledAction? =
            transition(id, ScheduledActionStatus.PENDING) { action ->
                action.copy(
                    status = ScheduledActionStatus.CANCELLED,
                    finishedAtMs = clock.nowMs(),
                    result = ScheduledActionResult(isError = false, text = CANCELLED_TEXT),
                )
            } ?: get(id)

        override suspend fun claim(id: Long): ScheduledAction? =
            transition(id, ScheduledActionStatus.PENDING) { action ->
                action.copy(status = ScheduledActionStatus.RUNNING, startedAtMs = clock.nowMs())
            }

        override suspend fun finish(
            id: Long,
            outcome: ScheduledActionOutcome,
        ) {
            transition(id, ScheduledActionStatus.RUNNING) { action ->
                action.copy(status = outcome.status, finishedAtMs = clock.nowMs(), result = outcome.result)
            }
        }

        override suspend fun setExact(
            id: Long,
            exact: Boolean,
        ) {
            transition(id, ScheduledActionStatus.PENDING) { it.copy(exact = exact) }
        }

        // Applies [change] to the action [id] when it is in [from] and returns it changed; null when it is not
        private suspend fun transition(
            id: Long,
            from: ScheduledActionStatus,
            change: (ScheduledAction) -> ScheduledAction,
        ): ScheduledAction? =
            update { state ->
                val action = state.find(id)
                if (action == null || action.status != from) {
                    state to null
                } else {
                    val changed = change(action)
                    state.copy(actions = pruned(state.actions.map { if (it.id == id) changed else it })) to changed
                }
            }

        private suspend fun <R> update(change: (ScheduledActionsState) -> Pair<ScheduledActionsState, R>): R =
            mutex.withLock {
                withContext(Dispatchers.IO) {
                    val current = cached ?: loaded()
                    val (next, result) = change(current)
                    if (next != current) file.write(next)
                    cached = next
                    result
                }
            }

        // The first read in this process: no action can be running yet, so one marked running was cut short
        private fun loaded(): ScheduledActionsState {
            val read = file.read()
            val now = clock.nowMs()
            val repaired =
                read.copy(
                    actions =
                        read.actions.map { action ->
                            if (action.status == ScheduledActionStatus.RUNNING) action.interruptedAt(now) else action
                        },
                )
            if (repaired != read) file.write(repaired)
            return repaired
        }

        private companion object {
            const val FILE_NAME = "scheduled_actions.json"

            fun ScheduledActionsState.find(id: Long): ScheduledAction? = actions.firstOrNull { it.id == id }

            fun ScheduledAction.interruptedAt(now: Long): ScheduledAction =
                copy(
                    status = ScheduledActionStatus.INTERRUPTED,
                    finishedAtMs = now,
                    result = ScheduledActionResult(isError = true, text = INTERRUPTED_TEXT),
                )

            // Keeps every action still to run and the most recent finished ones
            fun pruned(actions: List<ScheduledAction>): List<ScheduledAction> {
                val finished = actions.filter { it.status.finished }
                if (finished.size <= MAX_FINISHED_SCHEDULED_ACTIONS) return actions
                val dropped =
                    finished
                        .sortedByDescending { it.finishedAtMs ?: 0L }
                        .drop(MAX_FINISHED_SCHEDULED_ACTIONS)
                        .map { it.id }
                        .toSet()
                return actions.filter { it.id !in dropped }
            }
        }
    }
