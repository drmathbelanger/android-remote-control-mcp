package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Base64

@DisplayName("Shared storage file operations")
class SharedFileOperationsTest {
    @TempDir
    lateinit var tempDir: File

    private lateinit var volume: File
    private lateinit var access: SharedStorageAccess
    private lateinit var reader: SharedFileReader
    private lateinit var writer: SharedFileWriter
    private var readOnly = false

    @BeforeEach
    fun setUp() {
        val created = File(tempDir, "storage/emulated/0").apply { mkdirs() }
        volume = created.toPath().toRealPath().toFile()
        access = mockk()
        every { access.isAllFilesAccessGranted() } returns true
        every { access.packageName } returns "com.example.app"
        every { access.volumes() } answers {
            listOf(SharedStorageVolume(volume.path, "Internal shared storage", true, false, readOnly))
        }
        val settings = mockk<SettingsRepository>()
        coEvery { settings.getServerConfig() } returns ServerConfig(fileSizeLimitMb = 1)
        val guard = SharedStorageGuard(access, SharedPathResolver(), settings)
        reader = SharedFileReaderImpl(guard, Dispatchers.Unconfined)
        writer = SharedFileWriterImpl(guard, Dispatchers.Unconfined)
    }

    private fun path(relative: String): String = File(volume, relative).path

    private fun file(
        relative: String,
        content: String = "x",
    ): File =
        File(volume, relative).apply {
            parentFile?.mkdirs()
            writeText(content)
        }

    @Nested
    @DisplayName("All files access")
    inner class AccessTests {
        @Test
        fun `every operation refuses without All files access and names the adb command`() =
            runTest {
                every { access.isAllFilesAccessGranted() } returns false

                val error = assertThrows<McpToolException.PermissionDenied> { reader.list(volume.path, 0, 10) }
                assertTrue(error.message.orEmpty().contains("adb shell appops set com.example.app"))
                assertThrows<McpToolException.PermissionDenied> { writer.write(path("a.txt"), byteArrayOf(1)) }
            }

        @Test
        fun `writing on a read-only volume is refused while reading works`() =
            runTest {
                file("a.txt")
                readOnly = true

                assertEquals("x", reader.readText(path("a.txt"), 1, 10).content)
                assertThrows<McpToolException.PermissionDenied> { writer.write(path("b.txt"), byteArrayOf(1)) }
            }
    }

    @Nested
    @DisplayName("Reading")
    inner class ReadTests {
        @Test
        fun `list puts folders first, sorts by name and pages`() =
            runTest {
                file("b.txt")
                file("a.txt")
                File(volume, "z").mkdirs()

                val first = reader.list(volume.path, 0, 2)
                val second = reader.list(volume.path, 2, 2)

                assertEquals(listOf("z", "a.txt"), first.files.map { it.name })
                assertEquals(3, first.totalCount)
                assertTrue(first.hasMore)
                assertEquals(listOf("b.txt"), second.files.map { it.name })
                assertFalse(second.hasMore)
                assertEquals(path("a.txt"), first.files[1].path)
                assertEquals("text/plain", first.files[1].mimeType)
            }

        @Test
        fun `list of a file is refused`() =
            runTest {
                file("a.txt")

                assertThrows<McpToolException.ActionFailed> { reader.list(path("a.txt"), 0, 10) }
            }

        @Test
        fun `stat describes a folder and a file`() =
            runTest {
                file("dir/a.txt", "hello")

                val folder = reader.stat(path("dir"))
                val text = reader.stat(path("dir/a.txt"))

                assertTrue(folder.entry.isDirectory)
                assertEquals(1, folder.childCount)
                assertTrue(text.isFile)
                assertEquals(5L, text.entry.size)
                assertEquals(volume.path, text.volumeRoot)
            }

        @Test
        fun `stat of a missing path fails`() =
            runTest {
                assertThrows<McpToolException.ActionFailed> { reader.stat(path("missing")) }
            }

        @Test
        fun `readText returns a page of lines and says when more follow`() =
            runTest {
                file("a.txt", "one\ntwo\nthree")

                val page = reader.readText(path("a.txt"), 2, 1)

                assertEquals("two", page.content)
                assertEquals(3, page.totalLines)
                assertTrue(page.hasMore)
                assertEquals(2, page.startLine)
            }

        @Test
        fun `readText refuses a file over the size limit`() =
            runTest {
                file("big.txt", "x".repeat(1024 * 1024 + 1))

                assertThrows<McpToolException.ActionFailed> { reader.readText(path("big.txt"), 1, 10) }
            }

        @Test
        fun `readBytes returns a Base64 chunk and nothing past the end`() =
            runTest {
                File(volume, "b.bin").writeBytes(byteArrayOf(1, 2, 3, 4, 5))

                val chunk = reader.readBytes(path("b.bin"), 1, 3)
                val past = reader.readBytes(path("b.bin"), 10, 3)

                assertArrayEquals(byteArrayOf(2, 3, 4), Base64.getDecoder().decode(chunk.base64))
                assertEquals(5L, chunk.totalSize)
                assertEquals(0, past.length)
            }

        @Test
        fun `search matches a glob ignoring case, by type and depth`() =
            runTest {
                file("Docs/Report.PDF")
                file("Docs/deep/inner/old.pdf")
                file("notes.txt")
                File(volume, "Docs/folder.pdf").mkdirs()

                val shallow = search("*.pdf", SharedEntryType.FILE, 2)
                val deep = search("*.pdf", SharedEntryType.ANY, 8)

                assertEquals(listOf("Report.PDF"), shallow.matches.map { it.name })
                assertEquals(setOf("Report.PDF", "folder.pdf", "old.pdf"), deep.matches.map { it.name }.toSet())
                assertFalse(deep.scanTruncated)
            }

        @Test
        fun `search never enters the private folders of apps`() =
            runTest {
                file("Android/data/com.example/hidden.pdf")
                file("Android/media/com.example/shown.pdf")

                val result = search("*.pdf", SharedEntryType.FILE, 8)

                assertEquals(listOf("shown.pdf"), result.matches.map { it.name })
            }

        private suspend fun search(
            pattern: String,
            type: SharedEntryType,
            depth: Int,
        ): SharedSearchResult = reader.search(SharedSearchRequest(volume.path, pattern, type, depth, 0, 100))
    }

    @Nested
    @DisplayName("Writing")
    inner class WriteTests {
        @Test
        fun `write creates the missing folders and replaces the content`() =
            runTest {
                writer.write(path("new/dir/a.txt"), "first".toByteArray())
                val written = writer.write(path("new/dir/a.txt"), "second".toByteArray())

                assertEquals(path("new/dir/a.txt"), written)
                assertEquals("second", File(volume, "new/dir/a.txt").readText())
            }

        @Test
        fun `write refuses content over the size limit and a folder target`() =
            runTest {
                File(volume, "dir").mkdirs()

                assertThrows<McpToolException.ActionFailed> { writer.write(path("a.bin"), ByteArray(1024 * 1024 + 1)) }
                assertThrows<McpToolException.ActionFailed> { writer.write(path("dir"), byteArrayOf(1)) }
            }

        @Test
        fun `write refuses a path outside shared storage`() =
            runTest {
                assertThrows<McpToolException.PermissionDenied> {
                    writer.write(File(tempDir, "outside.txt").path, byteArrayOf(1))
                }
                assertFalse(File(tempDir, "outside.txt").exists())
            }

        @Test
        fun `append adds to an existing file and refuses a missing one`() =
            runTest {
                file("a.txt", "ab")

                val size = writer.append(path("a.txt"), "cd".toByteArray())

                assertEquals(4L, size)
                assertEquals("abcd", File(volume, "a.txt").readText())
                assertThrows<McpToolException.ActionFailed> { writer.append(path("missing.txt"), byteArrayOf(1)) }
            }

        @Test
        fun `append refuses to grow a file over the size limit`() =
            runTest {
                file("a.txt", "x".repeat(1024 * 1024))

                assertThrows<McpToolException.ActionFailed> { writer.append(path("a.txt"), byteArrayOf(1)) }
            }

        @Test
        fun `makeDirectory creates, reports an existing folder and refuses a file`() =
            runTest {
                file("a.txt")

                assertTrue(writer.makeDirectory(path("x/y")))
                assertFalse(writer.makeDirectory(path("x/y")))
                assertThrows<McpToolException.ActionFailed> { writer.makeDirectory(path("a.txt")) }
            }
    }

    @Nested
    @DisplayName("Copying, moving, deleting")
    inner class TransferTests {
        @Test
        fun `copy copies a folder tree and refuses an existing destination without overwrite`() =
            runTest {
                file("src/a.txt", "a")
                file("src/sub/b.txt", "b")

                val result = writer.copy(path("src"), path("dst/copy"), overwrite = false)

                assertEquals(4, result.copied)
                assertEquals("b", File(volume, "dst/copy/sub/b.txt").readText())
                assertThrows<McpToolException.ActionFailed> { writer.copy(path("src"), path("dst/copy"), false) }
            }

        @Test
        fun `copy with overwrite replaces an existing file`() =
            runTest {
                file("a.txt", "new")
                file("b.txt", "old")

                writer.copy(path("a.txt"), path("b.txt"), overwrite = true)

                assertEquals("new", File(volume, "b.txt").readText())
            }

        @Test
        fun `copy refuses a destination inside the source`() =
            runTest {
                file("src/a.txt")

                assertThrows<McpToolException.InvalidParams> { writer.copy(path("src"), path("src/inner"), false) }
            }

        @Test
        fun `move renames and refuses a volume root`() =
            runTest {
                file("a.txt", "a")

                val moved = writer.move(path("a.txt"), path("dir/b.txt"), overwrite = false)

                assertEquals(path("dir/b.txt"), moved)
                assertFalse(File(volume, "a.txt").exists())
                assertThrows<McpToolException.InvalidParams> { writer.move(volume.path, path("elsewhere"), false) }
            }

        @Test
        fun `delete removes a file and refuses a folder with entries unless recursive`() =
            runTest {
                file("a.txt")
                file("dir/b.txt")
                file("dir/sub/c.txt")

                assertEquals(1, writer.delete(path("a.txt"), recursive = false))
                assertThrows<McpToolException.ActionFailed> { writer.delete(path("dir"), recursive = false) }
                assertEquals(4, writer.delete(path("dir"), recursive = true))
                assertFalse(File(volume, "dir").exists())
            }

        @Test
        fun `delete refuses a volume root and a missing path`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { writer.delete(volume.path, recursive = true) }
                assertThrows<McpToolException.ActionFailed> { writer.delete(path("missing"), recursive = false) }
                assertTrue(volume.exists())
            }
    }
}
