package com.danielealbano.androidremotecontrolmcp.services.appadmin

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.pm.PackageInfoCompat
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellScratchDirectory
import com.danielealbano.androidremotecontrolmcp.services.storage.DownloadHttpClient
import com.danielealbano.androidremotecontrolmcp.services.storage.DownloadResponse
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import com.danielealbano.androidremotecontrolmcp.services.storage.parseAndValidateDownloadUrl
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

private const val BYTES_PER_MB = 1024L * 1024L
private const val BUFFER_BYTES = 64 * 1024
private const val PRIVATE_STAGING_DIR = "apk-staging"
private val HTTP_SUCCESS = 200..299

/**
 * Stages APKs in the shell scratch folder when the device has one (so an elevated `pm install` can read them), else
 * in the app's private cache (enough for the Android install confirmation).
 */
class ApkStagerImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val scratchDirectory: ShellScratchDirectory,
        private val downloadHttpClient: DownloadHttpClient,
        private val fileOperationProvider: FileOperationProvider,
        private val settingsRepository: SettingsRepository,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : ApkStager {
        override suspend fun stageFromUrl(url: String): StagedApk {
            val config = settingsRepository.getServerConfig()
            val parsed = parseAndValidateDownloadUrl(url, config)
            val limitBytes = config.fileSizeLimitMb * BYTES_PER_MB
            return stage { target ->
                try {
                    downloadHttpClient.download(parsed, config) { response -> save(response, target, limitBytes) }
                } catch (e: IOException) {
                    throw McpToolException.ActionFailed("The APK could not be downloaded: ${e.message}", e)
                }
            }
        }

        override suspend fun stageFromLocation(
            locationId: String,
            path: String,
        ): StagedApk {
            val limitBytes = settingsRepository.getServerConfig().fileSizeLimitMb * BYTES_PER_MB
            val file = fileOperationProvider.readFileBytes(locationId, path, limitBytes)
            return stage { target -> withContext(ioDispatcher) { target.writeBytes(file.bytes) } }
        }

        override fun discard(apk: StagedApk) {
            apk.file.delete()
        }

        /** Runs [write] on a new staging file and reads it as an APK; the file is deleted unless this succeeds. */
        private suspend fun stage(write: suspend (File) -> Unit): StagedApk {
            val (target, shellReadable) = withContext(ioDispatcher) { newStagingFile() }
            var staged = false
            try {
                write(target)
                val apk = withContext(ioDispatcher) { readApk(target, shellReadable) }
                staged = true
                return apk
            } finally {
                // Not suspending: a cancelled staging still deletes its file
                if (!staged) target.delete()
            }
        }

        private fun newStagingFile(): Pair<File, Boolean> {
            val scratch = scratchDirectory.path()
            val directory = scratch ?: File(context.cacheDir, PRIVATE_STAGING_DIR)
            directory.mkdirs()
            return File(directory, "arc-install-${UUID.randomUUID()}.apk") to (scratch != null)
        }

        private suspend fun save(
            response: DownloadResponse,
            target: File,
            limitBytes: Long,
        ) {
            if (response.code !in HTTP_SUCCESS) {
                throw McpToolException.ActionFailed("The APK download failed with HTTP status ${response.code}")
            }
            copyLimited(response, target, limitBytes)
        }

        private suspend fun copyLimited(
            response: DownloadResponse,
            target: File,
            limitBytes: Long,
        ) {
            if (response.contentLength > limitBytes) throw tooLarge(limitBytes)
            target.outputStream().use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                var total = 0L
                var read = response.body.read(buffer)
                while (read != -1) {
                    currentCoroutineContext().ensureActive()
                    total += read
                    if (total > limitBytes) throw tooLarge(limitBytes)
                    output.write(buffer, 0, read)
                    read = response.body.read(buffer)
                }
            }
        }

        private fun tooLarge(limitBytes: Long): McpToolException =
            McpToolException.ActionFailed(
                "The APK exceeds the file size limit of ${limitBytes / BYTES_PER_MB} MB set in the app's settings",
            )

        private fun readApk(
            file: File,
            shellReadable: Boolean,
        ): StagedApk {
            val info =
                context.packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
                    ?: throw McpToolException.ActionFailed("The file is not a valid APK (Android cannot parse it)")
            return StagedApk(
                file = file,
                sizeBytes = file.length(),
                shellReadable = shellReadable,
                packageName = info.packageName,
                versionName = info.versionName,
                versionCode = PackageInfoCompat.getLongVersionCode(info),
            )
        }
    }
