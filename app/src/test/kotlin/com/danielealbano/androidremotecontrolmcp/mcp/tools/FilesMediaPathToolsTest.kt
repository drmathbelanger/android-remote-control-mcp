package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.FileInfo
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedBytesChunk
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedCopyResult
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedEntryType
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileReader
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileWriter
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedSearchRequest
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedSearchResult
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedStorageAccess
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedStorageVolume
import com.danielealbano.androidremotecontrolmcp.services.storage.FileListResult
import com.danielealbano.androidremotecontrolmcp.services.storage.FileReadResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private const val DIR = "/storage/emulated/0/Download"
private const val FILE = "$DIR/a.txt"

private fun info(name: String): FileInfo = FileInfo(name, "$DIR/$name", false, 3L, 1000L, "text/plain")

@DisplayName("Storage path tools")
class FilesMediaPathToolsTest {
    private val reader = mockk<SharedFileReader>()
    private val writer = mockk<SharedFileWriter>()

    @Nested
    @DisplayName("get_all_files_access_status")
    inner class StatusTests {
        @Test
        fun `reports the grant, the adb command and the volumes`() {
            val access = mockk<SharedStorageAccess>()
            every { access.isAllFilesAccessGranted() } returns false
            every { access.packageName } returns "com.example.app"
            every { access.volumes() } returns listOf(SharedStorageVolume("/storage/AB-CD", "SD", false, true, false))

            val json = GetAllFilesAccessStatusHandler(access).execute().untrustedJson()

            assertEquals(false, json["granted"]?.jsonPrimitive?.boolean)
            assertEquals(
                "adb shell appops set com.example.app MANAGE_EXTERNAL_STORAGE allow",
                json["grant_command"]?.jsonPrimitive?.content,
            )
            val volume = json.getValue("volumes").jsonArray[0].jsonObject
            assertEquals("/storage/AB-CD", volume["path"]?.jsonPrimitive?.content)
            assertEquals(true, volume["removable"]?.jsonPrimitive?.boolean)
        }
    }

    @Nested
    @DisplayName("list_path")
    inner class ListTests {
        @Test
        fun `passes the page and returns the entries`() =
            runTest {
                coEvery { reader.list(DIR, 5, 10) } returns FileListResult(listOf(info("a.txt")), 6, false)

                val result = ListPathHandler(reader).execute(toolArgs("path" to DIR, "offset" to 5, "limit" to 10))
                val json = result.untrustedJson()

                assertEquals("a.txt", json.getValue("files").jsonArray[0].jsonObject["name"]?.jsonPrimitive?.content)
                assertEquals(6L, json["total_count"]?.jsonPrimitive?.long)
            }

        @Test
        fun `refuses a limit out of range and a missing path`() =
            runTest {
                val handler = ListPathHandler(reader)

                assertThrows<McpToolException.InvalidParams> { handler.execute(toolArgs("path" to DIR, "limit" to 0)) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(toolArgs("path" to DIR, "limit" to 201))
                }
                assertThrows<McpToolException.InvalidParams> { handler.execute(toolArgs("offset" to 0)) }
            }

        @Test
        fun `lets the refusal of the reader through`() =
            runTest {
                coEvery { reader.list(any(), any(), any()) } throws McpToolException.PermissionDenied("no access")

                assertThrows<McpToolException.PermissionDenied> {
                    ListPathHandler(reader).execute(toolArgs("path" to DIR))
                }
            }
    }

    @Nested
    @DisplayName("read_path")
    inner class ReadTests {
        @Test
        fun `text mode numbers the lines and says where to go on`() =
            runTest {
                coEvery { reader.readText(FILE, 2, 2) } returns FileReadResult("b\nc", 5, true, 2, 3)

                val result = ReadPathHandler(reader).execute(toolArgs("path" to FILE, "offset" to 2, "limit" to 2))
                val text = stripUntrustedWarning(result.firstText())

                assertTrue(text.startsWith("2| b\n3| c"))
                assertTrue(text.contains("Use offset=4"))
            }

        @Test
        fun `base64 mode returns a chunk`() =
            runTest {
                coEvery { reader.readBytes(FILE, 4, 2) } returns SharedBytesChunk("AQI=", 4, 2, 10)
                val arguments = toolArgs("path" to FILE, "encoding" to "base64", "byte_offset" to 4, "byte_count" to 2)

                val json = ReadPathHandler(reader).execute(arguments).untrustedJson()

                assertEquals("AQI=", json["base64"]?.jsonPrimitive?.content)
                assertEquals(true, json["has_more"]?.jsonPrimitive?.boolean)
            }

        @Test
        fun `refuses an unknown encoding, a negative byte offset and a byte count over the limit`() =
            runTest {
                val handler = ReadPathHandler(reader)
                val tooMany = SharedFileReader.MAX_READ_BYTES + 1

                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(toolArgs("path" to FILE, "encoding" to "hex"))
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(toolArgs("path" to FILE, "encoding" to "base64", "byte_offset" to -1))
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(toolArgs("path" to FILE, "encoding" to "base64", "byte_count" to tooMany))
                }
            }
    }

    @Nested
    @DisplayName("search_paths")
    inner class SearchTests {
        @Test
        fun `passes the pattern, type and depth, with defaults`() =
            runTest {
                val request = slot<SharedSearchRequest>()
                val found = SharedSearchResult(listOf(info("a.pdf")), hasMore = false, scanTruncated = true)
                coEvery { reader.search(capture(request)) } returns found

                val json = SearchPathsHandler(reader).execute(toolArgs("path" to DIR, "type" to "file")).untrustedJson()

                assertEquals("*", request.captured.namePattern)
                assertEquals(SharedEntryType.FILE, request.captured.type)
                assertEquals(8, request.captured.maxDepth)
                assertEquals(true, json["scan_truncated"]?.jsonPrimitive?.boolean)
            }

        @Test
        fun `refuses an unknown type and a depth out of range`() =
            runTest {
                val handler = SearchPathsHandler(reader)

                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(toolArgs("path" to DIR, "type" to "link"))
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(toolArgs("path" to DIR, "max_depth" to 33))
                }
            }
    }

    @Nested
    @DisplayName("write tools")
    inner class WriteTests {
        @Test
        fun `write_path writes UTF-8 text by default and Base64 when asked`() =
            runTest {
                val bytes = slot<ByteArray>()
                coEvery { writer.write(any(), capture(bytes)) } returns FILE
                val handler = WritePathHandler(writer)

                handler.execute(toolArgs("path" to FILE, "content" to "é"))
                assertArrayEquals("é".toByteArray(Charsets.UTF_8), bytes.captured)
                val result = handler.execute(toolArgs("path" to FILE, "content" to "AQI=", "encoding" to "base64"))

                assertArrayEquals(byteArrayOf(1, 2), bytes.captured)
                assertTrue(result.firstText().contains("File written successfully"))
            }

        @Test
        fun `write_path refuses invalid Base64 and a missing content`() =
            runTest {
                val handler = WritePathHandler(writer)

                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(toolArgs("path" to FILE, "content" to "!!", "encoding" to "base64"))
                }
                assertThrows<McpToolException.InvalidParams> { handler.execute(toolArgs("path" to FILE)) }
                coVerify(exactly = 0) { writer.write(any(), any()) }
            }

        @Test
        fun `append_path reports the new size`() =
            runTest {
                coEvery { writer.append(FILE, any()) } returns 12L

                val result = AppendPathHandler(writer).execute(toolArgs("path" to FILE, "content" to "more"))

                assertTrue(result.firstText().contains("12 bytes"))
            }

        @Test
        fun `copy_path and move_path pass the overwrite flag`() =
            runTest {
                coEvery { writer.copy("/s", "/d", true) } returns SharedCopyResult(3, 1)
                coEvery { writer.move("/s", "/d", false) } returns "/d"

                val copyArgs = toolArgs("source" to "/s", "destination" to "/d", "overwrite" to true)
                val copied = CopyPathHandler(writer).execute(copyArgs)
                val moved = MovePathHandler(writer).execute(toolArgs("source" to "/s", "destination" to "/d"))

                assertTrue(copied.firstText().contains("Copied 3 entries"))
                assertTrue(copied.firstText().contains("1 symbolic link"))
                assertTrue(moved.firstText().contains("Moved /s to /d"))
            }

        @Test
        fun `copy_path needs a destination`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    CopyPathHandler(writer).execute(toolArgs("source" to "/s"))
                }
            }

        @Test
        fun `delete_path is not recursive unless asked`() =
            runTest {
                coEvery { writer.delete("/d", false) } returns 1
                coEvery { writer.delete("/d", true) } returns 5
                val handler = DeletePathHandler(writer)

                assertTrue(handler.execute(toolArgs("path" to "/d")).firstText().contains("1 entry"))
                val recursive = handler.execute(toolArgs("path" to "/d", "recursive" to true))
                assertTrue(recursive.firstText().contains("5 entries"))
            }

        @Test
        fun `make_directory says whether it created the folder`() =
            runTest {
                coEvery { writer.makeDirectory("/new") } returns true
                coEvery { writer.makeDirectory("/old") } returns false
                val handler = MakeDirectoryHandler(writer)

                assertTrue(handler.execute(toolArgs("path" to "/new")).firstText().contains("Folder created"))
                assertTrue(handler.execute(toolArgs("path" to "/old")).firstText().contains("already exists"))
            }
    }
}
