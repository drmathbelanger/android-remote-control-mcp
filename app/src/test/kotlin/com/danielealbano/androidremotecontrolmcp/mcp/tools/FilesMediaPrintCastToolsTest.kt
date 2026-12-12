package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.FileInfo
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.media.MediaItem
import com.danielealbano.androidremotecontrolmcp.services.media.MediaKind
import com.danielealbano.androidremotecontrolmcp.services.media.MediaLibrary
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.MediaRouteController
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.MediaRouteInfo
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.OutputSwitcherOutcome
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.RouteSelection
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.RouteSelectionOutcome
import com.danielealbano.androidremotecontrolmcp.services.printing.PrintKind
import com.danielealbano.androidremotecontrolmcp.services.printing.PrintLauncher
import com.danielealbano.androidremotecontrolmcp.services.printing.PrintRequest
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileReader
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedPathStat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private const val PDF = "/storage/emulated/0/Download/My Report.pdf"
private const val SWITCHER = "output_switcher"

private fun stat(
    path: String,
    isFile: Boolean = true,
): SharedPathStat =
    SharedPathStat(
        entry = FileInfo(path.substringAfterLast('/'), path, !isFile, 10L, null, null),
        isFile = isFile,
        readable = true,
        writable = true,
        hidden = false,
        childCount = null,
        volumeRoot = "/storage/emulated/0",
    )

private fun media(
    id: Long,
    kind: MediaKind,
    mimeType: String,
): MediaItem =
    MediaItem(
        id = id,
        kind = kind,
        uri = "content://media/external/x/$id",
        displayName = "item$id",
        mimeType = mimeType,
        sizeBytes = 1L,
        dateTakenMs = null,
        dateModifiedMs = null,
        width = null,
        height = null,
        durationMs = null,
        album = null,
        relativePath = null,
        volume = null,
    )

@DisplayName("Print and cast tools")
class FilesMediaPrintCastToolsTest {
    @Nested
    @DisplayName("print_file")
    inner class PrintTests {
        private val reader = mockk<SharedFileReader>()
        private val library = mockk<MediaLibrary>()
        private val launcher = mockk<PrintLauncher>()
        private val request = slot<PrintRequest>()
        private val handler = PrintFileHandler(reader, library, launcher)

        @BeforeEach
        fun setUp() {
            every { launcher.isPrintingSupported() } returns true
            every { launcher.launch(capture(request)) } just runs
        }

        @Test
        fun `opens the print screen for a PDF path and says nothing is printed yet`() =
            runTest {
                coEvery { reader.stat(PDF) } returns stat(PDF)

                val result = handler.execute(toolArgs("path" to PDF))

                assertEquals(PrintKind.PDF, request.captured.kind)
                assertEquals("file:/storage/emulated/0/Download/My%20Report.pdf", request.captured.uri)
                assertEquals("My Report.pdf", request.captured.jobName)
                assertTrue(result.firstText().contains("print screen"))
                assertTrue(result.firstText().contains("Nothing prints"))
            }

        @Test
        fun `opens the print screen for a gallery image`() =
            runTest {
                coEvery { library.find(5) } returns media(5, MediaKind.IMAGE, "image/jpeg")

                handler.execute(toolArgs("media_id" to 5))

                assertEquals(PrintKind.IMAGE, request.captured.kind)
                assertEquals("content://media/external/x/5", request.captured.uri)
            }

        @Test
        fun `refuses what cannot print, and needs exactly one source`() =
            runTest {
                coEvery { reader.stat("/x/movie.mp4") } returns stat("/x/movie.mp4")
                coEvery { reader.stat("/x/dir") } returns stat("/x/dir", isFile = false)
                coEvery { library.find(6) } returns media(6, MediaKind.VIDEO, "video/mp4")
                coEvery { library.find(7) } returns null

                assertThrows<McpToolException.InvalidParams> { handler.execute(toolArgs("path" to "/x/movie.mp4")) }
                assertThrows<McpToolException.ActionFailed> { handler.execute(toolArgs("path" to "/x/dir")) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(toolArgs("media_id" to 6)) }
                assertThrows<McpToolException.ActionFailed> { handler.execute(toolArgs("media_id" to 7)) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(toolArgs("path" to PDF, "media_id" to 5))
                }
                verify(exactly = 0) { launcher.launch(any()) }
            }

        @Test
        fun `fails on a device without printing`() =
            runTest {
                every { launcher.isPrintingSupported() } returns false

                assertThrows<McpToolException.ActionFailed> { handler.execute(toolArgs("path" to PDF)) }
                coVerify(exactly = 0) { reader.stat(any()) }
            }
    }

    @Nested
    @DisplayName("media routes")
    inner class RouteTests {
        private val routes = mockk<MediaRouteController>()

        @Test
        fun `list_media_routes scans for the asked time and lists the routes`() =
            runTest {
                val tv =
                    MediaRouteInfo(
                        "tv-1",
                        "Living room TV",
                        null,
                        "remote_tv",
                        listOf("android.media.route.feature.REMOTE_PLAYBACK"),
                        "disconnected",
                        false,
                        false,
                        null,
                        null,
                    )
                coEvery { routes.listRoutes(1500) } returns listOf(tv)

                val json = ListMediaRoutesHandler(routes).execute(toolArgs("scan_ms" to 1500)).untrustedJson()
                val first = json.getValue("routes").jsonArray[0].jsonObject

                assertEquals("Living room TV", first["name"]?.jsonPrimitive?.content)
                assertEquals(false, first["system_route"]?.jsonPrimitive?.boolean)
                assertThrows<McpToolException.InvalidParams> {
                    ListMediaRoutesHandler(routes).execute(toolArgs("scan_ms" to 10_001))
                }
            }

        @Test
        fun `select_media_route reports each outcome`() =
            runTest {
                val handler = SelectMediaRouteHandler(routes)
                coEvery { routes.selectRoute("a", 3000, 5000) } returns
                    RouteSelection(RouteSelectionOutcome.TRANSFERRED, "Speaker")
                coEvery { routes.selectRoute("b", 3000, 5000) } returns
                    RouteSelection(RouteSelectionOutcome.NO_ANSWER, "TV")
                coEvery { routes.selectRoute("c", 3000, 5000) } returns
                    RouteSelection(RouteSelectionOutcome.NOT_FOUND, null)

                val moved = handler.execute(toolArgs("route_id" to "a"))
                val unanswered = handler.execute(toolArgs("route_id" to "b"))

                assertTrue(moved.firstText().contains("moved this app's media to 'Speaker'"))
                assertTrue(unanswered.firstText().contains("open_cast_settings"))
                assertThrows<McpToolException.ActionFailed> { handler.execute(toolArgs("route_id" to "c")) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(toolArgs("route_id" to " ")) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(toolArgs("route_id" to "a", "timeout_ms" to 100))
                }
            }

        @Test
        fun `open_cast_settings opens the asked screen and fails when it cannot`() =
            runTest {
                val handler = OpenCastSettingsHandler(routes)
                every { routes.openCastSettings() } returns false
                coEvery { routes.openOutputSwitcher() } returns OutputSwitcherOutcome.SHOWN

                val opened = handler.execute(toolArgs("screen" to SWITCHER))

                assertTrue(opened.firstText().contains("output_switcher screen is open"))
                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }
                assertTrue(error.message.orEmpty().contains("try screen: output_switcher"))
                assertThrows<McpToolException.InvalidParams> { handler.execute(toolArgs("screen" to "bluetooth")) }
            }

        @Test
        fun `the output switcher names Android 14 only when the device is older`() =
            runTest {
                val handler = OpenCastSettingsHandler(routes)
                coEvery { routes.openOutputSwitcher() } returns OutputSwitcherOutcome.UNSUPPORTED

                val error =
                    assertThrows<McpToolException.ActionFailed> { handler.execute(toolArgs("screen" to SWITCHER)) }

                assertTrue(error.message.orEmpty().contains("Android 14 or later"))
            }

        @Test
        fun `the output switcher gives the real reason on Android 14 and later`() =
            runTest {
                val handler = OpenCastSettingsHandler(routes)
                val reasons =
                    mapOf(
                        OutputSwitcherOutcome.NOT_STARTED to "only for an app in the foreground",
                        OutputSwitcherOutcome.REFUSED to "although the app's activity was in the foreground",
                    )

                for ((outcome, reason) in reasons) {
                    coEvery { routes.openOutputSwitcher() } returns outcome
                    val error =
                        assertThrows<McpToolException.ActionFailed> { handler.execute(toolArgs("screen" to SWITCHER)) }
                    val message = error.message.orEmpty()
                    assertTrue(message.contains(reason), message)
                    assertFalse(message.contains("Android 14"), message)
                }
            }
    }
}
