package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject

/**
 * [WallpaperSetter] on Android's `WallpaperManager.setStream` (permission `SET_WALLPAPER`). The image is checked to
 * be one Android can decode before it replaces the wallpaper. Files are read through [FileOperationProvider], URLs
 * downloaded through [WallpaperImageFetcher]; the wallpaper calls run on [ioDispatcher].
 */
class WallpaperSetterImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val fileOperationProvider: FileOperationProvider,
        private val settingsRepository: SettingsRepository,
        private val imageFetcher: WallpaperImageFetcher,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : WallpaperSetter {
        override suspend fun setFromFile(
            locationId: String,
            path: String,
            target: WallpaperTarget,
        ): WallpaperImage {
            val limitBytes = settingsRepository.getServerConfig().fileSizeLimitMb * BYTES_PER_MB
            val file = fileOperationProvider.readFileBytes(locationId, path, limitBytes)
            return withContext(ioDispatcher) {
                apply(file.bytes.size.toLong(), target) { ByteArrayInputStream(file.bytes) }
            }
        }

        override suspend fun setFromUrl(
            url: String,
            target: WallpaperTarget,
        ): WallpaperImage {
            val image = imageFetcher.download(url)
            try {
                return withContext(ioDispatcher) { apply(image.sizeBytes, target) { FileInputStream(image.file) } }
            } finally {
                image.file.delete()
            }
        }

        private fun apply(
            sizeBytes: Long,
            target: WallpaperTarget,
            open: () -> InputStream,
        ): WallpaperImage {
            val manager = WallpaperManager.getInstance(context)
            checkAllowed(manager)
            val (width, height) = decodeSize(open)
            if (store(manager, open, target) == 0) {
                throw McpToolException.ActionFailed("Android reported that the wallpaper was not set")
            }
            return WallpaperImage(width, height, sizeBytes)
        }

        private fun checkAllowed(manager: WallpaperManager) {
            if (!manager.isWallpaperSupported) {
                throw McpToolException.ActionFailed("This device does not support wallpapers")
            }
            if (!manager.isSetWallpaperAllowed) {
                throw McpToolException.PermissionDenied(
                    "Changing the wallpaper is not allowed for this user: a device policy forbids it",
                )
            }
        }

        private fun decodeSize(open: () -> InputStream): Pair<Int, Int> {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open().use { BitmapFactory.decodeStream(it, null, options) }
            if (options.outWidth <= 0 || options.outHeight <= 0) {
                throw McpToolException.ActionFailed(
                    "The file is not an image Android can decode (use a JPEG, PNG, WebP, HEIF or another format " +
                        "Android reads)",
                )
            }
            return options.outWidth to options.outHeight
        }

        /** Replaces the wallpaper of [target]; returns the new wallpaper id, 0 when Android did not set it. */
        private fun store(
            manager: WallpaperManager,
            open: () -> InputStream,
            target: WallpaperTarget,
        ): Int =
            try {
                open().use { manager.setStream(it, null, true, target.flags) }
            } catch (e: IOException) {
                throw McpToolException.ActionFailed("Android could not set the wallpaper: ${e.message}", e)
            } catch (e: SecurityException) {
                throw McpToolException.PermissionDenied(
                    "Android refused to set the wallpaper (${e.message}): the app must declare " +
                        "android.permission.SET_WALLPAPER",
                    e,
                )
            }

        private companion object {
            const val BYTES_PER_MB = 1024L * 1024L
        }
    }
