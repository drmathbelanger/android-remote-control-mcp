package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** [SharedStorageAccess] read from [Environment] and [StorageManager]. */
class SharedStorageAccessImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : SharedStorageAccess {
        override val packageName: String
            get() = context.packageName

        override fun isAllFilesAccessGranted(): Boolean = Environment.isExternalStorageManager()

        override fun volumes(): List<SharedStorageVolume> =
            context
                .getSystemService(StorageManager::class.java)
                ?.storageVolumes
                .orEmpty()
                .mapNotNull { toSharedVolume(it) }

        private fun toSharedVolume(volume: StorageVolume): SharedStorageVolume? {
            val state = volume.state
            val directory = volume.directory
            val mounted = state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY
            return if (directory == null || !mounted) {
                null
            } else {
                SharedStorageVolume(
                    path = directory.absolutePath,
                    description = volume.getDescription(context),
                    primary = volume.isPrimary,
                    removable = volume.isRemovable,
                    readOnly = state == Environment.MEDIA_MOUNTED_READ_ONLY,
                )
            }
        }
    }
