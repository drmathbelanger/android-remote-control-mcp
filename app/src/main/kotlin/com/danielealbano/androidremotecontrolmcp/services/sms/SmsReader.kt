package com.danielealbano.androidremotecontrolmcp.services.sms

import android.provider.Telephony.CanonicalAddressesColumns
import android.provider.Telephony.Mms
import android.provider.Telephony.Sms
import android.provider.Telephony.Threads
import com.danielealbano.androidremotecontrolmcp.services.contacts.flag
import com.danielealbano.androidremotecontrolmcp.services.contacts.long
import com.danielealbano.androidremotecontrolmcp.services.contacts.string

/** The most rows a scan of a whole table reads (canonical addresses, threads, unread messages). */
internal const val SMS_SCAN_LIMIT = 100_000

private const val ID = "_id"
private const val SMS_ORDER = "${Sms.DATE} DESC, $ID DESC"

private val SMS_COLUMNS =
    listOf(
        ID,
        Sms.THREAD_ID,
        Sms.TYPE,
        Sms.ADDRESS,
        Sms.DATE,
        Sms.DATE_SENT,
        Sms.READ,
        Sms.STATUS,
        Sms.SUBSCRIPTION_ID,
        Sms.BODY,
    )

private val THREAD_COLUMNS =
    listOf(ID, Threads.DATE, Threads.MESSAGE_COUNT, Threads.RECIPIENT_IDS, Threads.SNIPPET, Threads.HAS_ATTACHMENT)

/** Builds a selection: fixed conditions on numbers written as literals, and conditions on text bound as arguments. */
internal class SmsSelection {
    private val conditions = ArrayList<String>()
    val args = ArrayList<String>()

    fun add(condition: String) {
        conditions += condition
    }

    /** `[column] LIKE '%[text]%'` with the wildcards of [text] escaped, bound as an argument. */
    fun contains(
        column: String,
        text: String,
    ) {
        conditions += "$column LIKE ? ESCAPE '\\'"
        args += "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
    }

    fun selection(): String? = conditions.takeIf { it.isNotEmpty() }?.joinToString(" AND ")
}

/**
 * The SMS and conversation reads. No input text ever reaches SQL except bound as an argument: numbers, ids, box codes
 * and dates are literals the logic writes, and a number filter becomes the ids of the conversations with that number.
 */
internal class SmsReader(
    private val provider: SmsProviderPlatform,
) {
    suspend fun threads(
        limit: Int,
        offset: Int,
    ): SmsThreadPage {
        val query = SmsQuery(SmsTable.THREADS, THREAD_COLUMNS, sortOrder = "${Threads.DATE} DESC, $ID DESC")
        val rows = provider.rows(query, offset, limit + 1)
        val page = rows.take(limit)
        val ids = page.mapNotNull { it.long(ID) }
        val unread = unreadCounts(ids)
        val addresses = canonicalAddresses(page.flatMap(::recipientIdsOf).toSet())
        val threads =
            page.map { row ->
                val id = row.long(ID) ?: 0L
                SmsThread(
                    threadId = id,
                    dateMillis = row.long(Threads.DATE) ?: 0L,
                    messageCount = row.long(Threads.MESSAGE_COUNT)?.toInt() ?: 0,
                    unreadCount = unread[id] ?: 0,
                    snippet = row.string(Threads.SNIPPET),
                    numbers = recipientIdsOf(row).mapNotNull(addresses::get),
                    hasAttachment = row.flag(Threads.HAS_ATTACHMENT),
                )
            }
        return SmsThreadPage(threads, offset, rows.size > limit)
    }

    suspend fun search(
        filter: SmsFilter,
        limit: Int,
        offset: Int,
    ): SmsPage {
        val threads = filter.number?.let { threadIdsFor(it) }
        val selection = SmsSelection()
        filter.box?.let { selection.add("${Sms.TYPE} = ${it.code}") }
        if (filter.unreadOnly) selection.add("${Sms.READ} = 0")
        filter.threadId?.let { selection.add("${Sms.THREAD_ID} = $it") }
        threads?.let { selection.add("${Sms.THREAD_ID} IN (${it.joinToString(",")})") }
        filter.fromMillis?.let { selection.add("${Sms.DATE} >= $it") }
        filter.toMillis?.let { selection.add("${Sms.DATE} < $it") }
        filter.text?.let { selection.contains(Sms.BODY, it) }
        val rows =
            if (threads?.isEmpty() == true) {
                emptyList()
            } else {
                val query = SmsQuery(SmsTable.SMS, SMS_COLUMNS, selection.selection(), selection.args, SMS_ORDER)
                provider.rows(query, offset, limit + 1)
            }
        return SmsPage(rows.take(limit).map(::smsOf), offset, rows.size > limit)
    }

    suspend fun message(id: Long): SmsMessage? =
        provider.rows(SmsQuery(SmsTable.SMS, SMS_COLUMNS, "$ID = $id"), 0, 1).firstOrNull()?.let(::smsOf)

    /** The ids of the conversations whose participants include [number] (loosely matched). */
    suspend fun threadIdsFor(number: String): Set<Long> {
        val addressQuery = SmsQuery(SmsTable.CANONICAL_ADDRESSES, listOf(ID, CanonicalAddressesColumns.ADDRESS))
        val addressIds =
            provider
                .rows(addressQuery, 0, SMS_SCAN_LIMIT)
                .filter { row -> isNumber(row.string(CanonicalAddressesColumns.ADDRESS), number) }
                .mapNotNull { it.long(ID) }
                .toSet()
        val threads =
            if (addressIds.isEmpty()) {
                emptyList()
            } else {
                provider.rows(SmsQuery(SmsTable.THREADS, listOf(ID, Threads.RECIPIENT_IDS)), 0, SMS_SCAN_LIMIT)
            }
        return threads
            .filter { row -> recipientIdsOf(row).any(addressIds::contains) }
            .mapNotNull { it.long(ID) }
            .toSet()
    }

    private fun isNumber(
        address: String?,
        number: String,
    ): Boolean = address != null && SmsNumbers.matches(address, number)

    // Unread SMS and MMS per conversation, for the conversations of one page
    private suspend fun unreadCounts(threadIds: List<Long>): Map<Long, Int> {
        if (threadIds.isEmpty()) return emptyMap()
        val selection = "${Sms.READ} = 0 AND ${Sms.THREAD_ID} IN (${threadIds.joinToString(",")})"
        val sms = provider.rows(SmsQuery(SmsTable.SMS, listOf(Sms.THREAD_ID), selection), 0, SMS_SCAN_LIMIT)
        val mmsSelection = "${Mms.READ} = 0 AND ${Mms.THREAD_ID} IN (${threadIds.joinToString(",")})"
        val mms = provider.rows(SmsQuery(SmsTable.MMS, listOf(Mms.THREAD_ID), mmsSelection), 0, SMS_SCAN_LIMIT)
        return (sms + mms).mapNotNull { it.long(Sms.THREAD_ID) }.groupingBy { it }.eachCount()
    }

    private suspend fun canonicalAddresses(ids: Set<Long>): Map<Long, String> {
        if (ids.isEmpty()) return emptyMap()
        val query =
            SmsQuery(
                SmsTable.CANONICAL_ADDRESSES,
                listOf(ID, CanonicalAddressesColumns.ADDRESS),
                "$ID IN (${ids.joinToString(",")})",
            )
        return provider
            .rows(query, 0, SMS_SCAN_LIMIT)
            .mapNotNull { row ->
                val id = row.long(ID)
                val address = row.string(CanonicalAddressesColumns.ADDRESS)
                if (id != null && !address.isNullOrBlank()) id to address else null
            }.toMap()
    }

    private fun recipientIdsOf(row: SmsRow): List<Long> =
        row
            .string(Threads.RECIPIENT_IDS)
            .orEmpty()
            .split(' ')
            .mapNotNull { it.toLongOrNull() }

    private fun smsOf(row: SmsRow): SmsMessage =
        SmsMessage(
            smsId = row.long(ID) ?: 0L,
            threadId = row.long(Sms.THREAD_ID) ?: 0L,
            boxCode = row.long(Sms.TYPE)?.toInt() ?: 0,
            number = row.string(Sms.ADDRESS)?.takeIf { it.isNotBlank() },
            dateMillis = row.long(Sms.DATE) ?: 0L,
            dateSentMillis = row.long(Sms.DATE_SENT)?.takeIf { it > 0 },
            read = row.flag(Sms.READ),
            status = row.long(Sms.STATUS)?.toInt(),
            subscriptionId = row.long(Sms.SUBSCRIPTION_ID)?.toInt()?.takeIf { it >= 0 },
            body = row.string(Sms.BODY),
        )
}
