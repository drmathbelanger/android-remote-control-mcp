package com.danielealbano.androidremotecontrolmcp.services.accounts

/** An account of the phone: its type (the authenticator's, such as `com.google`) and its name. */
data class DeviceAccount(
    val type: String,
    val name: String,
)

/** The accounts Android lets this app see. */
interface DeviceAccountsReader {
    /**
     * The accounts `AccountManager.getAccounts()` returns to this app: since Android 8 only those whose authenticator
     * makes them visible to it, never every account of the phone.
     */
    suspend fun visibleAccounts(): List<DeviceAccount>
}
