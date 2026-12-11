package com.danielealbano.androidremotecontrolmcp.services.tasker

/** Whether Tasker can take a task from this app, the checks of Tasker's own `TaskerIntent.testStatus`, in order. */
enum class TaskerState {
    /** Neither Tasker package is installed. */
    NOT_INSTALLED,

    /** This app does not hold Tasker's `PERMISSION_RUN_TASKS`. */
    PERMISSION_MISSING,

    /** Tasker is turned off in Tasker. */
    DISABLED,

    /** Tasker's preference Misc, Allow External Access is off. */
    EXTERNAL_ACCESS_OFF,

    /** Tasker takes tasks from this app. */
    READY,
}

/**
 * The state of Tasker on this phone.
 *
 * @property state where the checks stopped.
 * @property packageName the installed Tasker package, null when none is.
 */
data class TaskerStatus(
    val state: TaskerState,
    val packageName: String?,
)

/**
 * One task the user named in Tasker.
 *
 * @property name its name.
 * @property projectName the project it is in, null when Tasker gives none.
 */
data class TaskerTask(
    val name: String,
    val projectName: String?,
)

/** Talks to Tasker through its public interface: the `ACTION_TASK` broadcast and its content provider. */
interface TaskerClient {
    /** This app's package name, the one to grant Tasker's permission to. */
    val appPackageName: String

    /** Tasker's state for this app. */
    fun status(): TaskerStatus

    /**
     * Asks the Tasker [packageName] to run the task [name], with [variables] (names with their `%`, such as `%par1`)
     * as its local variables. Tasker runs it asynchronously and ignores a name it does not know.
     */
    fun runTask(
        packageName: String,
        name: String,
        variables: List<Pair<String, String>>,
    )

    /** Tasker's named tasks, alphabetically, or null when Tasker's content provider gave no answer. */
    fun listTasks(): List<TaskerTask>?
}
