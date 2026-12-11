package com.danielealbano.androidremotecontrolmcp.services.reminders

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** The most reminders that can wait at once. */
const val MAX_PENDING_REMINDERS = 100

/** The reminders waiting to be posted, kept across restarts and reboots. */
interface ReminderRepository {
    /** Stores a reminder for [notification] at [triggerAtMs]; null when [MAX_PENDING_REMINDERS] already wait. */
    suspend fun add(
        notification: AgentNotification,
        triggerAtMs: Long,
        nowMs: Long,
    ): Reminder?

    /** Every waiting reminder, the soonest first. */
    suspend fun all(): List<Reminder>

    /** Forgets the reminder [id] and returns it; null when no reminder [id] waits. */
    suspend fun remove(id: Long): Reminder?
}

/** [ReminderRepository] in a JSON file of the app's private storage. */
@Singleton
class ReminderRepositoryImpl
    @Inject
    constructor(
        locator: RemindersFileLocator,
    ) : ReminderRepository {
        private val file = JsonStateFile(locator.fileOf(FILE_NAME), RemindersState.serializer()) { RemindersState() }
        private val mutex = Mutex()
        private var cached: RemindersState? = null

        override suspend fun add(
            notification: AgentNotification,
            triggerAtMs: Long,
            nowMs: Long,
        ): Reminder? =
            update { state ->
                if (state.reminders.size >= MAX_PENDING_REMINDERS) {
                    state to null
                } else {
                    val reminder = Reminder(state.nextId, notification, triggerAtMs, nowMs)
                    state.copy(nextId = state.nextId + 1, reminders = state.reminders + reminder) to reminder
                }
            }

        override suspend fun all(): List<Reminder> =
            update { state -> state to state.reminders.sortedBy { it.triggerAtMs } }

        override suspend fun remove(id: Long): Reminder? =
            update { state ->
                val reminder = state.reminders.firstOrNull { it.id == id }
                if (reminder == null) state to null else state.copy(reminders = state.reminders - reminder) to reminder
            }

        // Runs [change] on the current state under the lock, saving the state it returns when it differs
        private suspend fun <R> update(change: (RemindersState) -> Pair<RemindersState, R>): R =
            mutex.withLock {
                withContext(Dispatchers.IO) {
                    val current = cached ?: file.read()
                    val (next, result) = change(current)
                    if (next != current) file.write(next)
                    cached = next
                    result
                }
            }

        private companion object {
            const val FILE_NAME = "reminders.json"
        }
    }
