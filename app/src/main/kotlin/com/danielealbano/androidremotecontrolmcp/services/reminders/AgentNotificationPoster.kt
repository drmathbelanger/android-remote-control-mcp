package com.danielealbano.androidremotecontrolmcp.services.reminders

/** A notification the agent posted that is still showing. */
data class PostedNotification(
    val id: Int,
    val title: String?,
    val text: String?,
    val importance: NotificationImportance?,
    val postedAtMs: Long,
)

/** Posts the agent's notifications on the phone, each in the notification category of its importance. */
interface AgentNotificationPoster {
    /** Null when a notification of [importance] can show; otherwise what stops it and how to allow it. */
    fun unavailableReason(importance: NotificationImportance): String?

    /**
     * Posts [notification] with the id [id], replacing the agent's notification showing with that id, or with a new
     * id when [id] is null; returns the id.
     */
    fun post(
        notification: AgentNotification,
        id: Int?,
    ): Int

    /** Removes the agent's notification [id]; false when none of the agent's notifications showing has that id. */
    fun cancel(id: Int): Boolean

    /** The agent's notifications still showing, the newest first. */
    fun list(): List<PostedNotification>
}
