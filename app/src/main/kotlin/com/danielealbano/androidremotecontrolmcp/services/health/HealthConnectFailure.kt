package com.danielealbano.androidremotecontrolmcp.services.health

/** Why a Health Connect call failed. It never carries Health Connect's own message, which may hold health data. */
sealed class HealthConnectFailure(
    message: String,
) : Exception(message) {
    /** Android 13 or older, or no Health Connect service. */
    class NotAvailable : HealthConnectFailure("Health Connect is not available")

    /** Health Connect refused this app (a read permission missing or revoked). */
    class PermissionDenied : HealthConnectFailure("Health Connect refused the read")

    /** Health Connect's rate limit was reached. */
    class RateLimited : HealthConnectFailure("Health Connect rate limit reached")

    /** This phone's Health Connect lacks what the call needs (a newer SDK extension). */
    class Unsupported : HealthConnectFailure("Health Connect version too old for this call")

    /** Android refused to open every Health Connect screen to this app. */
    class ScreenRefused : HealthConnectFailure("Android refused to open Health Connect's screens")

    /** Health Connect did not answer in time. */
    class TimedOut : HealthConnectFailure("Health Connect did not answer")

    /** Any other Health Connect error, by its `HealthConnectException` error code. */
    class Failed(
        val code: Int,
    ) : HealthConnectFailure("Health Connect failed with error code $code")
}
