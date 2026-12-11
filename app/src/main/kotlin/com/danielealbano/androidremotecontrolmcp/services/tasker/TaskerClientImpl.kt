package com.danielealbano.androidremotecontrolmcp.services.tasker

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import com.danielealbano.androidremotecontrolmcp.utils.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.random.Random

/**
 * [TaskerClient] built on Tasker's published `TaskerIntent` (v1.3.3) and content provider: the same package names,
 * action, extras, permission and preference columns.
 */
class TaskerClientImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : TaskerClient {
        override val appPackageName: String
            get() = context.packageName

        override fun status(): TaskerStatus {
            val packageName =
                PACKAGES.firstOrNull { isInstalled(it) } ?: return TaskerStatus(TaskerState.NOT_INSTALLED, null)
            val state =
                when {
                    context.checkSelfPermission(PERMISSION_RUN_TASKS) != PackageManager.PERMISSION_GRANTED -> {
                        TaskerState.PERMISSION_MISSING
                    }

                    !preference(COLUMN_ENABLED) -> {
                        TaskerState.DISABLED
                    }

                    !preference(COLUMN_EXTERNAL_ACCESS) -> {
                        TaskerState.EXTERNAL_ACCESS_OFF
                    }

                    else -> {
                        TaskerState.READY
                    }
                }
            return TaskerStatus(state, packageName)
        }

        override fun runTask(
            packageName: String,
            name: String,
            variables: List<Pair<String, String>>,
        ) {
            val intent =
                Intent(ACTION_TASK)
                    .setPackage(packageName)
                    .setData(Uri.parse("$TASK_ID_SCHEME:${Random.nextLong()}"))
                    .putExtra(EXTRA_VERSION_NUMBER, VERSION_NUMBER)
                    .putExtra(EXTRA_TASK_NAME, name)
            if (variables.isNotEmpty()) {
                intent.putStringArrayListExtra(EXTRA_VAR_NAMES, ArrayList(variables.map { it.first }))
                intent.putStringArrayListExtra(EXTRA_VAR_VALUES, ArrayList(variables.map { it.second }))
            }
            context.sendBroadcast(intent)
        }

        override fun listTasks(): List<TaskerTask>? {
            val read =
                runCatching {
                    context.contentResolver.query(Uri.parse(TASKS_URI), null, null, null, null)?.use(::readTasks)
                }
            read.exceptionOrNull()?.let { Logger.w(TAG, "Tasker's task list could not be read", it) }
            return read.getOrNull()
        }

        private fun readTasks(cursor: Cursor): List<TaskerTask> {
            val nameColumn = cursor.getColumnIndex(COLUMN_NAME)
            val projectColumn = cursor.getColumnIndex(COLUMN_PROJECT_NAME)
            if (nameColumn < 0) return emptyList()
            val tasks = mutableListOf<TaskerTask>()
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameColumn) ?: continue
                tasks += TaskerTask(name, if (projectColumn < 0) null else cursor.getString(projectColumn))
            }
            return tasks
        }

        private fun isInstalled(packageName: String): Boolean =
            runCatching {
                context.packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            }.isSuccess

        private fun preference(column: String): Boolean =
            runCatching {
                context.contentResolver.query(Uri.parse(PREFS_URI), arrayOf(column), null, null, null)?.use {
                    it.moveToFirst() && it.getString(0) == TRUE
                }
            }.getOrNull() == true

        companion object {
            private const val TAG = "MCP:Tasker"

            /** The Play Store package, then the direct-purchase one; `TaskerIntent` prefers the first when both are. */
            val PACKAGES = listOf("net.dinglisch.android.taskerm", "net.dinglisch.android.tasker")

            /** The permission Tasker requires to run a task for another app. */
            const val PERMISSION_RUN_TASKS = "net.dinglisch.android.tasker.PERMISSION_RUN_TASKS"

            const val ACTION_TASK = "net.dinglisch.android.tasker.ACTION_TASK"
            const val EXTRA_TASK_NAME = "task_name"
            const val EXTRA_VERSION_NUMBER = "version_number"
            const val VERSION_NUMBER = "1.1"
            const val EXTRA_VAR_NAMES = "varNames"
            const val EXTRA_VAR_VALUES = "varValues"
            private const val TASK_ID_SCHEME = "id"

            private const val TASKS_URI = "content://net.dinglisch.android.tasker/tasks"
            private const val PREFS_URI = "content://net.dinglisch.android.tasker/prefs"
            private const val COLUMN_NAME = "name"
            private const val COLUMN_PROJECT_NAME = "project_name"
            private const val COLUMN_ENABLED = "enabled"
            private const val COLUMN_EXTERNAL_ACCESS = "ext_access"
            private const val TRUE = "true"
        }
    }
