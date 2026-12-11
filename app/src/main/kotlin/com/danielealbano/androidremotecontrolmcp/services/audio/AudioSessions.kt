package com.danielealbano.androidremotecontrolmcp.services.audio

import com.danielealbano.androidremotecontrolmcp.data.model.ServerStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the audio tools keep running between two calls (the sound playing, the speech engine, the recording, the
 * vibration), released together when the MCP server stops.
 */
@Singleton
class AudioSessions
    @Inject
    constructor(
        val player: AudioPlayer,
        val speech: SpeechSynthesizer,
        val recorder: AudioRecorder,
        val vibration: VibrationController,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val lock = Any()
        private var watcher: Job? = null

        /**
         * Releases everything once the server, having run, stops: called at each server start with the server status,
         * it replaces the watch of the previous start.
         */
        fun watchServer(status: Flow<ServerStatus>) {
            watchServerIn(status, scope)
        }

        internal fun watchServerIn(
            status: Flow<ServerStatus>,
            watchScope: CoroutineScope,
        ) {
            synchronized(lock) {
                watcher?.cancel()
                watcher =
                    watchScope.launch {
                        status.dropWhile { it !is ServerStatus.Running }.first { it !is ServerStatus.Running }
                        releaseAll()
                    }
            }
        }

        /** Stops the sound, the speech, the recording and the vibration, releasing what they hold. */
        fun releaseAll() {
            player.stop()
            speech.shutdown()
            recorder.shutdown()
            vibration.cancel()
        }
    }
