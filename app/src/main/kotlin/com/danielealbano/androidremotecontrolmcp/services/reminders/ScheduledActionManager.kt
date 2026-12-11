package com.danielealbano.androidremotecontrolmcp.services.reminders

import com.danielealbano.androidremotecontrolmcp.utils.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject
import javax.inject.Singleton

/** Scheduled actions as the tools see them: stored, armed on an alarm, listed, cancelled. */
interface ScheduledActionManager {
    /**
     * Schedules a call of [toolName] (un-prefixed) with [arguments] at [runAtMs]; null when
     * [MAX_PENDING_SCHEDULED_ACTIONS] already wait.
     */
    suspend fun schedule(
        toolName: String,
        arguments: JsonObject,
        runAtMs: Long,
    ): ScheduledAction?

    /** Every action kept, waiting and finished, the most recent run time first. */
    suspend fun all(): List<ScheduledAction>

    suspend fun get(id: Long): ScheduledAction?

    /** Cancels the action [id] if it still waits; returns it as it is now, or null when there is no action [id]. */
    suspend fun cancel(id: Long): ScheduledAction?

    /** Arms again the alarm of every waiting action, after a reboot, an app update or a stop of the app. */
    suspend fun rearm()
}

/** [ScheduledActionManager] on the stored actions and Android's alarms. */
class ScheduledActionManagerImpl
    @Inject
    constructor(
        private val repository: ScheduledActionRepository,
        private val alarms: AlarmScheduler,
    ) : ScheduledActionManager {
        override suspend fun schedule(
            toolName: String,
            arguments: JsonObject,
            runAtMs: Long,
        ): ScheduledAction? {
            val action = repository.add(toolName, arguments, runAtMs, alarms.canScheduleExact()) ?: return null
            return armed(action)
        }

        override suspend fun all(): List<ScheduledAction> = repository.all()

        override suspend fun get(id: Long): ScheduledAction? = repository.get(id)

        override suspend fun cancel(id: Long): ScheduledAction? {
            val action = repository.cancel(id)
            if (action?.status == ScheduledActionStatus.CANCELLED) alarms.cancel(AlarmKind.SCHEDULED_ACTION, id)
            return action
        }

        override suspend fun rearm() {
            repository.all().filter { it.status == ScheduledActionStatus.PENDING }.forEach { armed(it) }
        }

        // Arms the alarm of [action] and records whether Android made it exact
        private suspend fun armed(action: ScheduledAction): ScheduledAction {
            val exact = alarms.schedule(AlarmKind.SCHEDULED_ACTION, action.id, action.runAtMs)
            if (exact != action.exact) repository.setExact(action.id, exact)
            return action.copy(exact = exact)
        }
    }

/**
 * Arms again every waiting reminder and scheduled action. Idempotent, so it runs on every occasion that may need it:
 * a reboot, an app update, the exact alarm access granted, and each start of the MCP server (a force stop of the app
 * disarms its alarms without telling it).
 */
@Singleton
class RemindersRearmer
    @Inject
    constructor(
        private val reminders: ReminderManager,
        private val scheduledActions: ScheduledActionManager,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        suspend fun rearm() {
            reminders.rearm()
            scheduledActions.rearm()
        }

        /** [rearm] in the background, a failure only logged. */
        fun rearmInBackground() {
            scope.launch { runCatching { rearm() }.onFailure { Logger.w(TAG, "Could not arm the alarms again", it) } }
        }

        private companion object {
            const val TAG = "MCP:RemindersRearmer"
        }
    }
