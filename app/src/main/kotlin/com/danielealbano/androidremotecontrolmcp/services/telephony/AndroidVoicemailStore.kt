package com.danielealbano.androidremotecontrolmcp.services.telephony

import android.Manifest
import android.app.role.RoleManager
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.VoicemailContract.Voicemails
import android.telephony.TelephonyManager
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.contacts.flag
import com.danielealbano.androidremotecontrolmcp.services.contacts.long
import com.danielealbano.androidremotecontrolmcp.services.contacts.readRows
import com.danielealbano.androidremotecontrolmcp.services.contacts.string
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject

private val PROJECTION =
    arrayOf(
        Voicemails._ID,
        Voicemails.NUMBER,
        Voicemails.DATE,
        Voicemails.DURATION,
        Voicemails.IS_READ,
        Voicemails.TRANSCRIPTION,
        Voicemails.HAS_CONTENT,
        Voicemails.MIME_TYPE,
    )
private const val NOT_DELETED = "${Voicemails.DELETED} = 0"
private const val NEWEST_FIRST = "${Voicemails.DATE} DESC, ${Voicemails._ID} DESC"
private const val DEFAULT_MIME_TYPE = "application/octet-stream"
private const val MAX_AUDIO_BYTES = 64L * 1024 * 1024
private const val BUFFER_BYTES = 8 * 1024

/** Android lets only the default phone app and carrier apps read and delete the voicemails. */
internal const val VOICEMAIL_DENIED_MESSAGE =
    "Android lets only the default phone app and carrier apps read or delete the voicemails, and this app is " +
        "neither. Listen to voicemails in the phone app instead."

/** [VoicemailStore] over the voicemail provider; the paging is done on the cursor's rows. */
class AndroidVoicemailStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
        private val fileOperationProvider: FileOperationProvider,
    ) : VoicemailStore {
        private val resolver: ContentResolver get() = context.contentResolver

        override suspend fun list(
            limit: Int,
            offset: Int,
        ): List<VoicemailRow> = guarded { rows(Voicemails.CONTENT_URI).drop(offset).take(limit) }

        override suspend fun get(voicemailId: Long): VoicemailRow? =
            guarded {
                rows(uriOf(voicemailId)).firstOrNull()
            }

        override suspend fun saveAudio(
            voicemailId: Long,
            locationId: String,
            path: String,
        ): Long {
            val row = get(voicemailId) ?: throw McpToolException.ActionFailed("voicemail_id not found")
            if (!row.hasAudio) throw McpToolException.ActionFailed("This voicemail has no audio")
            val target = fileOperationProvider.createFileUri(locationId, path, row.mimeType ?: DEFAULT_MIME_TYPE)
            return guarded { copyAudio(resolver, uriOf(voicemailId), target) }
        }

        override suspend fun delete(voicemailId: Long): Int =
            guarded {
                resolver.delete(uriOf(voicemailId), null, null)
            }

        override suspend fun voicemailNumber(subscriptionId: Int): VoicemailNumber =
            withContext(ioDispatcher) {
                try {
                    val manager =
                        context.getSystemService(TelephonyManager::class.java).createForSubscriptionId(subscriptionId)
                    VoicemailNumber(
                        number = manager.voiceMailNumber?.ifEmpty { null },
                        alphaTag = manager.voiceMailAlphaTag?.ifEmpty { null },
                    )
                } catch (e: SecurityException) {
                    val permission = Manifest.permission.READ_PHONE_STATE
                    throw TelephonyAccess.missingPermission(context.packageName, permission, e)
                }
            }

        private fun rows(uri: Uri): List<VoicemailRow> {
            val rows = resolver.query(uri, PROJECTION, NOT_DELETED, null, NEWEST_FIRST)?.use(::readRows)
            return rows.orEmpty().map { row ->
                VoicemailRow(
                    voicemailId = row.long(Voicemails._ID) ?: 0L,
                    number = row.string(Voicemails.NUMBER)?.ifBlank { null },
                    dateMillis = row.long(Voicemails.DATE) ?: 0L,
                    durationSeconds = row.long(Voicemails.DURATION) ?: 0L,
                    read = row.flag(Voicemails.IS_READ),
                    transcription = row.string(Voicemails.TRANSCRIPTION)?.ifBlank { null },
                    hasAudio = row.flag(Voicemails.HAS_CONTENT),
                    mimeType = row.string(Voicemails.MIME_TYPE)?.ifBlank { null },
                )
            }
        }

        private suspend fun <T> guarded(block: () -> T): T =
            withContext(ioDispatcher) {
                if (!hasAccess()) throw McpToolException.PermissionDenied(VOICEMAIL_DENIED_MESSAGE)
                try {
                    block()
                } catch (e: SecurityException) {
                    throw McpToolException.PermissionDenied(VOICEMAIL_DENIED_MESSAGE, e)
                }
            }

        private fun hasAccess(): Boolean =
            context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_DIALER) ||
                context.getSystemService(TelephonyManager::class.java).hasCarrierPrivileges()

        private fun uriOf(voicemailId: Long): Uri = ContentUris.withAppendedId(Voicemails.CONTENT_URI, voicemailId)
    }

private const val AUDIO_UNREADABLE = "Android did not open the voicemail audio"
private const val TARGET_UNWRITABLE = "The destination file could not be opened for writing"

/** Copies the voicemail audio [source] into [target]; an I/O failure is ActionFailed. */
private fun copyAudio(
    resolver: ContentResolver,
    source: Uri,
    target: Uri,
): Long =
    try {
        copyStreams(resolver, source, target)
    } catch (e: IOException) {
        throw McpToolException.ActionFailed("The voicemail audio could not be copied", e)
    }

private fun copyStreams(
    resolver: ContentResolver,
    source: Uri,
    target: Uri,
): Long {
    val input = resolver.openInputStream(source) ?: throw McpToolException.ActionFailed(AUDIO_UNREADABLE)
    return input.use { from ->
        val output = resolver.openOutputStream(target, "w") ?: throw McpToolException.ActionFailed(TARGET_UNWRITABLE)
        output.use { to -> copyCapped(from, to) }
    }
}

/** Copies [from] into [to], refusing audio larger than 64 MiB; the bytes copied. */
private fun copyCapped(
    from: InputStream,
    to: OutputStream,
): Long {
    val buffer = ByteArray(BUFFER_BYTES)
    var total = 0L
    var read = from.read(buffer)
    while (read >= 0) {
        total += read
        if (total > MAX_AUDIO_BYTES) throw McpToolException.ActionFailed("The voicemail audio is larger than 64 MiB")
        to.write(buffer, 0, read)
        read = from.read(buffer)
    }
    return total
}
