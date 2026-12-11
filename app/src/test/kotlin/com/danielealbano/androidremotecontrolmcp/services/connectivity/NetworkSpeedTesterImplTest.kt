package com.danielealbano.androidremotecontrolmcp.services.connectivity

import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.net.InetAddress
import java.util.concurrent.TimeUnit

private const val OK = 200
private const val FOUND = 302
private const val ONE_MEGABYTE = 1_048_576L
private const val FIVE_SECONDS_MS = 5_000L

@DisplayName("NetworkSpeedTesterImpl")
class NetworkSpeedTesterImplTest {
    private lateinit var server: MockWebServer
    private var config = ServerConfig(allowHttpDownloads = true)
    private val settings = mockk<SettingsRepository> { coEvery { getServerConfig() } answers { config } }
    private val tester = NetworkSpeedTesterImpl(settings, Dispatchers.IO, System::nanoTime)
    private val loopback: InetAddress = InetAddress.getLoopbackAddress()

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start(loopback, 0)
    }

    @AfterEach
    fun tearDown() {
        server.close()
    }

    private fun url(): String = "http://${loopback.hostAddress}:${server.port}/file.bin"

    private fun body(bytes: Int): MockResponse =
        MockResponse
            .Builder()
            .code(OK)
            .body("a".repeat(bytes))
            .build()

    private fun measure(limits: SpeedTestLimits = SpeedTestLimits(ONE_MEGABYTE, FIVE_SECONDS_MS)): SpeedTestResult =
        runBlocking { tester.measure(url(), limits) }

    @Test
    fun `downloads the whole body when it is under the limits`() {
        server.enqueue(body(1_000))

        val result = measure()

        assertEquals(OK, result.httpStatus)
        assertEquals(1_000L, result.bytes)
        assertEquals("complete", result.stoppedBy)
    }

    @Test
    fun `stops once the size limit arrived`() {
        server.enqueue(body(300_000))

        val result = measure(SpeedTestLimits(100_000, FIVE_SECONDS_MS))

        assertEquals("size_limit", result.stoppedBy)
        assertTrue(result.bytes in 100_000L until 300_000L, "bytes: ${result.bytes}")
    }

    @Test
    fun `stops once the time limit passed`() {
        server.enqueue(
            MockResponse
                .Builder()
                .code(OK)
                .body("a".repeat(100_000))
                .throttleBody(1_024, 100, TimeUnit.MILLISECONDS)
                .build(),
        )

        val result = measure(SpeedTestLimits(ONE_MEGABYTE, 500))

        assertEquals("time_limit", result.stoppedBy)
        assertTrue(result.bytes < 100_000L, "bytes: ${result.bytes}")
    }

    @Test
    fun `never follows a redirect`() {
        server.enqueue(
            MockResponse
                .Builder()
                .code(FOUND)
                .addHeader("Location", "/elsewhere")
                .build(),
        )
        server.enqueue(body(1_000))

        val result = measure()

        assertEquals(FOUND, result.httpStatus)
        assertEquals(0L, result.bytes)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `refuses plain HTTP unless the download settings allow it`() {
        config = ServerConfig(allowHttpDownloads = false)

        assertThrows<McpToolException.ActionFailed> { measure() }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `refuses a local address when the local network block is on`() {
        config = ServerConfig(allowHttpDownloads = true, blockLocalNetworkDownloads = true)
        server.enqueue(body(1_000))

        val e = assertThrows<McpToolException.ActionFailed> { measure() }

        assertTrue(e.message!!.contains("Block Local Network Downloads"), e.message)
        assertEquals(0, server.requestCount)
    }
}
