package com.danielealbano.androidremotecontrolmcp.services.reminders

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Runs one due scheduled action, under WorkManager's wake lock and time budget. It always reports success: the action
 * runs at most once, so WorkManager must never retry it (a retry finds it claimed, and does nothing).
 */
@HiltWorker
class ScheduledActionWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted params: WorkerParameters,
        private val runner: ScheduledActionRunner,
    ) : CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            val id = inputData.getLong(KEY_ACTION_ID, NO_ID)
            if (id != NO_ID) runner.runDue(id)
            return Result.success()
        }

        companion object {
            /** The input data key of the id of the action to run. */
            const val KEY_ACTION_ID = "scheduled_action_id"
            private const val NO_ID = -1L
        }
    }

/** Hands a due scheduled action to [ScheduledActionWorker]. */
fun interface ScheduledActionLauncher {
    /** Starts the run of the action [id] as soon as Android allows; a second launch of the same id is ignored. */
    fun launch(id: Long)
}

/** [ScheduledActionLauncher] on WorkManager: expedited unique work, one per action. */
class ScheduledActionLauncherImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : ScheduledActionLauncher {
        override fun launch(id: Long) {
            val request =
                OneTimeWorkRequestBuilder<ScheduledActionWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setInputData(workDataOf(ScheduledActionWorker.KEY_ACTION_ID to id))
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork("$WORK_NAME_PREFIX$id", ExistingWorkPolicy.KEEP, request)
        }

        private companion object {
            const val WORK_NAME_PREFIX = "scheduled_action_"
        }
    }
