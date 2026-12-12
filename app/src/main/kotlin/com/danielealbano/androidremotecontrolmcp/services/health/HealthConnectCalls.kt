package com.danielealbano.androidremotecontrolmcp.services.health

import android.health.connect.HealthConnectException
import android.os.Build
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** The longest one Health Connect call may take before the tool gives up. */
internal const val HEALTH_CONNECT_TIMEOUT_MS = 30_000L

// The callbacks run on the binder thread that delivers them: they only resume the coroutine
private val DIRECT_EXECUTOR = Executor { it.run() }

/** One `HealthConnectManager` call: it gets the executor and the receiver to pass to the manager's method. */
internal typealias HealthConnectCall<T> = (Executor, OutcomeReceiver<T, HealthConnectException>) -> Unit

/**
 * Runs one asynchronous Health Connect call as a suspending one: [call] gets the executor and the receiver to pass to
 * the `HealthConnectManager` method. Throws [HealthConnectFailure]: [HealthConnectFailure.TimedOut] past
 * [HEALTH_CONNECT_TIMEOUT_MS], or the failure of the error Health Connect reported.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal suspend fun <T : Any> awaitHealthConnect(call: HealthConnectCall<T>): T =
    withTimeoutOrNull(HEALTH_CONNECT_TIMEOUT_MS) {
        suspendCancellableCoroutine { continuation ->
            val receiver =
                object : OutcomeReceiver<T, HealthConnectException> {
                    override fun onResult(result: T) {
                        continuation.resume(result)
                    }

                    override fun onError(error: HealthConnectException) {
                        continuation.resumeWithException(failureOf(error))
                    }
                }
            try {
                call(DIRECT_EXECUTOR, receiver)
            } catch (_: SecurityException) {
                // Health Connect's message is dropped on purpose: it can name the data that was refused
                continuation.resumeWithException(HealthConnectFailure.PermissionDenied())
            } catch (_: IllegalArgumentException) {
                val failure = HealthConnectFailure.Failed(HealthConnectException.ERROR_INVALID_ARGUMENT)
                continuation.resumeWithException(failure)
            }
        }
    } ?: throw HealthConnectFailure.TimedOut()

/** The failure of a Health Connect error, by its code only. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal fun failureOf(error: HealthConnectException): HealthConnectFailure =
    when (error.errorCode) {
        HealthConnectException.ERROR_SECURITY -> HealthConnectFailure.PermissionDenied()
        HealthConnectException.ERROR_RATE_LIMIT_EXCEEDED -> HealthConnectFailure.RateLimited()
        else -> HealthConnectFailure.Failed(error.errorCode)
    }
