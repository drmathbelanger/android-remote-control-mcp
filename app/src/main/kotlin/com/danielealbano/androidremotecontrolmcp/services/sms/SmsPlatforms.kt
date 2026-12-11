package com.danielealbano.androidremotecontrolmcp.services.sms

import android.net.Uri

/** A provider row: column name to value (`Long`, `Double`, `String` or null). */
typealias SmsRow = Map<String, Any?>

/** The provider tables the SMS logic reads; the platform owns their URIs. */
enum class SmsTable { SMS, MMS, THREADS, CANONICAL_ADDRESSES }

/**
 * One provider query. [selection] holds fixed conditions on numbers written as literals by the logic, plus `?` bound
 * to [args] for input text; [sortOrder] is a fixed column order.
 */
data class SmsQuery(
    val table: SmsTable,
    val projection: List<String>,
    val selection: String? = null,
    val args: List<String> = emptyList(),
    val sortOrder: String? = null,
)

/** The device facts the SMS logic depends on. */
interface SmsDevicePlatform {
    /** This app's package name, as `pm grant` needs it. */
    val packageName: String

    /** Whether the full permission name [permission] is granted. */
    fun isGranted(permission: String): Boolean

    /** The default SMS app's package, or null when none is set. */
    fun defaultSmsPackage(): String?

    /** Whether the SMS role exists on this device. */
    fun smsRoleAvailable(): Boolean

    /** The active SIMs, ordered by slot; needs `READ_PHONE_STATE`. */
    suspend fun sims(): List<SmsSim>

    /** The default SMS subscription id, or a negative value when none is set. */
    fun defaultSmsSubscriptionId(): Int
}

/** The seam over the SMS and MMS provider, on the IO dispatcher. */
interface SmsProviderPlatform {
    /** The rows of [query], skipping [offset] rows and returning [limit] at most. */
    suspend fun rows(
        query: SmsQuery,
        offset: Int,
        limit: Int,
    ): List<SmsRow>

    /** The parts of the MMS [mmsId] (`_id`, `ct`, `name`, `fn`, `cl`, `text`), in part order. */
    suspend fun mmsParts(mmsId: Long): List<SmsRow>

    /** The addresses of the MMS [mmsId] (`address`, `type`). */
    suspend fun mmsAddresses(mmsId: Long): List<SmsRow>

    /** Copies the data of the MMS part [partId] to [target] and returns the number of bytes copied. */
    suspend fun copyPart(
        partId: Long,
        target: Uri,
    ): Long

    /** Marks the row [id] of [table] read and seen; returns the rows changed. */
    suspend fun markRead(
        table: SmsTable,
        id: Long,
    ): Int

    /** Deletes the row [id] of [table]; returns the rows deleted. */
    suspend fun delete(
        table: SmsTable,
        id: Long,
    ): Int
}

/**
 * The seam over `SmsManager` and the incoming SMS broadcast. Every send registers a result receiver and returns the
 * handle that unregisters it (and removes the MMS file); [registerIncoming] does the same for incoming SMS.
 */
interface SmsRadioPlatform {
    /** [text] split into the parts the SIM [subscriptionId] sends. */
    fun divideMessage(
        subscriptionId: Int,
        text: String,
    ): List<String>

    /**
     * Sends [parts] to [destination] from [subscriptionId]; [onResult] gets each part's index and result code as
     * Android reports it, on the main thread.
     */
    fun sendText(
        subscriptionId: Int,
        destination: String,
        parts: List<String>,
        onResult: (partIndex: Int, resultCode: Int) -> Unit,
    ): AutoCloseable

    /** Sends the M-Send.req [pdu] from [subscriptionId]; [onResult] gets the result code. */
    fun sendMms(
        subscriptionId: Int,
        pdu: ByteArray,
        onResult: (resultCode: Int) -> Unit,
    ): AutoCloseable

    /** The carrier's MMS size limit in bytes for [subscriptionId]. */
    fun mmsMaxSize(subscriptionId: Int): Int

    /** Calls [onMessage] with every SMS that arrives until the handle is closed. */
    fun registerIncoming(onMessage: (IncomingSms) -> Unit): AutoCloseable
}
