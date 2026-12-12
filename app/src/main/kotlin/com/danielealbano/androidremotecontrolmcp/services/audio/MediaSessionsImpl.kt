package com.danielealbano.androidremotecontrolmcp.services.audio

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.view.KeyEvent
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.notifications.McpNotificationListenerService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** [MediaSessions] on [MediaSessionManager] with the app's notification listener, and [AudioManager] media keys. */
class MediaSessionsImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : MediaSessions {
        private val listener: ComponentName get() = ComponentName(context, McpNotificationListenerService::class.java)

        override fun list(): List<MediaSessionInfo> = controllers().map { describe(it) }

        override fun control(
            command: MediaCommand,
            packageName: String?,
            positionMs: Long?,
        ): MediaControlOutcome {
            val controller = pickController(packageName)
            if (controller == null) {
                val keyCode =
                    command.keyCode
                        ?: throw McpToolException.ActionFailed(
                            "No media session is reachable, and seek_to needs one: start the player, and grant " +
                                "notification access if it is missing (${listenerGrantCommand()})",
                        )
                dispatchMediaKey(keyCode)
                return MediaControlOutcome(viaSession = false, packageName = null)
            }
            send(controller, command, positionMs)
            return MediaControlOutcome(viaSession = true, packageName = controller.packageName)
        }

        private fun pickController(packageName: String?): MediaController? {
            if (packageName != null) {
                return controllers().firstOrNull { it.packageName == packageName }
                    ?: throw McpToolException.ActionFailed(
                        "No active media session for '$packageName': list the sessions with list_media_sessions",
                    )
            }
            // Without a target, a missing notification access only loses the session: the media key stands in
            val sessions = runCatching { sessionManager().getActiveSessions(listener) }.getOrNull().orEmpty()
            return sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull()
        }

        private fun send(
            controller: MediaController,
            command: MediaCommand,
            positionMs: Long?,
        ) {
            val controls = controller.transportControls
            val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            when (command) {
                MediaCommand.PLAY -> controls.play()
                MediaCommand.PAUSE -> controls.pause()
                MediaCommand.PLAY_PAUSE -> if (playing) controls.pause() else controls.play()
                MediaCommand.NEXT -> controls.skipToNext()
                MediaCommand.PREVIOUS -> controls.skipToPrevious()
                MediaCommand.STOP -> controls.stop()
                MediaCommand.FAST_FORWARD -> controls.fastForward()
                MediaCommand.REWIND -> controls.rewind()
                MediaCommand.SEEK_TO -> seek(controller, positionMs ?: 0L)
            }
        }

        private fun seek(
            controller: MediaController,
            positionMs: Long,
        ) {
            val actions = controller.playbackState?.actions ?: 0L
            if (actions and PlaybackState.ACTION_SEEK_TO == 0L) {
                throw McpToolException.ActionFailed("The player of '${controller.packageName}' cannot seek")
            }
            controller.transportControls.seekTo(positionMs)
        }

        private fun dispatchMediaKey(keyCode: Int) {
            val audioManager = context.getSystemService(AudioManager::class.java)
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }

        private fun controllers(): List<MediaController> =
            try {
                sessionManager().getActiveSessions(listener)
            } catch (e: SecurityException) {
                throw McpToolException.PermissionDenied(
                    "Notification access is not granted to this app, and Android lists media sessions only to an " +
                        "enabled notification listener: grant it with '${listenerGrantCommand()}' or in Android " +
                        "Settings, Special app access, Notification access",
                    e,
                )
            }

        private fun listenerGrantCommand(): String {
            val component = listener.flattenToString()
            return "adb shell cmd notification allow_listener $component"
        }

        private fun sessionManager(): MediaSessionManager = context.getSystemService(MediaSessionManager::class.java)

        private fun describe(controller: MediaController): MediaSessionInfo {
            val state = controller.playbackState
            val metadata = controller.metadata
            val actions = state?.actions ?: 0L
            return MediaSessionInfo(
                packageName = controller.packageName,
                appLabel = appLabel(context.packageManager, controller.packageName),
                state = state?.let { PLAYBACK_STATE_NAMES[it.state] } ?: "none",
                positionMs = state?.let { estimatedPosition(it) },
                speed = state?.playbackSpeed,
                title =
                    metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
                        ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST),
                album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM),
                durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L },
                actions = ACTION_NAMES.filter { (flag, _) -> actions and flag != 0L }.map { it.second },
            )
        }

        private companion object {
            val PLAYBACK_STATE_NAMES =
                mapOf(
                    PlaybackState.STATE_NONE to "none",
                    PlaybackState.STATE_STOPPED to "stopped",
                    PlaybackState.STATE_PAUSED to "paused",
                    PlaybackState.STATE_PLAYING to "playing",
                    PlaybackState.STATE_FAST_FORWARDING to "fast_forwarding",
                    PlaybackState.STATE_REWINDING to "rewinding",
                    PlaybackState.STATE_BUFFERING to "buffering",
                    PlaybackState.STATE_ERROR to "error",
                    PlaybackState.STATE_CONNECTING to "connecting",
                    PlaybackState.STATE_SKIPPING_TO_PREVIOUS to "skipping_to_previous",
                    PlaybackState.STATE_SKIPPING_TO_NEXT to "skipping_to_next",
                    PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM to "skipping_to_queue_item",
                )

            val ACTION_NAMES =
                listOf(
                    PlaybackState.ACTION_PLAY to "play",
                    PlaybackState.ACTION_PAUSE to "pause",
                    PlaybackState.ACTION_PLAY_PAUSE to "play_pause",
                    PlaybackState.ACTION_SKIP_TO_NEXT to "next",
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS to "previous",
                    PlaybackState.ACTION_STOP to "stop",
                    PlaybackState.ACTION_FAST_FORWARD to "fast_forward",
                    PlaybackState.ACTION_REWIND to "rewind",
                    PlaybackState.ACTION_SEEK_TO to "seek_to",
                )

            /** The label of the app [packageName], or null when it cannot be read. */
            fun appLabel(
                packageManager: PackageManager,
                packageName: String,
            ): String? =
                runCatching {
                    val flags = PackageManager.ApplicationInfoFlags.of(0L)
                    val info = packageManager.getApplicationInfo(packageName, flags)
                    packageManager.getApplicationLabel(info).toString()
                }.getOrNull()

            /** The position now: the reported one, advanced at the playback speed while playing; null when unknown. */
            fun estimatedPosition(state: PlaybackState): Long? {
                val position = state.position
                val elapsed = SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
                return when {
                    position < 0L -> null
                    state.state != PlaybackState.STATE_PLAYING -> position
                    else -> position + (elapsed * state.playbackSpeed).toLong()
                }
            }
        }
    }
