package com.danielealbano.androidremotecontrolmcp.services.audio

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/** What a recording needs before it starts: the microphone permission, its file, and its service started. */
internal class RecordingLauncher(
    private val context: Context,
    private val fileOperationProvider: FileOperationProvider,
) {
    /** @throws McpToolException.PermissionDenied naming the adb command, when RECORD_AUDIO is not granted. */
    fun requireMicrophonePermission() {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) {
            throw McpToolException.PermissionDenied(
                "The microphone permission (RECORD_AUDIO) is not granted: grant it with " +
                    "'adb shell pm grant ${context.packageName} android.permission.RECORD_AUDIO'",
            )
        }
    }

    /**
     * Creates (or reuses) the recording file in its storage location and opens it for writing, truncated so that an
     * older, longer file leaves no tail (plain write mode where the provider refuses truncation).
     */
    suspend fun openFile(request: RecordingRequest): ParcelFileDescriptor {
        val uri = fileOperationProvider.createFileUri(request.locationId, request.path, request.format.mimeType)
        val resolver = context.contentResolver
        return withContext(Dispatchers.IO) {
            try {
                val truncated = runCatching { resolver.openFileDescriptor(uri, "wt") }.getOrNull()
                truncated ?: resolver.openFileDescriptor(uri, "w")
            } catch (e: FileNotFoundException) {
                throw McpToolException.ActionFailed("The recording file cannot be opened: ${e.message}", e)
            }
        } ?: throw McpToolException.ActionFailed("The recording file cannot be opened")
    }

    /** Starts [AudioRecordingService]; false when Android refuses to start it now. */
    fun startService(): Boolean =
        runCatching { context.startService(Intent(context, AudioRecordingService::class.java)) }.getOrNull() != null

    /** Opens [AudioRecordingTrampolineActivity], which starts the service from the foreground; false when refused. */
    fun startFromForeground(): Boolean {
        val intent =
            Intent(context, AudioRecordingTrampolineActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
