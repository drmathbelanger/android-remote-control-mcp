package com.danielealbano.androidremotecontrolmcp.services.audio

import android.media.AudioAttributes
import android.media.MediaDataSource
import android.media.MediaPlayer
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import com.danielealbano.androidremotecontrolmcp.services.storage.isLocalNetworkAddress
import com.danielealbano.androidremotecontrolmcp.services.storage.parseAndValidateDownloadUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * [AudioPlayer] on [MediaPlayer]. A URL follows the download rules of the settings (HTTPS only unless HTTP downloads
 * are allowed, and no local network address when local network downloads are blocked); a storage file is read whole,
 * within the file size limit, and played from memory.
 */
@Singleton
class AudioPlayerImpl
    @Inject
    constructor(
        private val settingsRepository: SettingsRepository,
        private val fileOperationProvider: FileOperationProvider,
    ) : AudioPlayer {
        private val lock = Any()
        private var player: MediaPlayer? = null
        private var current = PlaybackStatus(IDLE, null, null, null, loop = false, error = null)

        // Bumped by every play and stop, so a callback of a replaced player changes nothing
        private var generation = 0

        override suspend fun play(request: PlaybackRequest): PlaybackStatus {
            val prepared = withContext(Dispatchers.IO) { createPlayer(request) }
            val token =
                synchronized(lock) {
                    releaseLocked()
                    generation++
                    player = prepared
                    current = PlaybackStatus(PREPARING, request.source.description, null, null, request.loop, null)
                    generation
                }
            val failure =
                runCatching {
                    withTimeoutOrNull(PREPARE_TIMEOUT_SECONDS * MS_PER_SECOND) { awaitPrepared(prepared) }
                        ?: throw McpToolException.ActionFailed(
                            "The sound did not start within $PREPARE_TIMEOUT_SECONDS seconds: check the source",
                        )
                }.exceptionOrNull()
            if (failure != null) {
                end(token, if (failure is CancellationException) STOPPED else ERROR, failure.message)
                throw failure
            }
            return start(token, prepared)
        }

        override fun stop(): Boolean =
            synchronized(lock) {
                val active = player != null
                releaseLocked()
                generation++
                if (active) current = current.copy(state = STOPPED, positionMs = null)
                active
            }

        override fun status(): PlaybackStatus =
            synchronized(lock) {
                val position = player?.let { runCatching { it.currentPosition.toLong() }.getOrNull() }
                if (current.state == PLAYING) current.copy(positionMs = position) else current
            }

        private fun start(
            token: Int,
            prepared: MediaPlayer,
        ): PlaybackStatus =
            synchronized(lock) {
                if (token != generation) {
                    throw McpToolException.ActionFailed("Another play_audio or stop_audio replaced this sound")
                }
                prepared.setOnCompletionListener { end(token, COMPLETED, null) }
                prepared.setOnErrorListener { _, what, extra ->
                    end(token, ERROR, "Android stopped the playback (error $what, $extra)")
                    true
                }
                prepared.start()
                val duration = prepared.duration.toLong().takeIf { it > 0L }
                current = current.copy(state = PLAYING, durationMs = duration, positionMs = 0L)
                current
            }

        /** Ends the sound of [token] (when it is still the current one) in [state], releasing its player. */
        private fun end(
            token: Int,
            state: String,
            error: String?,
        ) {
            synchronized(lock) {
                if (token != generation) return
                val position = if (state == COMPLETED) current.durationMs else null
                releaseLocked()
                current = current.copy(state = state, error = error, positionMs = position)
            }
        }

        private fun releaseLocked() {
            player?.let {
                runCatching { it.stop() }
                it.release()
            }
            player = null
        }

        private suspend fun createPlayer(request: PlaybackRequest): MediaPlayer {
            val config = settingsRepository.getServerConfig()
            val source = request.source
            val bytes =
                if (source is AudioSource.StorageFile) {
                    val maxBytes = config.fileSizeLimitMb.toLong() * BYTES_PER_MB
                    fileOperationProvider.readFileBytes(source.locationId, source.path, maxBytes).bytes
                } else {
                    null
                }
            if (source is AudioSource.Url) checkUrl(source.url, config)
            val mediaPlayer = MediaPlayer()
            try {
                mediaPlayer.setAudioAttributes(attributes(request.usage))
                if (bytes != null) {
                    mediaPlayer.setDataSource(ByteArrayMediaDataSource(bytes))
                } else {
                    mediaPlayer.setDataSource((source as AudioSource.Url).url)
                }
                mediaPlayer.isLooping = request.loop
                mediaPlayer.setVolume(request.volume, request.volume)
            } catch (e: IOException) {
                mediaPlayer.release()
                throw McpToolException.ActionFailed("Android cannot read this sound: ${e.message}", e)
            } catch (e: IllegalArgumentException) {
                mediaPlayer.release()
                throw McpToolException.ActionFailed("Android cannot read this sound: ${e.message}", e)
            }
            return mediaPlayer
        }

        private fun checkUrl(
            url: String,
            config: ServerConfig,
        ) {
            val parsed = parseAndValidateDownloadUrl(url, config)
            if (!config.blockLocalNetworkDownloads) return
            val addresses =
                try {
                    InetAddress.getAllByName(parsed.host).toList()
                } catch (e: UnknownHostException) {
                    throw McpToolException.ActionFailed("Unknown host: ${parsed.host}", e)
                }
            if (addresses.any { isLocalNetworkAddress(it) }) {
                throw McpToolException.ActionFailed(
                    "The URL points to a local network address and 'Block local network downloads' is on in settings",
                )
            }
        }

        private suspend fun awaitPrepared(mediaPlayer: MediaPlayer) =
            suspendCancellableCoroutine { continuation ->
                mediaPlayer.setOnPreparedListener { if (continuation.isActive) continuation.resume(Unit) }
                mediaPlayer.setOnErrorListener { _, what, extra ->
                    if (continuation.isActive) {
                        continuation.resumeWithException(
                            McpToolException.ActionFailed("Android cannot play this sound (error $what, $extra)"),
                        )
                    }
                    true
                }
                mediaPlayer.prepareAsync()
            }

        private fun attributes(usage: PlaybackUsage): AudioAttributes {
            val contentType =
                when (usage) {
                    PlaybackUsage.MEDIA -> AudioAttributes.CONTENT_TYPE_MUSIC
                    PlaybackUsage.ASSISTANT -> AudioAttributes.CONTENT_TYPE_SPEECH
                    PlaybackUsage.ALARM, PlaybackUsage.NOTIFICATION -> AudioAttributes.CONTENT_TYPE_SONIFICATION
                }
            return AudioAttributes
                .Builder()
                .setUsage(usage.usage)
                .setContentType(contentType)
                .build()
        }

        private companion object {
            const val IDLE = "idle"
            const val PREPARING = "preparing"
            const val PLAYING = "playing"
            const val COMPLETED = "completed"
            const val STOPPED = "stopped"
            const val ERROR = "error"
            const val PREPARE_TIMEOUT_SECONDS = 30L
            const val MS_PER_SECOND = 1_000L
            const val BYTES_PER_MB = 1_024L * 1_024L
        }
    }

/** A [MediaDataSource] over bytes already in memory. */
internal class ByteArrayMediaDataSource(
    private val bytes: ByteArray,
) : MediaDataSource() {
    override fun readAt(
        position: Long,
        buffer: ByteArray,
        offset: Int,
        size: Int,
    ): Int {
        if (position >= bytes.size) return END_OF_STREAM
        val count = minOf(size.toLong(), bytes.size - position).toInt()
        System.arraycopy(bytes, position.toInt(), buffer, offset, count)
        return count
    }

    override fun getSize(): Long = bytes.size.toLong()

    override fun close() = Unit

    private companion object {
        const val END_OF_STREAM = -1
    }
}
