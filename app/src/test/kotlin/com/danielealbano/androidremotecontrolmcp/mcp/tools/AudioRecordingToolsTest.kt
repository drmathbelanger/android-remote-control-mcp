package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioRecorder
import com.danielealbano.androidremotecontrolmcp.services.audio.RecordingFormat
import com.danielealbano.androidremotecontrolmcp.services.audio.RecordingRequest
import com.danielealbano.androidremotecontrolmcp.services.audio.RecordingSource
import com.danielealbano.androidremotecontrolmcp.services.audio.RecordingStatus
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Audio recording tools")
class AudioRecordingToolsTest {
    private lateinit var recorder: AudioRecorder
    private val request = RecordingRequest("music", "memo.m4a", RecordingFormat.M4A, RecordingSource.MIC, 300_000L)
    private val recording = RecordingStatus("recording", request, 500L, false, null, null, null)

    @BeforeEach
    fun setUp() {
        recorder = mockk()
    }

    @Nested
    @DisplayName("start_audio_recording")
    inner class StartAudioRecording {
        private val started = slot<RecordingRequest>()

        @Test
        fun `starts with the defaults`() =
            runTest {
                coEvery { recorder.start(capture(started)) } returns recording
                val arguments =
                    buildJsonObject {
                        put("location_id", "music")
                        put("path", "memo.m4a")
                    }

                val json = StartAudioRecordingHandler(recorder).execute(arguments).audioText().audioJson()

                assertEquals(request, started.captured)
                assertEquals("recording", json["state"]?.jsonPrimitive?.content)
                assertEquals(300, json["max_duration_seconds"]?.jsonPrimitive?.int)
                assertNull(json["warning"])
            }

        @Test
        fun `passes the format, source and maximum duration`() =
            runTest {
                coEvery { recorder.start(capture(started)) } returns recording
                val arguments =
                    buildJsonObject {
                        put("location_id", "music")
                        put("path", "memo.ogg")
                        put("format", "ogg")
                        put("source", "voice_recognition")
                        put("max_duration_seconds", 60)
                    }

                StartAudioRecordingHandler(recorder).execute(arguments)

                assertEquals(RecordingFormat.OGG, started.captured.format)
                assertEquals(RecordingSource.VOICE_RECOGNITION, started.captured.source)
                assertEquals(60_000L, started.captured.maxDurationMs)
            }

        @Test
        fun `warns when Android feeds the recording silence`() =
            runTest {
                coEvery { recorder.start(any()) } returns recording.copy(silenced = true)
                val arguments =
                    buildJsonObject {
                        put("location_id", "music")
                        put("path", "memo.m4a")
                    }

                val json = StartAudioRecordingHandler(recorder).execute(arguments).audioText().audioJson()

                assertEquals("true", json["silenced"]?.jsonPrimitive?.content)
                assertEquals(true, json["warning"]?.jsonPrimitive?.content?.contains("silence"))
            }

        @Test
        fun `refuses a missing file, an unknown format and a duration out of range`() =
            runTest {
                val handler = StartAudioRecordingHandler(recorder)
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(buildJsonObject { put("location_id", "music") })
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(
                        buildJsonObject {
                            put("location_id", "music")
                            put("path", "memo.wav")
                            put("format", "wav")
                        },
                    )
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(
                        buildJsonObject {
                            put("location_id", "music")
                            put("path", "memo.m4a")
                            put("max_duration_seconds", 3_601)
                        },
                    )
                }
            }

        @Test
        fun `passes on the missing microphone permission and a recording already running`() =
            runTest {
                val arguments =
                    buildJsonObject {
                        put("location_id", "music")
                        put("path", "memo.m4a")
                    }
                coEvery { recorder.start(any()) } throws McpToolException.PermissionDenied("RECORD_AUDIO")
                assertThrows<McpToolException.PermissionDenied> {
                    StartAudioRecordingHandler(recorder).execute(arguments)
                }

                coEvery { recorder.start(any()) } throws McpToolException.ActionFailed("A recording is already running")
                assertThrows<McpToolException.ActionFailed> { StartAudioRecordingHandler(recorder).execute(arguments) }
            }
    }

    @Test
    fun `stop_audio_recording returns the final state, or says none ran`() =
        runTest {
            val stopped = recording.copy(state = "stopped", stopReason = "requested", fileSizeBytes = 2_048L)
            every { recorder.stop() } returnsMany listOf(stopped, null)

            val json = StopAudioRecordingHandler(recorder).execute(null).audioText().audioJson()
            assertEquals("requested", json["stop_reason"]?.jsonPrimitive?.content)
            assertEquals(2_048, json["file_size_bytes"]?.jsonPrimitive?.int)
            assertEquals("No recording was running", StopAudioRecordingHandler(recorder).execute(null).audioText())
        }

    @Test
    fun `get_audio_recording_state returns the recording, or idle`() =
        runTest {
            every { recorder.status() } returnsMany listOf(recording, null)

            val json = GetAudioRecordingStateHandler(recorder).execute(null).audioText().audioJson()
            assertEquals("recording", json["state"]?.jsonPrimitive?.content)
            val idle = GetAudioRecordingStateHandler(recorder).execute(null).audioText().audioJson()
            assertEquals("idle", idle["state"]?.jsonPrimitive?.content)
        }
}
