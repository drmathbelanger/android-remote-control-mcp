package com.danielealbano.androidremotecontrolmcp.services.reminders

import kotlinx.serialization.Serializable

/** How much a notification the agent posts interrupts; each level has its own notification category. */
enum class NotificationImportance(
    val wireName: String,
) {
    LOW("low"),
    DEFAULT("default"),
    HIGH("high"),
    ;

    companion object {
        /** The importance named [wireName], or null for an unknown name. */
        fun of(wireName: String): NotificationImportance? = entries.firstOrNull { it.wireName == wireName }
    }
}

/** A notification the agent asks for: its title, optional text, how much it interrupts, and a URI opened on tap. */
@Serializable
data class AgentNotification(
    val title: String,
    val text: String? = null,
    val importance: NotificationImportance = NotificationImportance.DEFAULT,
    val openUri: String? = null,
)

/** A reminder: [notification], posted at [triggerAtMs] (epoch milliseconds). */
@Serializable
data class Reminder(
    val id: Long,
    val notification: AgentNotification,
    val triggerAtMs: Long,
    val createdAtMs: Long,
)

/** The reminders still waiting, and the id the next one gets. */
@Serializable
internal data class RemindersState(
    val nextId: Long = 1,
    val reminders: List<Reminder> = emptyList(),
)
