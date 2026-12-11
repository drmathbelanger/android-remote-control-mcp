package com.danielealbano.androidremotecontrolmcp.services.sms

import android.database.sqlite.SQLiteException
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Why an SMS service call failed. The caught exception is kept as [cause] for the app only: the tools build their
 * errors from the kind alone and never show the cause, whose message can hold a number or a text.
 */
sealed class SmsError(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** [permission] (its short name, such as `READ_SMS`) is not granted to [packageName]. */
    class PermissionDenied(
        val permission: String,
        val packageName: String,
    ) : SmsError("permission denied")

    /** No message has that id. */
    class NotFound : SmsError("not found")

    /** Only the default SMS app ([defaultPackage], null when none) can change the provider. */
    class NotDefaultSmsApp(
        val defaultPackage: String?,
    ) : SmsError("not the default SMS app")

    /** No active SIM has that `account_id`. */
    class SimNotFound : SmsError("sim not found")

    /** No active SIM. */
    class NoSim : SmsError("no sim")

    /** Several SIMs are active and none is the default for SMS. */
    class SimChoiceNeeded : SmsError("sim choice needed")

    /** The MMS is [sizeBytes] long, over the carrier's [limitBytes]. */
    class TooLarge(
        val sizeBytes: Int,
        val limitBytes: Int,
    ) : SmsError("too large")

    /** The SMS provider refused or failed a read. */
    class Unreadable(
        cause: Throwable?,
    ) : SmsError("unreadable", cause)

    /** Android refused the action. */
    class Refused(
        cause: Throwable?,
    ) : SmsError("refused", cause)
}

/** Fails the current SMS call with [error]: every check of the SMS logic goes through here. */
internal fun smsFailure(error: SmsError): Nothing = throw error

/** Reads the provider: an Android refusal is [SmsError.Unreadable]. */
internal suspend fun <T> smsRead(block: suspend () -> T): Result<T> = mapped(SmsError::Unreadable, block)

/** Runs an action: an Android refusal is [SmsError.Refused]. */
internal suspend fun <T> smsAction(block: suspend () -> T): Result<T> = mapped(SmsError::Refused, block)

private suspend fun <T> mapped(
    refused: (Throwable) -> SmsError,
    block: suspend () -> T,
): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: SmsError) {
        Result.failure(e)
    } catch (e: SecurityException) {
        Result.failure(refused(e))
    } catch (e: SQLiteException) {
        Result.failure(refused(e))
    } catch (e: IOException) {
        Result.failure(refused(e))
    } catch (e: IllegalArgumentException) {
        Result.failure(refused(e))
    } catch (e: IllegalStateException) {
        Result.failure(refused(e))
    } catch (e: UnsupportedOperationException) {
        Result.failure(refused(e))
    }
