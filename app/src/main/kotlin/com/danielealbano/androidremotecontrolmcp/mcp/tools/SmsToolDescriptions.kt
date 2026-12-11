package com.danielealbano.androidremotecontrolmcp.mcp.tools

internal object SmsToolNames {
    const val LIST_THREADS = "list_sms_threads"
    const val SEARCH_SMS = "search_sms"
    const val GET_SMS = "get_sms"
    const val SEND_SMS = "send_sms"
    const val WAIT_FOR_SMS = "wait_for_sms"
    const val SEARCH_MMS = "search_mms"
    const val GET_MMS = "get_mms"
    const val SEND_MMS = "send_mms"
    const val MARK_READ = "mark_sms_read"
    const val DELETE_SMS = "delete_sms"
    const val DELETE_MMS = "delete_mms"
    const val APP_STATUS = "get_sms_app_status"
}

/** The pages of the SMS reads. */
internal const val THREADS_DEFAULT_LIMIT = 20
internal const val THREADS_MAX_LIMIT = 100
internal const val SMS_DEFAULT_LIMIT = 50
internal const val SMS_MAX_LIMIT = 200
internal const val MMS_DEFAULT_LIMIT = 20
internal const val MMS_MAX_LIMIT = 50

/** The sends' bounds. */
internal const val SMS_MAX_RECIPIENTS = 10
internal const val SMS_MAX_TEXT_LENGTH = 5_000
internal const val MMS_MAX_SUBJECT_LENGTH = 200
internal const val MMS_MAX_ATTACHMENTS = 10
internal const val SEND_SMS_DEFAULT_TIMEOUT_S = 60
internal const val SEND_SMS_MAX_TIMEOUT_S = 120
internal const val SEND_MMS_DEFAULT_TIMEOUT_S = 120
internal const val SEND_MMS_MAX_TIMEOUT_S = 300

/** `wait_for_sms`' bounds. */
internal const val WAIT_DEFAULT_TIMEOUT_S = 60
internal const val WAIT_MAX_TIMEOUT_S = 300
internal const val WAIT_MAX_PATTERN_LENGTH = 500

/** The sends' `confirm`. */
internal const val SMS_SEND_CONFIRM_SENTENCE =
    "confirm: set it to true ONLY when the user explicitly asked to send this message to these recipients."

/** The deletes' `confirm`. */
internal const val SMS_DELETE_CONFIRM_SENTENCE =
    "confirm: set it to true ONLY when the user has explicitly approved this deletion."

/** Why the changes are refused on almost every phone. */
private const val DEFAULT_APP_SENTENCE =
    "Android lets only the default SMS app change messages, and this app never is: the call is refused with the " +
        "default app's package unless this app is the default."

/** The descriptions of the SMS tools; `prefix` is the tool name prefix. */
internal object SmsToolDescriptions {
    val listThreads: String =
        "Lists the SMS/MMS conversations, newest first: thread_id, date of the last message, message_count, " +
            "unread_count, snippet (the last message), participants (number and contact) and has_attachment. " +
            "'limit' 1 to $THREADS_MAX_LIMIT (default $THREADS_DEFAULT_LIMIT), 'offset' from 0."

    val searchSms: String =
        "Searches the SMS, newest first: 'number' (the conversations with it, any format), 'text' (contained, " +
            "ignoring case for ASCII), 'box' (inbox, sent, draft, outbox, failed, queued), 'from' (inclusive) and " +
            "'to' (exclusive) as ISO-8601 date-times with offset, 'unread_only', 'thread_id', 'limit' 1 to " +
            "$SMS_MAX_LIMIT (default $SMS_DEFAULT_LIMIT) and 'offset'. Returns messages (sms_id, thread_id, box, " +
            "number, contact, date, date_sent, read, status, subscription_id, body), offset and has_more. " +
            CONTACT_CLEAR_TEXT_SENTENCE

    val getSms: String = "Returns the SMS 'sms_id' with the fields of search_sms."

    fun sendSms(prefix: String): String =
        "Sends 'text' as one SMS to each number of 'to' (1 to $SMS_MAX_RECIPIENTS), split into parts when long, " +
            "from the SIM 'account_id' (${prefix}${SmsToolNames.APP_STATUS} lists them; default: the default " +
            "SMS SIM). Waits up to 'timeout_seconds' (default $SEND_SMS_DEFAULT_TIMEOUT_S, at most " +
            "$SEND_SMS_MAX_TIMEOUT_S) for Android's result and returns, per number as given, status (sent, failed " +
            "with error and error_code, or timeout when Android had not answered) and parts. " +
            "$CONTACT_CLEAR_TEXT_SENTENCE $SMS_SEND_CONFIRM_SENTENCE $CONTACT_KEY_SENTENCE"

    val waitForSms: String =
        "Waits for the next SMS that arrives from 'from' (any format, or a sender name) and whose text contains a " +
            "match of the regular expression 'pattern', each optional, for up to 'timeout_seconds' (default " +
            "$WAIT_DEFAULT_TIMEOUT_S, at most $WAIT_MAX_TIMEOUT_S). Returns received and, when true, message " +
            "(number, contact, body, date, subscription_id). Only SMS arriving during the call count."

    val searchMms: String =
        "Searches the downloaded MMS, newest first, with the filters of search_sms but 'text' (box: inbox, sent, " +
            "draft, outbox, failed), 'limit' 1 to $MMS_MAX_LIMIT (default $MMS_DEFAULT_LIMIT). Returns messages " +
            "(mms_id, thread_id, box, date, date_sent, read, subscription_id, from, to, subject, text, parts with " +
            "part_id, content_type and name), offset and has_more."

    val getMms: String =
        "Returns the MMS 'mms_id' with the fields of search_mms. With 'location_id' (a storage location) every " +
            "non-text part is saved in it, under 'directory' (default: its root) as mms_<mms_id>_<part_id> with the " +
            "extension of its name, and each saved part gets saved_path and size_bytes."

    fun sendMms(prefix: String): String =
        "Sends one MMS to all numbers of 'to' (1 to $SMS_MAX_RECIPIENTS, a group message): 'subject', 'text' and up " +
            "to $MMS_MAX_ATTACHMENTS 'attachments' (images, videos, audio or vCards read from storage locations), at " +
            "least a text or an attachment, within the carrier's size limit. Needs mobile data. 'account_id' as in " +
            "${prefix}${SmsToolNames.SEND_SMS}; waits up to 'timeout_seconds' (default $SEND_MMS_DEFAULT_TIMEOUT_S, " +
            "at most $SEND_MMS_MAX_TIMEOUT_S) and returns the result per number. $CONTACT_CLEAR_TEXT_SENTENCE " +
            "$SMS_SEND_CONFIRM_SENTENCE $CONTACT_KEY_SENTENCE"

    val markRead: String = "Marks the SMS 'sms_id' read. $DEFAULT_APP_SENTENCE"

    val deleteSms: String = "Deletes the SMS 'sms_id'. $DEFAULT_APP_SENTENCE $SMS_DELETE_CONFIRM_SENTENCE"

    val deleteMms: String = "Deletes the MMS 'mms_id'. $DEFAULT_APP_SENTENCE $SMS_DELETE_CONFIRM_SENTENCE"

    val appStatus: String =
        "Returns default_sms_package (the default SMS app), is_default, role_available, permissions (READ_SMS, " +
            "SEND_SMS, RECEIVE_SMS, READ_PHONE_STATE and READ_CONTACTS, each granted or not), can (what the SMS " +
            "tools can do now) and sims (subscription_id, the account_id of the sends, sim_slot, display_name, " +
            "carrier_name, default_for_sms; null without READ_PHONE_STATE)."
}
