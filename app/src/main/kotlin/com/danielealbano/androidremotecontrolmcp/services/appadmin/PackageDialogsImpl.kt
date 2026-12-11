package com.danielealbano.androidremotecontrolmcp.services.appadmin

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.pm.PackageInstaller
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

private const val SESSION_ENTRY = "base.apk"
private const val STATUS_ACTION = ".PACKAGE_DIALOG_STATUS"

/**
 * [PackageDialogs] over [PackageInstaller]. The status of each request comes back to a receiver registered for that
 * request only (not exported); when Android needs the user's confirmation, its confirmation screen is started.
 */
class PackageDialogsImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : PackageDialogs {
        private val installer: PackageInstaller get() = context.packageManager.packageInstaller

        override fun canRequestInstalls(): Boolean = context.packageManager.canRequestPackageInstalls()

        override suspend fun install(
            apk: File,
            timeoutMs: Long,
        ): DialogOutcome =
            guard {
                val sessionId = withContext(ioDispatcher) { writeSession(apk) }
                var answered = false
                try {
                    val outcome = awaitStatus(timeoutMs) { installer.openSession(sessionId).use { s -> s.commit(it) } }
                    answered = outcome != DialogOutcome.NotAnswered
                    outcome
                } finally {
                    if (!answered) abandon(sessionId)
                }
            }

        override suspend fun uninstall(
            packageName: String,
            timeoutMs: Long,
        ): DialogOutcome = guard { awaitStatus(timeoutMs) { installer.uninstall(packageName, it) } }

        private fun writeSession(apk: File): Int {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setSize(apk.length())
            val sessionId = installer.createSession(params)
            var written = false
            try {
                installer.openSession(sessionId).use { session ->
                    session.openWrite(SESSION_ENTRY, 0, apk.length()).use { output ->
                        apk.inputStream().use { it.copyTo(output) }
                        session.fsync(output)
                    }
                }
                written = true
            } finally {
                if (!written) abandon(sessionId)
            }
            return sessionId
        }

        private fun abandon(sessionId: Int) {
            // A session Android already closed cannot be abandoned: nothing is left to clean then
            runCatching { installer.abandonSession(sessionId) }
        }

        private suspend fun awaitStatus(
            timeoutMs: Long,
            start: (IntentSender) -> Unit,
        ): DialogOutcome {
            val action = "${context.packageName}$STATUS_ACTION.${UUID.randomUUID()}"
            val outcome = CompletableDeferred<DialogOutcome>()
            val receiver = StatusReceiver(outcome)
            context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
            try {
                val intent = Intent(action).setPackage(context.packageName)
                val flags = PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                start(PendingIntent.getBroadcast(context, 0, intent, flags).intentSender)
                return withTimeoutOrNull(timeoutMs) { outcome.await() } ?: DialogOutcome.NotAnswered
            } finally {
                context.unregisterReceiver(receiver)
            }
        }

        private inline fun <T> guard(block: () -> T): T =
            try {
                block()
            } catch (e: IOException) {
                throw McpToolException.ActionFailed("Android's package installer failed: ${e.message}", e)
            } catch (e: SecurityException) {
                throw McpToolException.PermissionDenied("Android refused the package installer: ${e.message}", e)
            }

        /** Completes [outcome] with the final status, starting Android's confirmation screen when it asks for one. */
        private class StatusReceiver(
            private val outcome: CompletableDeferred<DialogOutcome>,
        ) : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> confirm(context, intent, status)
                    PackageInstaller.STATUS_SUCCESS -> outcome.complete(DialogOutcome.Succeeded)
                    else -> outcome.complete(failure(status, intent))
                }
            }

            private fun confirm(
                context: Context,
                intent: Intent,
                status: Int,
            ) {
                val confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                if (confirmation == null) {
                    outcome.complete(DialogOutcome.Failed(status, "Android sent no confirmation screen"))
                    return
                }
                try {
                    context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: ActivityNotFoundException) {
                    outcome.complete(DialogOutcome.Failed(status, "The confirmation screen cannot open: ${e.message}"))
                }
            }

            private fun failure(
                status: Int,
                intent: Intent,
            ): DialogOutcome =
                DialogOutcome.Failed(
                    status,
                    intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
                )
        }
    }
