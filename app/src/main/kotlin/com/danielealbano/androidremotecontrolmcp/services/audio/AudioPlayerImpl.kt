package com.danielealbano.androidremotecontrolmcp.services.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.net.Uri
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import com.danielealbano.androidremotecontrolmcp.services.storage.isLocalNetworkAddress
import com.danielealbano.androidremotecontrolmcp.services.storage.parseAndValidateDownloadUrl
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellableContinuation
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
 * are allowed, no local network host when local network downloads are blocked, no redirect to another host or
 * protocol); a storage file is read whole, within the file size limit, and played from memory.
 */
@Singleton
class AudioPlayerImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        settingsRepository: SettingsRepository,
        fileOperationProvider: FileOperationProvider,
    ) : AudioPlayer {
        /** A player taken out of the state, with the prepare it may leave waiting, to release outside the lock. */
        private class Detached(
            val player: MediaPlayer?,
            val preparing: CancellableContinuation<Unit>?,
        )

        private val resolver = PlaybackSourceResolver(settingsRepository, fileOperationProvider)
        private val lock = Any()
        private var player: MediaPlayer? = null
        private var preparing: CancellableContinuation<Unit>? = null
        private var current = PlaybackStatus(IDLE, null, null, null, loop = false, error = null)

        // Bumped by every sound installed and every stop, so a callback of a replaced player changes nothing
        private var generation = 0

        // Bumped by every stop, so a sound still loading when a stop comes never starts after it
        private var stops = 0

        override suspend fun play(request: PlaybackRequest): PlaybackStatus {
            val stopsAtEntry = synchronized(lock) { stops }
            val audio = withContext(Dispatchers.IO) { resolver.resolve(request.source) }
            // From its creation to its installation the player meets no suspension point, so it cannot leak
            val prepared = newPlayer(context, request, audio)
            val token = install(prepared, request, stopsAtEntry)
            val failure =
                runCatching {
                    withTimeoutOrNull(PREPARE_TIMEOUT_SECONDS * MS_PER_SECOND) { awaitPrepared(prepared, token) }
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

        /** Makes [prepared] the current sound, replacing the one playing, unless a stop came since [stopsAtEntry]. */
        private fun install(
            prepared: MediaPlayer,
            request: PlaybackRequest,
            stopsAtEntry: Int,
        ): Int {
            var replaced: Detached? = null
            val token =
                synchronized(lock) {
                    if (stops != stopsAtEntry) return@synchronized null
                    replaced = detachLocked()
                    generation++
                    player = prepared
                    current = PlaybackStatus(PREPARING, request.source.description, null, null, request.loop, null)
                    generation
                }
            replaced?.let { release(it) }
            if (token == null) prepared.release()
            return token ?: throw McpToolException.ActionFailed(REPLACED)
        }

        override fun stop(): Boolean {
            val detached =
                synchronized(lock) {
                    stops++
                    generation++
                    val taken = detachLocked()
                    if (taken.player != null) current = current.copy(state = STOPPED, positionMs = null)
                    taken
                }
            release(detached)
            return detached.player != null
        }

        override fun status(): PlaybackStatus =
            synchronized(lock) {
                val position = player?.let { runCatching { it.currentPosition.toLong() }.getOrNull() }
                if (current.state == PLAYING) current.copy(positionMs = position) else current
            }

        private fun start(
            token: Int,
            prepared: MediaPlayer,
        ): PlaybackStatus {
            val started =
                synchronized(lock) {
                    if (token != generation) return@synchronized null
                    prepared.setOnCompletionListener { end(token, COMPLETED, null) }
                    prepared.setOnErrorListener { _, what, extra ->
                        end(token, ERROR, "Android stopped the playback (error $what, $extra)")
                        true
                    }
                    val ok = runCatching { prepared.start() }.isSuccess
                    if (ok) {
                        val duration = runCatching { prepared.duration.toLong() }.getOrNull()?.takeIf { it > 0L }
                        current = current.copy(state = PLAYING, durationMs = duration, positionMs = 0L)
                    }
                    ok
                }
            if (started != true) {
                if (started == false) end(token, ERROR, "Android could not start the playback")
                throw McpToolException.ActionFailed(if (started == null) REPLACED else "Android could not start it")
            }
            return status()
        }

        /** Ends the sound of [token] (when it is still the current one) in [state], releasing its player. */
        private fun end(
            token: Int,
            state: String,
            error: String?,
        ) {
            val detached =
                synchronized(lock) {
                    if (token != generation) return
                    val position = if (state == COMPLETED) current.durationMs else null
                    current = current.copy(state = state, error = error, positionMs = position)
                    detachLocked()
                }
            release(detached)
        }

        private fun detachLocked(): Detached {
            val detached = Detached(player, preparing)
            player = null
            preparing = null
            return detached
        }

        private fun release(detached: Detached) {
            detached.player?.let {
                runCatching { it.stop() }
                it.release()
            }
            // A prepare still waiting is never called back by a released player: end it here
            detached.preparing?.let { if (it.isActive) it.resumeWithException(McpToolException.ActionFailed(REPLACED)) }
        }

        private suspend fun awaitPrepared(
            mediaPlayer: MediaPlayer,
            token: Int,
        ) =
            suspendCancellableCoroutine { continuation ->
                val isCurrent = synchronized(lock) { (token == generation).also { if (it) preparing = continuation } }
                if (!isCurrent) {
                    continuation.resumeWithException(McpToolException.ActionFailed(REPLACED))
                } else {
                    mediaPlayer.setOnPreparedListener { resumePrepare(token, null) }
                    mediaPlayer.setOnErrorListener { _, what, extra ->
                        val error = McpToolException.ActionFailed("Android cannot play this sound ($what, $extra)")
                        resumePrepare(token, error)
                        true
                    }
                    mediaPlayer.prepareAsync()
                }
            }

        private fun resumePrepare(
            token: Int,
            error: Throwable?,
        ) {
            val continuation =
                synchronized(lock) {
                    preparing?.takeIf { token == generation }.also { if (it != null) preparing = null }
                } ?: return
            if (!continuation.isActive) return
            if (error == null) continuation.resume(Unit) else continuation.resumeWithException(error)
        }

        private companion object {
            const val IDLE = "idle"
            const val PREPARING = "preparing"
            const val PLAYING = "playing"
            const val COMPLETED = "completed"
            const val STOPPED = "stopped"
            const val ERROR = "error"
            const val REPLACED = "Another play_audio or stop_audio replaced this sound"
            const val PREPARE_TIMEOUT_SECONDS = 30L
            const val MS_PER_SECOND = 1_000L

            // MediaPlayer's own HTTP stack follows redirects to any host and protocol unless told not to
            val NO_CROSS_REDIRECTS = mapOf("android-allow-cross-domain-redirect" to "0")

            /** A player for [request] reading [audio], not yet prepared. */
            fun newPlayer(
                context: Context,
                request: PlaybackRequest,
                audio: ResolvedAudio,
            ): MediaPlayer {
                val mediaPlayer = MediaPlayer()
                try {
                    mediaPlayer.setAudioAttributes(attributes(request.usage))
                    val bytes = audio.bytes
                    if (bytes != null) {
                        mediaPlayer.setDataSource(ByteArrayMediaDataSource(bytes))
                    } else {
                        mediaPlayer.setDataSource(context, Uri.parse(audio.url), NO_CROSS_REDIRECTS)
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

            fun attributes(usage: PlaybackUsage): AudioAttributes {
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
        }
    }

/** A sound ready for the player: the bytes of a storage file, or a checked URL. */
internal class ResolvedAudio(
    val bytes: ByteArray?,
    val url: String?,
)

/** Reads a storage file within the file size limit, or checks a URL against the download settings. */
internal class PlaybackSourceResolver(
    private val settingsRepository: SettingsRepository,
    private val fileOperationProvider: FileOperationProvider,
) {
    suspend fun resolve(source: AudioSource): ResolvedAudio {
        val config = settingsRepository.getServerConfig()
        return when (source) {
            is AudioSource.StorageFile -> {
                val maxBytes = config.fileSizeLimitMb.toLong() * BYTES_PER_MB
                val file = fileOperationProvider.readFileBytes(source.locationId, source.path, maxBytes)
                ResolvedAudio(file.bytes, null)
            }

            is AudioSource.Url -> {
                checkUrl(source.url, config)
                ResolvedAudio(null, source.url)
            }
        }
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

    private companion object {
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
