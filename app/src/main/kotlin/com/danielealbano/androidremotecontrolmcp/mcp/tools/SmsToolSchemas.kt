package com.danielealbano.androidremotecontrolmcp.mcp.tools

import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** The boxes `search_sms` accepts. */
internal val SMS_BOXES = listOf("inbox", "sent", "draft", "outbox", "failed", "queued")

/** The boxes `search_mms` accepts (MMS has no queued box). */
internal val MMS_BOXES = listOf("inbox", "sent", "draft", "outbox", "failed")

private fun JsonObjectBuilder.property(
    name: String,
    type: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", type)
        put("description", description)
    }
}

private fun JsonObjectBuilder.idProperty(
    name: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", "integer")
        put("minimum", 1)
        put("description", description)
    }
}

private fun JsonObjectBuilder.boxProperty(boxes: List<String>) {
    putJsonObject("box") {
        put("type", "string")
        putJsonArray("enum") { boxes.forEach { add(it) } }
        put("description", "Only the messages of this box")
    }
}

private fun JsonObjectBuilder.pageProperties(
    defaultLimit: Int,
    maxLimit: Int,
) {
    property("limit", "integer", "Results per page, 1 to $maxLimit (default $defaultLimit)")
    property("offset", "integer", "Results to skip, from 0 (default 0)")
}

private fun JsonObjectBuilder.filterProperties(boxes: List<String>) {
    property("number", "string", "Only the conversations with this number, in any format")
    boxProperty(boxes)
    property("from", "string", "Only messages from this ISO-8601 date-time with offset (inclusive)")
    property("to", "string", "Only messages before this ISO-8601 date-time with offset (exclusive)")
    property("unread_only", "boolean", "Only unread messages (default false)")
    idProperty("thread_id", "Only the messages of this conversation")
}

private fun JsonObjectBuilder.recipientsProperty() {
    putJsonObject("to") {
        put("type", "array")
        put("minItems", 1)
        put("maxItems", SMS_MAX_RECIPIENTS)
        putJsonObject("items") { put("type", "string") }
        put("description", "The phone numbers, each with 3 to 15 digits and an optional leading +")
    }
}

private fun JsonObjectBuilder.sendProperties(
    defaultTimeout: Int,
    maxTimeout: Int,
) {
    idProperty("account_id", "The SIM to send from (subscription_id); default: the default SMS SIM")
    property(
        "timeout_seconds",
        "integer",
        "How long to wait for Android's result, 1 to $maxTimeout (default $defaultTimeout)",
    )
    putJsonObject("idempotency_key") {
        put("type", "string")
        put("minLength", 1)
        put("maxLength", CONTACT_KEY_MAX_LENGTH)
        put("description", CONTACT_KEY_SENTENCE)
    }
    property("confirm", "boolean", SMS_SEND_CONFIRM_SENTENCE)
}

private fun idOnly(
    name: String,
    description: String,
): ToolSchema = ToolSchema(properties = buildJsonObject { idProperty(name, description) }, required = listOf(name))

private fun deletion(
    name: String,
    description: String,
): ToolSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                idProperty(name, description)
                property("confirm", "boolean", SMS_DELETE_CONFIRM_SENTENCE)
            },
        required = listOf(name, "confirm"),
    )

/** The input schemas of the SMS tools. */
internal object SmsToolSchemas {
    val listThreads =
        ToolSchema(
            properties = buildJsonObject { pageProperties(THREADS_DEFAULT_LIMIT, THREADS_MAX_LIMIT) },
            required = emptyList(),
        )

    val searchSms =
        ToolSchema(
            properties =
                buildJsonObject {
                    filterProperties(SMS_BOXES)
                    property("text", "string", "Only messages containing this text")
                    pageProperties(SMS_DEFAULT_LIMIT, SMS_MAX_LIMIT)
                },
            required = emptyList(),
        )

    val getSms = idOnly("sms_id", "The SMS, from search_sms")

    val sendSms =
        ToolSchema(
            properties =
                buildJsonObject {
                    recipientsProperty()
                    property("text", "string", "The message, 1 to $SMS_MAX_TEXT_LENGTH characters")
                    sendProperties(SEND_SMS_DEFAULT_TIMEOUT_S, SEND_SMS_MAX_TIMEOUT_S)
                },
            required = listOf("to", "text", "idempotency_key", "confirm"),
        )

    val waitForSms =
        ToolSchema(
            properties =
                buildJsonObject {
                    property("from", "string", "Only SMS from this number (any format) or sender name")
                    property("pattern", "string", "Only SMS whose text contains a match of this regular expression")
                    property(
                        "timeout_seconds",
                        "integer",
                        "How long to wait, 1 to $WAIT_MAX_TIMEOUT_S (default $WAIT_DEFAULT_TIMEOUT_S)",
                    )
                },
            required = emptyList(),
        )

    val searchMms =
        ToolSchema(
            properties =
                buildJsonObject {
                    filterProperties(MMS_BOXES)
                    pageProperties(MMS_DEFAULT_LIMIT, MMS_MAX_LIMIT)
                },
            required = emptyList(),
        )

    val getMms =
        ToolSchema(
            properties =
                buildJsonObject {
                    idProperty("mms_id", "The MMS, from search_mms")
                    property("location_id", "string", "Save the non-text parts in this storage location")
                    property("directory", "string", "The directory in the location (default: its root)")
                },
            required = listOf("mms_id"),
        )

    val sendMms =
        ToolSchema(
            properties =
                buildJsonObject {
                    recipientsProperty()
                    property("subject", "string", "The subject, at most $MMS_MAX_SUBJECT_LENGTH characters")
                    property("text", "string", "The text, at most $SMS_MAX_TEXT_LENGTH characters")
                    putJsonObject("attachments") {
                        put("type", "array")
                        put("maxItems", MMS_MAX_ATTACHMENTS)
                        putJsonObject("items") {
                            put("type", "object")
                            putJsonObject("properties") {
                                property("location_id", "string", "The storage location of the file")
                                property("path", "string", "The file's path in the location")
                            }
                            putJsonArray("required") {
                                add("location_id")
                                add("path")
                            }
                        }
                        put("description", "Image, video, audio or vCard files")
                    }
                    sendProperties(SEND_MMS_DEFAULT_TIMEOUT_S, SEND_MMS_MAX_TIMEOUT_S)
                },
            required = listOf("to", "idempotency_key", "confirm"),
        )

    val markRead = idOnly("sms_id", "The SMS, from search_sms")

    val deleteSms = deletion("sms_id", "The SMS, from search_sms")

    val deleteMms = deletion("mms_id", "The MMS, from search_mms")

    val appStatus = ToolSchema(properties = buildJsonObject { }, required = emptyList())
}
