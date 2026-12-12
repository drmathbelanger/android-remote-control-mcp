package com.danielealbano.androidremotecontrolmcp.services.appadmin

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellScratchDirectory
import com.danielealbano.androidremotecontrolmcp.services.storage.DownloadHttpClient
import com.danielealbano.androidremotecontrolmcp.services.storage.DownloadResponse
import com.danielealbano.androidremotecontrolmcp.services.storage.FileBytesResult
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

@DisplayName("APK stager")
class ApkStagerImplTest {
    @TempDir
    lateinit var scratch: File

    private val packageManager = mockk<PackageManager>()
    private val context =
        mockk<Context> {
            every { packageManager } returns this@ApkStagerImplTest.packageManager
            every { cacheDir } answers { scratch }
        }
    private val scratchDirectory = mockk<ShellScratchDirectory> { every { path() } answers { scratch } }
    private val downloadHttpClient = mockk<DownloadHttpClient>()
    private val fileOperationProvider = mockk<FileOperationProvider>()
    private val settingsRepository =
        mockk<SettingsRepository> { coEvery { getServerConfig() } returns ServerConfig(fileSizeLimitMb = 1) }

    private val stager =
        ApkStagerImpl(
            context,
            scratchDirectory,
            downloadHttpClient,
            fileOperationProvider,
            settingsRepository,
            Dispatchers.Unconfined,
        )

    private fun respond(
        status: Int,
        bytes: ByteArray,
        declaredLength: Long = bytes.size.toLong(),
    ) {
        val response =
            object : DownloadResponse {
                override val code = status
                override val contentLength = declaredLength
                override val body: InputStream = ByteArrayInputStream(bytes)

                override fun close() = Unit
            }
        coEvery { downloadHttpClient.download<Unit>(any(), any(), any()) } coAnswers {
            thirdArg<suspend (DownloadResponse) -> Unit>().invoke(response)
        }
    }

    private fun parsesAsApk() {
        val info = PackageInfo().apply { packageName = "com.example.app" }
        archiveInfoReturns(info)
    }

    private fun archiveInfoReturns(info: PackageInfo?) {
        every { packageManager.getPackageArchiveInfo(any<String>(), any<PackageManager.PackageInfoFlags>()) }
            .returns(info)
    }

    private fun stagedFiles(): List<File> = scratch.listFiles().orEmpty().filter { it.name.endsWith(".apk") }

    @Test
    fun `stageFromUrl writes the APK in the scratch folder and reads its package`() =
        runTest {
            respond(200, ByteArray(10))
            parsesAsApk()

            val apk = stager.stageFromUrl("https://x.test/a.apk")

            assertEquals("com.example.app", apk.packageName)
            assertEquals(10L, apk.sizeBytes)
            assertTrue(apk.shellReadable)
            assertTrue(apk.file.exists())
            stager.discard(apk)
            assertFalse(apk.file.exists())
        }

    @Test
    fun `stageFromUrl refuses an HTTP error and leaves no file`() =
        runTest {
            respond(404, ByteArray(0))

            assertThrows<McpToolException.ActionFailed> { stager.stageFromUrl("https://x.test/a.apk") }
            assertTrue(stagedFiles().isEmpty())
        }

    @Test
    fun `stageFromUrl stops at the file size limit and leaves no file`() =
        runTest {
            respond(200, ByteArray(1024 * 1024 + 1), declaredLength = -1)

            val error = assertThrows<McpToolException.ActionFailed> { stager.stageFromUrl("https://x.test/a.apk") }

            assertTrue(error.message.orEmpty().contains("1 MB"))
            assertTrue(stagedFiles().isEmpty())
        }

    @Test
    fun `stageFromUrl refuses a declared length over the limit`() =
        runTest {
            respond(200, ByteArray(1), declaredLength = 2L * 1024 * 1024)

            assertThrows<McpToolException.ActionFailed> { stager.stageFromUrl("https://x.test/a.apk") }
        }

    @Test
    fun `stageFromUrl turns a network failure into an action failure`() =
        runTest {
            coEvery { downloadHttpClient.download<Unit>(any(), any(), any()) } throws IOException("reset")

            val error = assertThrows<McpToolException.ActionFailed> { stager.stageFromUrl("https://x.test/a.apk") }

            assertTrue(error.message.orEmpty().contains("reset"))
            assertTrue(stagedFiles().isEmpty())
        }

    @Test
    fun `stageFromUrl refuses a file Android cannot parse and leaves no file`() =
        runTest {
            respond(200, ByteArray(10))
            archiveInfoReturns(null)

            assertThrows<McpToolException.ActionFailed> { stager.stageFromUrl("https://x.test/a.apk") }
            assertTrue(stagedFiles().isEmpty())
        }

    @Test
    fun `stageFromLocation copies the file of the storage location`() =
        runTest {
            coEvery { fileOperationProvider.readFileBytes("loc", "a.apk", 1024L * 1024L) } returns
                FileBytesResult(ByteArray(5), "application/vnd.android.package-archive", "a.apk", 5L)
            parsesAsApk()

            val apk = stager.stageFromLocation("loc", "a.apk")

            assertEquals(5L, apk.file.length())
        }

    @Test
    fun `without a scratch folder the APK goes to the private cache and is not shell readable`() =
        runTest {
            every { scratchDirectory.path() } returns null
            respond(200, ByteArray(3))
            parsesAsApk()

            val apk = stager.stageFromUrl("https://x.test/a.apk")

            assertFalse(apk.shellReadable)
            assertEquals("apk-staging", apk.file.parentFile?.name)
        }
}
