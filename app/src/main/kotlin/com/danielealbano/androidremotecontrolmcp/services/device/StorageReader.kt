package com.danielealbano.androidremotecontrolmcp.services.device

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.util.Log
import java.io.File
import java.io.IOException

private const val TAG = "MCP:StorageReader"

/** Lists the storage volumes with their size and free space, measured without any permission. */
internal class StorageReader(
    private val context: Context,
) {
    fun read(): List<StorageVolumeStatus> {
        val storageManager = context.getSystemService(StorageManager::class.java) ?: return emptyList()
        return storageManager.storageVolumes
            .map { volumeStatus(it, storageManager) }
            .sortedByDescending { it.primary }
    }

    private fun volumeStatus(
        volume: StorageVolume,
        storageManager: StorageManager,
    ): StorageVolumeStatus {
        val state = volume.state
        val mounted = state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY
        val size = if (mounted) sizeOf(volume) else null
        return StorageVolumeStatus(
            description = volume.getDescription(context),
            uuid = volume.uuid,
            path = volume.directory?.path,
            state = state,
            primary = volume.isPrimary,
            removable = volume.isRemovable,
            emulated = volume.isEmulated,
            totalBytes = size?.first,
            freeBytes = size?.second,
            allocatableBytes = if (mounted && volume.isPrimary) allocatable(storageManager) else null,
        )
    }

    // A volume Android tracks by UUID (internal, adopted) is measured by StorageStatsManager, the others by statfs
    private fun sizeOf(volume: StorageVolume): Pair<Long, Long>? {
        val uuid = volume.storageUuid
        val stats = context.getSystemService(StorageStatsManager::class.java)
        return if (uuid != null && stats != null) {
            try {
                stats.getTotalBytes(uuid) to stats.getFreeBytes(uuid)
            } catch (e: IOException) {
                Log.w(TAG, "Storage volume not measured by StorageStatsManager", e)
                null
            }
        } else {
            volume.directory?.let { statFsSize(it) }
        }
    }

    private fun statFsSize(directory: File): Pair<Long, Long>? =
        try {
            StatFs(directory.path).let { it.totalBytes to it.availableBytes }
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Storage volume not measured by statfs", e)
            null
        }

    private fun allocatable(storageManager: StorageManager): Long? =
        try {
            storageManager.getAllocatableBytes(StorageManager.UUID_DEFAULT)
        } catch (e: IOException) {
            Log.w(TAG, "Allocatable bytes not read", e)
            null
        }
}
