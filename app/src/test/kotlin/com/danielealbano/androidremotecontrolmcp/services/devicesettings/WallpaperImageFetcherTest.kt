package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.storage.DownloadHttpClient
import com.danielealbano.androidremotecontrolmcp.services.storage.FakeDownloadResponse
import com.danielealbano.androidremotecontrolmcp.services.storage.stubDownload
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

@DisplayName("WallpaperImageFetcher")
class WallpaperImageFetcherTest {
    @TempDir
    lateinit var tempDir: File

    private lateinit var settingsRepository: SettingsRepository
    private lateinit var httpClient: DownloadHttpClient
    private lateinit var fetcher: WallpaperImageFetcher

    @BeforeEach
    fun setUp() {
        settingsRepository = mockk()
        httpClient = mockk()
        coEvery { settingsRepository.getServerConfig() } returns ServerConfig(fileSizeLimitMb = 1)
        fetcher = WallpaperImageFetcher(settingsRepository, httpClient, { tempDir }, Dispatchers.Unconfined)
    }

    private fun leftoverFiles(): List<File> = tempDir.listFiles().orEmpty().toList()

    @Test
    fun `downloads the image to a temporary file`() =
        runTest {
            val bytes = byteArrayOf(1, 2, 3)
            httpClient.stubDownload(FakeDownloadResponse(200, 3, ByteArrayInputStream(bytes)))

            val image = fetcher.download("https://example.com/a.jpg")

            assertEquals(3L, image.sizeBytes)
            assertArrayEquals(bytes, image.file.readBytes())
            assertEquals(tempDir, image.file.parentFile)
        }

    @Test
    fun `refuses plain HTTP while HTTP downloads are off, before connecting`() =
        runTest {
            assertThrows<McpToolException.ActionFailed> { fetcher.download("http://example.com/a.jpg") }

            coVerify(exactly = 0) { httpClient.download<Any?>(any(), any(), any()) }
        }

    @Test
    fun `refuses a URL that is not HTTP or HTTPS`() =
        runTest {
            assertThrows<McpToolException.ActionFailed> { fetcher.download("file:///sdcard/a.jpg") }
        }

    @Test
    fun `an HTTP error status fails and leaves no file`() =
        runTest {
            httpClient.stubDownload(FakeDownloadResponse(404))

            val error = assertThrows<McpToolException.ActionFailed> { fetcher.download("https://example.com/a.jpg") }

            assertTrue(error.message.orEmpty().contains("404"), error.message)
            assertEquals(emptyList<File>(), leftoverFiles())
        }

    @Test
    fun `a reported length over the limit fails before reading`() =
        runTest {
            httpClient.stubDownload(FakeDownloadResponse(200, contentLength = 2L * 1024 * 1024))

            assertThrows<McpToolException.ActionFailed> { fetcher.download("https://example.com/a.jpg") }
            assertEquals(emptyList<File>(), leftoverFiles())
        }

    @Test
    fun `a body over the limit without a length fails and leaves no file`() =
        runTest {
            val body = ByteArrayInputStream(ByteArray(1024 * 1024 + 1))
            httpClient.stubDownload(FakeDownloadResponse(200, -1, body))

            val error = assertThrows<McpToolException.ActionFailed> { fetcher.download("https://example.com/a.jpg") }

            assertTrue(error.message.orEmpty().contains("file size limit of 1 MB"), error.message)
            assertEquals(emptyList<File>(), leftoverFiles())
        }

    @Test
    fun `a network failure is ActionFailed with its reason and leaves no file`() =
        runTest {
            coEvery { httpClient.download<Any?>(any(), any(), any()) } throws IOException("connection reset")

            val error = assertThrows<McpToolException.ActionFailed> { fetcher.download("https://example.com/a.jpg") }

            assertEquals("Download failed: connection reset", error.message)
            assertEquals(emptyList<File>(), leftoverFiles())
        }
}
