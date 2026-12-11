package com.danielealbano.androidremotecontrolmcp.services.display

import android.app.Notification
import android.content.ContentResolver
import android.content.Context
import android.media.MediaRecorder
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.danielealbano.androidremotecontrolmcp.McpApplication
import com.danielealbano.androidremotecontrolmcp.R
import java.io.IOException

private const val TAG = "MCP:ScreenRecorderSetup"
private const val MODE_TRUNCATE = "rwt"
private const val MODE_READ_WRITE = "rw"
private const val MILLIS_PER_SECOND = 1_000

/**
 * Opens the recording file [uri] for writing, truncated; read-write when the provider refuses truncation (the file
 * was just created empty by `createFileUri`, or is overwritten from its start).
 *
 * @throws IOException when the provider gives no file descriptor.
 */
internal fun openRecordingOutput(
    contentResolver: ContentResolver,
    uri: Uri,
): ParcelFileDescriptor {
    val descriptor =
        try {
            contentResolver.openFileDescriptor(uri, MODE_TRUNCATE)
        } catch (e: IOException) {
            Log.d(TAG, "Truncating open refused by the provider, opening read-write", e)
            contentResolver.openFileDescriptor(uri, MODE_READ_WRITE)
        }
    return descriptor ?: throw IOException("The storage provider returned no file descriptor")
}

/**
 * A prepared H.264/MP4 [MediaRecorder] fed by a surface, writing to [fd], stopping by itself after
 * [maxDurationSeconds] (then calling [onMaxDuration]). A recorder that cannot be prepared is released before the
 * exception goes up.
 *
 * @throws IOException or a RuntimeException when the recorder cannot be configured or prepared.
 */
internal fun newScreenRecorder(
    context: Context,
    size: VideoSize,
    maxDurationSeconds: Int,
    fd: ParcelFileDescriptor,
    onMaxDuration: () -> Unit,
): MediaRecorder {
    val recorder = MediaRecorder(context)
    var prepared = false
    try {
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        recorder.setVideoSize(size.width, size.height)
        recorder.setVideoFrameRate(ScreenRecordingSizing.FRAME_RATE)
        recorder.setVideoEncodingBitRate(ScreenRecordingSizing.bitRate(size))
        recorder.setMaxDuration(maxDurationSeconds * MILLIS_PER_SECOND)
        recorder.setOutputFile(fd.fileDescriptor)
        recorder.setOnInfoListener { _, what, _ ->
            if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onMaxDuration()
        }
        recorder.prepare()
        prepared = true
    } finally {
        if (!prepared) recorder.release()
    }
    return recorder
}

/**
 * Stops and releases [recorder]; false when it had recorded nothing (the file is then not playable).
 * [MediaRecorder.stop] reports that case with a bare RuntimeException, hence the generic catch.
 */
@Suppress("TooGenericExceptionCaught")
internal fun stopAndRelease(recorder: MediaRecorder): Boolean =
    try {
        recorder.stop()
        true
    } catch (e: RuntimeException) {
        Log.w(TAG, "MediaRecorder.stop failed", e)
        false
    } finally {
        recorder.release()
    }

/** The ongoing notification of the recording service, on the MCP server channel. */
internal fun screenRecordingNotification(context: Context): Notification =
    NotificationCompat
        .Builder(context, McpApplication.MCP_SERVER_CHANNEL_ID)
        .setContentTitle(context.getString(R.string.notification_screen_recording_title))
        .setContentText(context.getString(R.string.notification_screen_recording_body))
        .setSmallIcon(R.drawable.ic_notification)
        .setOngoing(true)
        .build()
