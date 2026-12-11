package com.danielealbano.androidremotecontrolmcp.services.sms

import android.provider.Telephony.Mms
import com.danielealbano.androidremotecontrolmcp.services.contacts.flag
import com.danielealbano.androidremotecontrolmcp.services.contacts.long
import com.danielealbano.androidremotecontrolmcp.services.contacts.string

private const val ID = "_id"
private const val MILLIS_PER_SECOND = 1_000L
private const val MMS_ORDER = "${Mms.DATE} DESC, $ID DESC"

// m-send-req and m-retrieve-conf: the messages with a body (a notification not downloaded yet has none)
private const val MESSAGE_TYPE_SEND_REQ = 128
private const val MESSAGE_TYPE_RETRIEVE_CONF = 132
private const val BODY_TYPES = "${Mms.MESSAGE_TYPE} IN ($MESSAGE_TYPE_SEND_REQ, $MESSAGE_TYPE_RETRIEVE_CONF)"

// The address types of the PDU headers (OMA MMS encapsulation): From, To, Cc and Bcc
private const val ADDRESS_FROM = 137
private const val ADDRESS_TO = 151
private const val ADDRESS_CC = 130
private const val ADDRESS_BCC = 129
private val RECIPIENT_TYPES = setOf(ADDRESS_TO, ADDRESS_CC, ADDRESS_BCC)

// The From value the phone stores for its own messages
private const val INSERT_ADDRESS_TOKEN = "insert-address-token"

// The IANA MIBenum of UTF-8, the subject charset the provider stores as ISO-8859-1 text
private const val CHARSET_UTF8 = 106
private const val SMIL_TYPE = "application/smil"
private const val TEXT_TYPE = "text/plain"

private val MMS_COLUMNS =
    listOf(
        ID,
        Mms.THREAD_ID,
        Mms.MESSAGE_BOX,
        Mms.DATE,
        Mms.DATE_SENT,
        Mms.READ,
        Mms.SUBSCRIPTION_ID,
        Mms.SUBJECT,
        Mms.SUBJECT_CHARSET,
    )

private val PART_NAME_COLUMNS = listOf(Mms.Part.FILENAME, Mms.Part.NAME, Mms.Part.CONTENT_LOCATION)

/** The MMS reads: the messages with a body, their addresses and their parts (the SMIL layout left out). */
internal class MmsReader(
    private val provider: SmsProviderPlatform,
    private val sms: SmsReader,
) {
    suspend fun search(
        filter: MmsFilter,
        limit: Int,
        offset: Int,
    ): MmsPage {
        val threads = filter.number?.let { sms.threadIdsFor(it) }
        val selection = SmsSelection()
        selection.add(BODY_TYPES)
        filter.box?.let { selection.add("${Mms.MESSAGE_BOX} = ${it.code}") }
        if (filter.unreadOnly) selection.add("${Mms.READ} = 0")
        filter.threadId?.let { selection.add("${Mms.THREAD_ID} = $it") }
        threads?.let { selection.add("${Mms.THREAD_ID} IN (${it.joinToString(",")})") }
        // A message at second s covers [s, s + 1): from includes it when s >= from, to excludes it when s >= to
        filter.fromMillis?.let { selection.add("${Mms.DATE} >= ${secondsUp(it)}") }
        filter.toMillis?.let { selection.add("${Mms.DATE} < ${secondsUp(it)}") }
        val rows =
            if (threads?.isEmpty() == true) {
                emptyList()
            } else {
                val query = SmsQuery(SmsTable.MMS, MMS_COLUMNS, selection.selection(), sortOrder = MMS_ORDER)
                provider.rows(query, offset, limit + 1)
            }
        return MmsPage(rows.take(limit).map { messageOf(it) }, offset, rows.size > limit)
    }

    suspend fun message(id: Long): MmsMessage? =
        provider
            .rows(SmsQuery(SmsTable.MMS, MMS_COLUMNS, "$ID = $id AND $BODY_TYPES"), 0, 1)
            .firstOrNull()
            ?.let { messageOf(it) }

    private suspend fun messageOf(row: SmsRow): MmsMessage {
        val id = row.long(ID) ?: 0L
        val addresses = provider.mmsAddresses(id)
        return MmsMessage(
            mmsId = id,
            threadId = row.long(Mms.THREAD_ID) ?: 0L,
            boxCode = row.long(Mms.MESSAGE_BOX)?.toInt() ?: 0,
            dateMillis = (row.long(Mms.DATE) ?: 0L) * MILLIS_PER_SECOND,
            dateSentMillis = row.long(Mms.DATE_SENT)?.takeIf { it > 0 }?.let { it * MILLIS_PER_SECOND },
            read = row.flag(Mms.READ),
            subscriptionId = row.long(Mms.SUBSCRIPTION_ID)?.toInt()?.takeIf { it >= 0 },
            from = addresses.firstOrNull { typeOf(it) == ADDRESS_FROM }?.let(::addressOf),
            to = addresses.filter { typeOf(it) in RECIPIENT_TYPES }.mapNotNull(::addressOf),
            subject = subjectOf(row),
            parts = provider.mmsParts(id).mapNotNull(::partOf),
        )
    }

    private fun typeOf(row: SmsRow): Int? = row.long(Mms.Addr.TYPE)?.toInt()

    private fun addressOf(row: SmsRow): String? {
        val address = row.string(Mms.Addr.ADDRESS)
        return address?.takeIf { it.isNotBlank() && it != INSERT_ADDRESS_TOKEN }
    }

    private fun subjectOf(row: SmsRow): String? {
        val subject = row.string(Mms.SUBJECT)?.takeIf { it.isNotEmpty() }
        val utf8 = row.long(Mms.SUBJECT_CHARSET)?.toInt() == CHARSET_UTF8
        return if (subject != null && utf8) utf8Of(subject) else subject
    }

    private fun utf8Of(stored: String): String = String(stored.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8)

    private fun partOf(row: SmsRow): MmsPart? {
        val contentType = row.string(Mms.Part.CONTENT_TYPE)?.lowercase()
        return if (contentType == null || contentType == SMIL_TYPE) {
            null
        } else {
            MmsPart(
                partId = row.long(ID) ?: 0L,
                contentType = contentType,
                name = partNameOf(row),
                text = if (contentType == TEXT_TYPE) row.string(Mms.Part.TEXT) else null,
            )
        }
    }

    private fun partNameOf(row: SmsRow): String? =
        PART_NAME_COLUMNS.firstNotNullOfOrNull { column -> row.string(column)?.takeIf { it.isNotBlank() } }

    private fun secondsUp(millis: Long): Long = Math.floorDiv(millis + MILLIS_PER_SECOND - 1, MILLIS_PER_SECOND)
}
