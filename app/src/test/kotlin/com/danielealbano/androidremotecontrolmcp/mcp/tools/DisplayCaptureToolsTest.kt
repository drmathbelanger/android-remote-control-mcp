package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.graphics.Bitmap
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingRequest
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingState
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingStatus
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenshotFileFormat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Display capture tools")
class DisplayCaptureToolsTest {
    private val t = DisplayToolsTestDeps()

    private fun fileArgs(extra: Map<String, Any> = emptyMap()): JsonObject =
        buildJsonObject {
            put("location_id", "loc")
            put("path", "shots/a.png")
            extra.forEach { (key, value) ->
                when (value) {
                    is Int -> put(key, value)
                    else -> put(key, value.toString())
                }
            }
        }

    @Nested
    @DisplayName("save_screenshot")
    inner class SaveScreenshot {
        private val handler = SaveScreenshotHandler(t.deps)
        private val bitmap = mockk<Bitmap>(relaxed = true)

        @BeforeEach
        fun setUp() {
            every { t.screenCapture.isScreenCaptureAvailable() } returns true
            coEvery { t.screenCapture.captureScreenshotBitmap(null, null) } returns Result.success(bitmap)
            coEvery { t.masker.mask(bitmap) } returns bitmap
            every { bitmap.width } returns 1080
            every { bitmap.height } returns 2400
        }

        @Test
        fun `writes the screenshot as PNG by default and recycles it`() =
            runTest {
                coEvery { t.writer.write("loc", "shots/a.png", bitmap, ScreenshotFileFormat.PNG, 90) } returns 1234L

                val text = displayTextOf(handler.execute(fileArgs()))

                assertEquals("Screenshot saved: shots/a.png (1080x2400, 1234 bytes)", text)
                verify(exactly = 1) { bitmap.recycle() }
            }

        @Test
        fun `writes JPEG at the given quality`() =
            runTest {
                coEvery { t.writer.write(any(), any(), any(), any(), any()) } returns 10L

                handler.execute(fileArgs(mapOf("format" to "JPEG", "quality" to 50)))

                coVerify { t.writer.write("loc", "shots/a.png", bitmap, ScreenshotFileFormat.JPEG, 50) }
            }

        @Test
        fun `writes the Privacy Mode masked copy and recycles both bitmaps`() =
            runTest {
                val masked = mockk<Bitmap>(relaxed = true)
                coEvery { t.masker.mask(bitmap) } returns masked
                val written = slot<Bitmap>()
                coEvery { t.writer.write(any(), any(), capture(written), any(), any()) } returns 10L

                handler.execute(fileArgs())

                assertTrue(written.captured === masked)
                verify(exactly = 1) { masked.recycle() }
                verify(exactly = 1) { bitmap.recycle() }
            }

        @Test
        fun `recycles the bitmap when the write fails`() =
            runTest {
                coEvery { t.writer.write(any(), any(), any(), any(), any()) } throws
                    McpToolException.ActionFailed("disk full")

                assertThrows<McpToolException.ActionFailed> { handler.execute(fileArgs()) }
                verify(exactly = 1) { bitmap.recycle() }
            }

        @Test
        fun `asks for the accessibility service when capture is unavailable`() =
            runTest {
                every { t.screenCapture.isScreenCaptureAvailable() } returns false

                assertThrows<McpToolException.PermissionDenied> { handler.execute(fileArgs()) }
            }

        @Test
        fun `fails when the capture fails`() =
            runTest {
                coEvery { t.screenCapture.captureScreenshotBitmap(null, null) } returns
                    Result.failure(IllegalStateException("timed out"))

                assertThrows<McpToolException.ActionFailed> { handler.execute(fileArgs()) }
            }

        @Test
        fun `rejects a bad format, quality or missing path`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(fileArgs(mapOf("format" to "gif"))) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(fileArgs(mapOf("quality" to 0))) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(buildJsonObject { put("location_id", "loc") })
                }
            }
    }

    @Nested
    @DisplayName("screen recording")
    inner class ScreenRecording {
        private val recording =
            ScreenRecordingStatus(
                ScreenRecordingState.RECORDING,
                locationId = "loc",
                path = "rec/a.mp4",
                width = 720,
                height = 1600,
            )

        @Test
        fun `starts a recording with the defaults`() =
            runTest {
                val request = slot<ScreenRecordingRequest>()
                coEvery { t.recording.start(capture(request)) } returns recording

                val text = displayTextOf(StartScreenRecordingHandler(t.deps).execute(fileArgs()))

                assertTrue(text.contains("\"state\":\"recording\""))
                assertEquals(300, request.captured.maxDurationSeconds)
                assertEquals(1280, request.captured.maxDimension)
            }

        @Test
        fun `warns when the screen is off at the start`() =
            runTest {
                t.givenState(interactive = false)
                coEvery { t.recording.start(any()) } returns recording

                val text = displayTextOf(StartScreenRecordingHandler(t.deps).execute(fileArgs()))

                assertTrue(text.startsWith(SCREEN_OFF_WARNING), text)
                assertTrue(text.contains("\"state\":\"recording\""))
            }

        @Test
        fun `does not warn when the screen is on`() =
            runTest {
                coEvery { t.recording.start(any()) } returns recording

                val text = displayTextOf(StartScreenRecordingHandler(t.deps).execute(fileArgs()))

                assertFalse(text.contains(SCREEN_OFF_WARNING))
            }

        @Test
        fun `tells how to answer the consent dialog while it waits`() =
            runTest {
                val waiting = recording.copy(state = ScreenRecordingState.AWAITING_CONSENT)
                coEvery { t.recording.start(any()) } returns waiting

                val text = displayTextOf(StartScreenRecordingHandler(t.deps).execute(fileArgs()))

                assertTrue(text.contains(CONSENT_HINT))
            }

        @Test
        fun `fails when a recording is already busy`() =
            runTest {
                coEvery { t.recording.start(any()) } throws IllegalStateException("already recording")

                val error =
                    assertThrows<McpToolException.ActionFailed> {
                        StartScreenRecordingHandler(t.deps).execute(fileArgs())
                    }

                assertTrue(error.message!!.contains("stop_screen_recording"))
            }

        @Test
        fun `rejects limits out of range`() =
            runTest {
                val handler = StartScreenRecordingHandler(t.deps)

                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(fileArgs(mapOf("max_duration_seconds" to 0)))
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(fileArgs(mapOf("max_dimension" to 100)))
                }
            }

        @Test
        fun `stops the recording and returns its file`() =
            runTest {
                coEvery { t.recording.stop() } returns
                    recording.copy(state = ScreenRecordingState.FINISHED, durationMs = 4_000L, sizeBytes = 99L)

                val text = displayTextOf(StopScreenRecordingHandler(t.deps).execute(null))

                assertTrue(text.contains("\"state\":\"finished\""))
                assertTrue(text.contains("\"size_bytes\":99"))
                assertFalse(text.contains(CONSENT_HINT))
            }

        @Test
        fun `fails to stop when nothing records`() =
            runTest {
                coEvery { t.recording.stop() } throws IllegalStateException("No screen recording is in progress")

                assertThrows<McpToolException.ActionFailed> { StopScreenRecordingHandler(t.deps).execute(null) }
            }

        @Test
        fun `reports the last recording state`() =
            runTest {
                every { t.recording.status() } returns
                    ScreenRecordingStatus(ScreenRecordingState.FAILED, error = "refused")

                val text = displayTextOf(GetScreenRecordingStateHandler(t.deps).execute(null))

                assertTrue(text.contains("\"state\":\"failed\""))
                assertTrue(text.contains("\"error\":\"refused\""))
            }
    }
}
