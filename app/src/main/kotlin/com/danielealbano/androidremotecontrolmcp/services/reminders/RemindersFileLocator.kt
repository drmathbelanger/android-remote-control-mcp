package com.danielealbano.androidremotecontrolmcp.services.reminders

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** Where the reminders and the scheduled actions are kept. */
fun interface RemindersFileLocator {
    /** The file [name] in the family's own directory, which may not exist yet. */
    fun fileOf(name: String): File
}

/**
 * Keeps the files in the app's no-backup storage: a backup restored on another phone must never bring scheduled
 * actions or reminders with it.
 */
class RemindersFileLocatorImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : RemindersFileLocator {
        override fun fileOf(name: String): File = File(File(context.noBackupFilesDir, DIRECTORY), name)

        private companion object {
            const val DIRECTORY = "reminders"
        }
    }

/** The wall clock, in epoch milliseconds; a seam for the tests. */
fun interface ReminderClock {
    fun nowMs(): Long
}

/** [ReminderClock] on the system clock. */
class SystemReminderClock
    @Inject
    constructor() : ReminderClock {
        override fun nowMs(): Long = System.currentTimeMillis()
    }
