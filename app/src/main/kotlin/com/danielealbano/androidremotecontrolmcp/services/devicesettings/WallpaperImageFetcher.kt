package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.content.Context
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.storage.DownloadHttpClient
import com.danielealbano.androidremotecontrolmcp.services.storage.DownloadResponse
import com.danielealbano.androidremotecontrolmcp.services.storage.parseAndValidateDownloadUrl
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URL
import javax.inject.Inject

/** An image downloaded to a temporary [file] of [sizeBytes] bytes, which its user deletes once done. */
data class DownloadedImage(
    val file: File,
    val sizeBytes: Long,
)

/**
 * Downloads a wallpaper image as `download_from_url` downloads a file: the same URL checks and [DownloadHttpClient]
 * (HTTP allowed or not, unverified certificates, local network block, timeout), and the configured file size limit,
 * into a temporary file of [tempDirectory] that is deleted on any failure or cancellation.
 */
class WallpaperImageFetcher internal constructor(
    private val settingsRepository: SettingsRepository,
    private val downloadHttpClient: DownloadHttpClient,
    private val tempDirectory: () -> File,
    private val ioDispatcher: CoroutineDispatcher,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        settingsRepository: SettingsRepository,
        downloadHttpClient: DownloadHttpClient,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ) : this(settingsRepository, downloadHttpClient, { context.cacheDir }, ioDispatcher)

    /** Downloads [url] to a temporary file; throws ActionFailed for a refused URL or a failed download. */
    suspend fun download(url: String): DownloadedImage {
        val config = settingsRepository.getServerConfig()
        val parsedUrl = parseAndValidateDownloadUrl(url, config)
        val file = withContext(ioDispatcher) { File.createTempFile(TEMP_PREFIX, TEMP_SUFFIX, tempDirectory()) }
        var downloaded = false
        try {
            val size = transfer(parsedUrl, config, file)
            downloaded = true
            return DownloadedImage(file, size)
        } finally {
            if (!downloaded) file.delete()
        }
    }

    private suspend fun transfer(
        url: URL,
        config: ServerConfig,
        file: File,
    ): Long =
        try {
            downloadHttpClient.download(url, config) { response ->
                checkResponse(response, config.fileSizeLimitMb)
                copyLimited(response.body, file, config.fileSizeLimitMb)
            }
        } catch (e: IOException) {
            throw McpToolException.ActionFailed("Download failed: ${e.message ?: "unknown error"}", e)
        }

    private fun checkResponse(
        response: DownloadResponse,
        limitMb: Int,
    ) {
        if (response.code !in HTTP_SUCCESS_RANGE) {
            throw McpToolException.ActionFailed("Download failed with HTTP status ${response.code}")
        }
        val length = response.contentLength
        if (length > limitMb * BYTES_PER_MB) {
            throw McpToolException.ActionFailed(
                "The server reports $length bytes, more than the configured file size limit of $limitMb MB",
            )
        }
    }

    private suspend fun copyLimited(
        input: InputStream,
        file: File,
        limitMb: Int,
    ): Long {
        val limitBytes = limitMb * BYTES_PER_MB
        var total = 0L
        FileOutputStream(file).use { output ->
            val buffer = ByteArray(BUFFER_SIZE)
            var read = input.read(buffer)
            while (read >= 0) {
                currentCoroutineContext().ensureActive()
                total += read
                if (total > limitBytes) {
                    throw McpToolException.ActionFailed(
                        "The download exceeds the configured file size limit of $limitMb MB",
                    )
                }
                output.write(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        return total
    }

    private companion object {
        const val TEMP_PREFIX = "wallpaper-"
        const val TEMP_SUFFIX = ".download"
        const val BYTES_PER_MB = 1024L * 1024L
        const val BUFFER_SIZE = 8192
        val HTTP_SUCCESS_RANGE = 200..299
    }
}
