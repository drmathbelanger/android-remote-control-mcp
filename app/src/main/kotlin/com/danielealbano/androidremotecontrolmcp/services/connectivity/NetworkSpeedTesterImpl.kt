package com.danielealbano.androidremotecontrolmcp.services.connectivity

import android.util.Log
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.storage.LocalNetworkBlockingSocketFactory
import com.danielealbano.androidremotecontrolmcp.services.storage.LocalNetworkDownloadBlockedException
import com.danielealbano.androidremotecontrolmcp.services.storage.SslUtils
import com.danielealbano.androidremotecontrolmcp.services.storage.parseAndValidateDownloadUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import javax.inject.Inject

private const val TAG = "MCP:NetworkSpeedTester"
private const val NANOS_PER_MILLI = 1_000_000L
private const val BUFFER_BYTES = 64 * 1024

/** The whole call (connection, headers, body) is cut after this many times the duration limit. */
private const val CALL_TIMEOUT_FACTOR = 2L

/**
 * OkHttp implementation. Redirects are never followed, so only the given URL is ever requested. The app's download
 * settings apply as they do to `download_from_url`: plain HTTP only when allowed, unverified certificates only when
 * allowed, and local network addresses refused when the block is on (direct connections only, as there).
 */
class NetworkSpeedTesterImpl
    internal constructor(
        private val settingsRepository: SettingsRepository,
        private val ioDispatcher: CoroutineDispatcher,
        private val nanoClock: () -> Long,
    ) : NetworkSpeedTester {
        @Inject
        constructor(
            settingsRepository: SettingsRepository,
            @IoDispatcher ioDispatcher: CoroutineDispatcher,
        ) : this(settingsRepository, ioDispatcher, System::nanoTime)

        override suspend fun measure(
            url: String,
            limits: SpeedTestLimits,
        ): SpeedTestResult {
            val config = settingsRepository.getServerConfig()
            val parsed = parseAndValidateDownloadUrl(url, config)
            val client = buildClient(config, limits.maxMillis)
            val call = client.newCall(Request.Builder().url(parsed).build())
            return coroutineScope {
                val transfer = async(ioDispatcher) { execute(call, client, limits) }
                try {
                    transfer.await()
                } catch (e: CancellationException) {
                    call.cancel()
                    throw e
                }
            }
        }

        private fun execute(
            call: Call,
            client: OkHttpClient,
            limits: SpeedTestLimits,
        ): SpeedTestResult {
            val start = nanoClock()
            return try {
                call.execute().use { response -> resultOf(response, start, limits) }
            } catch (e: LocalNetworkDownloadBlockedException) {
                throw McpToolException.ActionFailed("The speed test was refused: ${e.message}", e)
            } catch (e: IOException) {
                throw McpToolException.ActionFailed("No response to the speed test: ${e.message ?: "network error"}", e)
            } finally {
                client.connectionPool.evictAll()
            }
        }

        private fun resultOf(
            response: Response,
            start: Long,
            limits: SpeedTestLimits,
        ): SpeedTestResult {
            val headersAt = nanoClock()
            val (bytes, stoppedBy) =
                if (response.isSuccessful) drain(response.body.byteStream(), start, limits) else (0L to "http_status")
            return SpeedTestResult(
                httpStatus = response.code,
                bytes = bytes,
                firstByteMillis = (headersAt - start) / NANOS_PER_MILLI,
                transferMillis = (nanoClock() - headersAt) / NANOS_PER_MILLI,
                stoppedBy = stoppedBy,
            )
        }

        // Reads and drops the body until it ends or a limit is reached; a read cut by a timeout ends on the time limit
        private fun drain(
            body: InputStream,
            start: Long,
            limits: SpeedTestLimits,
        ): Pair<Long, String> {
            val buffer = ByteArray(BUFFER_BYTES)
            val deadline = start + limits.maxMillis * NANOS_PER_MILLI
            var total = 0L
            var stoppedBy: String? = null
            while (stoppedBy == null) {
                val read = readOrTimeout(body, buffer)
                if (read != null && read > 0) total += read
                stoppedBy =
                    when {
                        read == null -> "time_limit"
                        read < 0 -> "complete"
                        total >= limits.maxBytes -> "size_limit"
                        nanoClock() >= deadline -> "time_limit"
                        else -> null
                    }
            }
            return total to stoppedBy
        }

        private fun readOrTimeout(
            body: InputStream,
            buffer: ByteArray,
        ): Int? =
            try {
                body.read(buffer)
            } catch (expected: InterruptedIOException) {
                // The read or call timeout fired: the transfer ends here, on the time limit, with what arrived
                Log.d(TAG, "The speed test read was cut by its timeout", expected)
                null
            }

        private fun buildClient(
            config: ServerConfig,
            maxMillis: Long,
        ): OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(maxMillis, TimeUnit.MILLISECONDS)
                .readTimeout(maxMillis, TimeUnit.MILLISECONDS)
                .callTimeout(maxMillis * CALL_TIMEOUT_FACTOR, TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .apply {
                    if (config.allowUnverifiedHttpsCerts) SslUtils.trustAllCertificates(this)
                    if (config.blockLocalNetworkDownloads) {
                        proxy(Proxy.NO_PROXY)
                        socketFactory(LocalNetworkBlockingSocketFactory())
                    }
                }.build()
    }
