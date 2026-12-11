package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.services.reminders.AgentNotification
import com.danielealbano.androidremotecontrolmcp.services.reminders.NotificationImportance
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val MAX_TITLE_CHARS = 250
private const val MAX_TEXT_CHARS = 4000
private const val MAX_URI_CHARS = 2000
private val URI_SHAPE = Regex("^[A-Za-z][A-Za-z0-9+.-]*:\\S+$")
private const val FILE_SCHEME = "file:"

/** The arguments the reminders and scheduling tools share, and the schema entries that describe them. */
internal object ReminderToolArguments {
    const val PARAM_TITLE = "title"
    const val PARAM_TEXT = "text"
    const val PARAM_IMPORTANCE = "importance"
    const val PARAM_OPEN_URI = "open_uri"
    const val PARAM_ID = "id"

    /**
     * The notification [arguments] describe: `title` (required), `text`, `importance`, `open_uri`, each string with
     * the placeholders the agent holds replaced by their values.
     */
    fun notificationOf(
        arguments: JsonObject?,
        substitutor: PlaceholderSubstitutor,
    ): AgentNotification {
        val title = substitutor.substitute(McpToolUtils.requireString(arguments, PARAM_TITLE)).trim()
        if (title.isEmpty() || title.length > MAX_TITLE_CHARS) {
            invalid("'$PARAM_TITLE' must hold 1 to $MAX_TITLE_CHARS characters")
        }
        val text = optional(arguments, PARAM_TEXT)?.let { substitutor.substitute(it) }
        if (text != null && text.length > MAX_TEXT_CHARS) {
            invalid("'$PARAM_TEXT' must hold at most $MAX_TEXT_CHARS characters")
        }
        val openUri = optional(arguments, PARAM_OPEN_URI)?.let { uriOf(substitutor.substitute(it)) }
        return AgentNotification(title, text?.ifEmpty { null }, importanceOf(arguments), openUri)
    }

    /** The positive integer id [arguments] give as [name]. */
    fun idOf(
        arguments: JsonObject?,
        name: String = PARAM_ID,
    ): Long {
        val id = McpToolUtils.requireLong(arguments, name)
        return if (id > 0) id else invalid("'$name' must be a positive integer")
    }

    private fun optional(
        arguments: JsonObject?,
        name: String,
    ): String? = arguments?.get(name)?.let { McpToolUtils.requireString(arguments, name) }

    private fun importanceOf(arguments: JsonObject?): NotificationImportance {
        val name = optional(arguments, PARAM_IMPORTANCE) ?: return NotificationImportance.DEFAULT
        val names = NotificationImportance.entries.joinToString { it.wireName }
        return NotificationImportance.of(name) ?: invalid("'$PARAM_IMPORTANCE' must be one of: $names")
    }

    // A file: URI cannot be handed to another app (Android throws FileUriExposedException)
    private fun uriOf(text: String): String =
        when {
            text.length > MAX_URI_CHARS || !URI_SHAPE.matches(text) -> {
                invalid("'$PARAM_OPEN_URI' must be an absolute URI with a scheme, up to $MAX_URI_CHARS characters")
            }

            text.startsWith(FILE_SCHEME, ignoreCase = true) -> {
                invalid("'$PARAM_OPEN_URI' cannot be a file: URI, which Android refuses to hand to another app")
            }

            else -> {
                text
            }
        }

    private fun invalid(message: String): Nothing = throw McpToolException.InvalidParams(message)
}

/** The schema entries of the notification arguments. */
internal fun JsonObjectBuilder.notificationProperties() {
    reminderProperty(ReminderToolArguments.PARAM_TITLE, "string", "Title, 1 to $MAX_TITLE_CHARS characters.")
    reminderProperty(ReminderToolArguments.PARAM_TEXT, "string", "Text under the title, up to $MAX_TEXT_CHARS chars.")
    putJsonObject(ReminderToolArguments.PARAM_IMPORTANCE) {
        put("type", "string")
        putJsonArray("enum") { NotificationImportance.entries.forEach { add(it.wireName) } }
        put("description", "low: silent; default: sound; high: sound and banner. Default default.")
    }
    reminderProperty(
        ReminderToolArguments.PARAM_OPEN_URI,
        "string",
        "URI opened when the notification is tapped (https:, tel:, geo:, ...).",
    )
}

/** A schema entry of [name], of JSON [type], described by [description]. */
internal fun JsonObjectBuilder.reminderProperty(
    name: String,
    type: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", type)
        put("description", description)
    }
}
