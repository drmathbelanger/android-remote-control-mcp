package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.provider.MediaStore
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * [RingtoneSettings] on Android's `RingtoneManager`. Titles are read from the media provider, never through a
 * `Ringtone` object, which would prepare a media player. Every call runs on [ioDispatcher].
 */
class RingtoneSettingsImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val platform: SettingsPlatform,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : RingtoneSettings {
        override suspend fun list(type: RingtoneType): List<RingtoneInfo> =
            withContext(ioDispatcher) {
                val manager = RingtoneManager(context).apply { setType(type.androidType) }
                manager.cursor.use { cursor ->
                    val sounds = mutableListOf<RingtoneInfo>()
                    while (cursor.moveToNext()) {
                        val title = cursor.getString(RingtoneManager.TITLE_COLUMN_INDEX)
                        manager.getRingtoneUri(cursor.position)?.let { sounds += RingtoneInfo(it.toString(), title) }
                    }
                    sounds
                }
            }

        override suspend fun getDefault(type: RingtoneType): RingtoneInfo? =
            withContext(ioDispatcher) {
                RingtoneManager.getActualDefaultRingtoneUri(context, type.androidType)?.let { infoOf(it) }
            }

        override suspend fun setDefault(
            type: RingtoneType,
            uri: String?,
        ): RingtoneInfo? =
            withContext(ioDispatcher) {
                if (!platform.canWriteSystemSettings()) {
                    throw McpToolException.PermissionDenied(platform.missingWriteAccess(SettingsNamespace.SYSTEM))
                }
                val requested = uri?.let { Uri.parse(it) }
                requested?.let { checkAudio(it) }
                RingtoneManager.setActualDefaultRingtoneUri(context, type.androidType, requested)
                val current = RingtoneManager.getActualDefaultRingtoneUri(context, type.androidType)
                if (!sameSound(requested, current)) {
                    throw McpToolException.ActionFailed(
                        "Android did not apply the new default ${type.wireName} sound; pick one from list_ringtones",
                    )
                }
                current?.let { infoOf(it) }
            }

        private fun infoOf(uri: Uri): RingtoneInfo = RingtoneInfo(uri.toString(), titleOf(uri))

        private fun titleOf(uri: Uri): String? = queryTitle(uri) ?: uri.getQueryParameter(TITLE_QUERY_PARAMETER)

        private fun queryTitle(uri: Uri): String? =
            try {
                val resolver = context.contentResolver
                val target = resolver.uncanonicalize(uri) ?: uri
                resolver.query(target, arrayOf(MediaStore.MediaColumns.TITLE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }

        private fun checkAudio(uri: Uri) {
            val mimeType =
                try {
                    context.contentResolver.getType(uri)
                } catch (e: SecurityException) {
                    throw McpToolException.PermissionDenied("This app cannot read '$uri': ${e.message}", e)
                }
            val audio = mimeType != null && (mimeType.startsWith(AUDIO_MIME_PREFIX) || mimeType == OGG_MIME_TYPE)
            if (!audio) {
                throw McpToolException.ActionFailed(
                    "'$uri' is not an audio file this app can read (type: ${mimeType ?: "unknown"}); pick one from " +
                        "list_ringtones",
                )
            }
        }

        /** True when [current] is [requested], the user id Android may add to the authority aside. */
        private fun sameSound(
            requested: Uri?,
            current: Uri?,
        ): Boolean {
            if (requested == null || current == null) return requested == current
            return requested.scheme == current.scheme &&
                requested.authority?.substringAfter('@') == current.authority?.substringAfter('@') &&
                requested.path == current.path
        }

        private companion object {
            const val TITLE_QUERY_PARAMETER = "title"
            const val AUDIO_MIME_PREFIX = "audio/"
            const val OGG_MIME_TYPE = "application/ogg"
        }
    }
