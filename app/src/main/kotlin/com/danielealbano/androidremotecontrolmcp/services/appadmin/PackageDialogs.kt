package com.danielealbano.androidremotecontrolmcp.services.appadmin

import java.io.File

/** How an install or uninstall that Android asked the user to confirm ended. */
sealed interface DialogOutcome {
    /** Android installed or uninstalled the package. */
    data object Succeeded : DialogOutcome

    /** Android refused or failed, with its `PackageInstaller` status and message. */
    data class Failed(
        val status: Int,
        val message: String?,
    ) : DialogOutcome

    /** Nobody answered Android's confirmation in time; the request was abandoned. */
    data object NotAnswered : DialogOutcome
}

/**
 * Installs and uninstalls through `PackageInstaller` without elevation: Android shows its own confirmation on the
 * screen and someone must accept it on the phone.
 */
interface PackageDialogs {
    /** Whether the user allowed this app to install apps ("Install unknown apps"). */
    fun canRequestInstalls(): Boolean

    /** Installs or updates from [apk], waiting at most [timeoutMs] for the confirmation and the install. */
    suspend fun install(
        apk: File,
        timeoutMs: Long,
    ): DialogOutcome

    /** Uninstalls [packageName], waiting at most [timeoutMs] for the confirmation and the uninstall. */
    suspend fun uninstall(
        packageName: String,
        timeoutMs: Long,
    ): DialogOutcome
}
