package com.danielealbano.androidremotecontrolmcp.services.appadmin

import java.io.File

/**
 * An APK written to a staging file by [ApkStager], with what its manifest says.
 *
 * @property file the staging file; [ApkStager.discard] deletes it
 * @property sizeBytes its size
 * @property shellReadable true when the file is in the shell scratch folder, which elevated commands can read
 * @property packageName, versionName, versionCode read from the APK
 */
data class StagedApk(
    val file: File,
    val sizeBytes: Long,
    val shellReadable: Boolean,
    val packageName: String,
    val versionName: String?,
    val versionCode: Long,
)

/** Writes an APK to a staging file, from a URL or from an authorized storage location, and deletes it afterwards. */
interface ApkStager {
    /**
     * Downloads [url] with the download settings of `download_from_url` (HTTP and local network switches, timeout,
     * file size limit).
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed the download failed, is too
     *   large, or is not an APK
     */
    suspend fun stageFromUrl(url: String): StagedApk

    /**
     * Copies the file [path] of the authorized storage location [locationId], within the file size limit.
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException the file cannot be read, is too large,
     *   or is not an APK
     */
    suspend fun stageFromLocation(
        locationId: String,
        path: String,
    ): StagedApk

    /** Deletes the staging file of [apk]; deleting it twice is harmless. Never suspends, so it runs once cancelled. */
    fun discard(apk: StagedApk)
}
