package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioController
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioOutput
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioState
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioStream
import com.danielealbano.androidremotecontrolmcp.services.audio.DndMode
import com.danielealbano.androidremotecontrolmcp.services.audio.DndState
import com.danielealbano.androidremotecontrolmcp.services.audio.RingerMode
import com.danielealbano.androidremotecontrolmcp.services.audio.StreamVolume
import com.danielealbano.androidremotecontrolmcp.services.audio.VolumeDirection
import com.danielealbano.androidremotecontrolmcp.testutil.PrivacyToolTestDoubles
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Audio volume tools")
class AudioVolumeToolsTest {
    private lateinit var audio: AudioController
    private val music = StreamVolume(AudioStream.MUSIC, current = 5, min = 0, max = 15, muted = false)

    // What the phone reports for each stream; a stubbed change updates it like Android would
    private val volumes = mutableMapOf<AudioStream, StreamVolume>()

    @BeforeEach
    fun setUp() {
        audio = mockk()
        AudioStream.entries.forEach { volumes[it] = music.copy(stream = it) }
        every { audio.streamVolume(any()) } answers { volumes.getValue(firstArg()) }
    }

    @Nested
    @DisplayName("get_audio_state")
    inner class GetAudioState {
        @Test
        fun `returns the state as untrusted JSON`() =
            runTest {
                every { audio.state() } returns
                    AudioState(
                        streams = listOf(music),
                        ringerMode = RingerMode.VIBRATE,
                        dnd = DndState(DndMode.PRIORITY, accessGranted = true),
                        musicActive = true,
                        audioMode = "normal",
                        volumeFixed = false,
                        outputs = listOf(AudioOutput("bluetooth_a2dp", "Headset")),
                    )

                val handler = GetAudioStateHandler(audio, PrivacyToolTestDoubles.passthroughGate())

                val text = handler.execute(null).audioText()

                assertTrue(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
                val json = text.audioJson()
                assertEquals("vibrate", json["ringer_mode"]?.jsonPrimitive?.content)
                assertEquals("priority", json["do_not_disturb"]?.jsonPrimitive?.content)
                val stream = json["streams"]!!.jsonArray[0].jsonObject
                assertEquals("music", stream["stream"]?.jsonPrimitive?.content)
                assertEquals(33, stream["percent"]?.jsonPrimitive?.int)
                val output = json["outputs"]!!.jsonArray[0].jsonObject
                assertEquals("Headset", output["name"]?.jsonPrimitive?.content)
            }

        @Test
        fun `reports unknown modes`() =
            runTest {
                every { audio.state() } returns
                    AudioState(emptyList(), null, DndState(null, false), false, "unknown", true, emptyList())

                val handler = GetAudioStateHandler(audio, PrivacyToolTestDoubles.passthroughGate())

                val json = handler.execute(null).audioText().audioJson()

                assertEquals("unknown", json["ringer_mode"]?.jsonPrimitive?.content)
                assertEquals("unknown", json["do_not_disturb"]?.jsonPrimitive?.content)
            }
    }

    @Nested
    @DisplayName("set_volume")
    inner class SetVolume {
        @Test
        fun `sets a level`() =
            runTest {
                every { audio.setVolume(AudioStream.MUSIC, 9, false) } returns music.copy(current = 9)

                val arguments =
                    buildJsonObject {
                        put("stream", "music")
                        put("level", 9)
                    }

                val json = SetVolumeHandler(audio).execute(arguments).audioText().audioJson()

                assertEquals(9, json["volume"]?.jsonPrimitive?.int)
                assertEquals(9, json["requested"]?.jsonPrimitive?.int)
                assertEquals(0, json["also_changed"]!!.jsonArray.size)
            }

        @Test
        fun `turns a percent into an index of the range, showing the panel when asked`() =
            runTest {
                every { audio.setVolume(AudioStream.MUSIC, 8, true) } returns music.copy(current = 8)

                SetVolumeHandler(audio).execute(
                    buildJsonObject {
                        put("stream", "music")
                        put("percent", 50)
                        put("show_ui", true)
                    },
                )

                verify { audio.setVolume(AudioStream.MUSIC, 8, true) }
            }

        @Test
        fun `refuses both level and percent, or neither`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    SetVolumeHandler(audio).execute(buildJsonObject { put("stream", "music") })
                }
                assertThrows<McpToolException.InvalidParams> {
                    SetVolumeHandler(audio).execute(
                        buildJsonObject {
                            put("stream", "music")
                            put("level", 1)
                            put("percent", 1)
                        },
                    )
                }
            }

        @Test
        fun `refuses a level outside the stream's range and a percent over 100`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    SetVolumeHandler(audio).execute(
                        buildJsonObject {
                            put("stream", "music")
                            put("level", 16)
                        },
                    )
                }
                assertThrows<McpToolException.InvalidParams> {
                    SetVolumeHandler(audio).execute(
                        buildJsonObject {
                            put("stream", "music")
                            put("percent", 101)
                        },
                    )
                }
            }

        @Test
        fun `refuses an unknown or missing stream`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    SetVolumeHandler(audio).execute(buildJsonObject { put("level", 1) })
                }
                assertThrows<McpToolException.InvalidParams> {
                    SetVolumeHandler(audio).execute(
                        buildJsonObject {
                            put("stream", "bass")
                            put("level", 1)
                        },
                    )
                }
            }

        @Test
        fun `passes on the missing Do Not Disturb access`() =
            runTest {
                every { audio.setVolume(AudioStream.RING, 0, false) } throws
                    McpToolException.PermissionDenied("Do Not Disturb access is not granted")

                assertThrows<McpToolException.PermissionDenied> {
                    SetVolumeHandler(audio).execute(
                        buildJsonObject {
                            put("stream", "ring")
                            put("level", 0)
                        },
                    )
                }
            }
    }

    @Nested
    @DisplayName("streams Android moves along")
    inner class AlsoChanged {
        @Test
        fun `set_volume names the other streams that moved, with their previous level`() =
            runTest {
                every { audio.setVolume(AudioStream.ACCESSIBILITY, 12, false) } answers {
                    // On a Pixel the accessibility stream is an alias of music: Android moves both
                    volumes[AudioStream.ACCESSIBILITY] = music.copy(stream = AudioStream.ACCESSIBILITY, current = 12)
                    volumes[AudioStream.MUSIC] = music.copy(current = 12)
                    volumes.getValue(AudioStream.ACCESSIBILITY)
                }
                val arguments =
                    buildJsonObject {
                        put("stream", "accessibility")
                        put("level", 12)
                    }

                val json = SetVolumeHandler(audio).execute(arguments).audioText().audioJson()

                assertEquals("accessibility", json["stream"]?.jsonPrimitive?.content)
                val moved = json["also_changed"]!!.jsonArray
                assertEquals(1, moved.size)
                val other = moved[0].jsonObject
                assertEquals("music", other["stream"]?.jsonPrimitive?.content)
                assertEquals(12, other["volume"]?.jsonPrimitive?.int)
                assertEquals(5, other["previous"]?.jsonPrimitive?.int)
            }

        @Test
        fun `adjust_volume names a stream whose mute moved with it`() =
            runTest {
                every { audio.adjustVolume(AudioStream.MUSIC, VolumeDirection.MUTE, 1, false) } answers {
                    volumes[AudioStream.MUSIC] = music.copy(muted = true)
                    volumes[AudioStream.ACCESSIBILITY] = music.copy(stream = AudioStream.ACCESSIBILITY, muted = true)
                    volumes.getValue(AudioStream.MUSIC)
                }
                val arguments =
                    buildJsonObject {
                        put("stream", "music")
                        put("direction", "mute")
                    }

                val json = AdjustVolumeHandler(audio).execute(arguments).audioText().audioJson()

                val other = json["also_changed"]!!.jsonArray.single().jsonObject
                assertEquals("accessibility", other["stream"]?.jsonPrimitive?.content)
                assertEquals("true", other["muted"]?.jsonPrimitive?.content)
                assertEquals(null, json["requested"])
            }
    }

    @Nested
    @DisplayName("adjust_volume")
    inner class AdjustVolume {
        @Test
        fun `raises by steps`() =
            runTest {
                every { audio.adjustVolume(AudioStream.MUSIC, VolumeDirection.RAISE, 3, false) } returns
                    music.copy(current = 8)

                val arguments =
                    buildJsonObject {
                        put("stream", "music")
                        put("direction", "raise")
                        put("steps", 3)
                    }

                val json = AdjustVolumeHandler(audio).execute(arguments).audioText().audioJson()

                assertEquals(8, json["volume"]?.jsonPrimitive?.int)
            }

        @Test
        fun `refuses steps out of range and an unknown direction`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    AdjustVolumeHandler(audio).execute(
                        buildJsonObject {
                            put("stream", "music")
                            put("direction", "raise")
                            put("steps", 0)
                        },
                    )
                }
                assertThrows<McpToolException.InvalidParams> {
                    AdjustVolumeHandler(audio).execute(
                        buildJsonObject {
                            put("stream", "music")
                            put("direction", "louder")
                        },
                    )
                }
            }

        @Test
        fun `passes on an action failure`() =
            runTest {
                every { audio.adjustVolume(any(), any(), any(), any()) } throws
                    McpToolException.ActionFailed("fixed volume")

                assertThrows<McpToolException.ActionFailed> {
                    AdjustVolumeHandler(audio).execute(
                        buildJsonObject {
                            put("stream", "music")
                            put("direction", "mute")
                        },
                    )
                }
            }
    }

    @Nested
    @DisplayName("set_ringer_mode")
    inner class SetRingerMode {
        @Test
        fun `returns the mode requested and the mode applied`() =
            runTest {
                every { audio.setRingerMode(RingerMode.VIBRATE) } returns RingerMode.SILENT

                val arguments = buildJsonObject { put("mode", "vibrate") }

                val json = SetRingerModeHandler(audio).execute(arguments).audioText().audioJson()

                assertEquals("vibrate", json["requested"]?.jsonPrimitive?.content)
                assertEquals("silent", json["ringer_mode"]?.jsonPrimitive?.content)
            }

        @Test
        fun `refuses an unknown mode`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    SetRingerModeHandler(audio).execute(buildJsonObject { put("mode", "loud") })
                }
            }

        @Test
        fun `passes on the missing Do Not Disturb access`() =
            runTest {
                every { audio.setRingerMode(RingerMode.SILENT) } throws McpToolException.PermissionDenied("dnd")

                assertThrows<McpToolException.PermissionDenied> {
                    SetRingerModeHandler(audio).execute(buildJsonObject { put("mode", "silent") })
                }
            }
    }

    @Nested
    @DisplayName("Do Not Disturb")
    inner class DoNotDisturb {
        @Test
        fun `get_do_not_disturb returns the mode and the access`() =
            runTest {
                every { audio.dndState() } returns DndState(DndMode.OFF, accessGranted = false)

                val json = GetDoNotDisturbHandler(audio).execute(null).audioText().audioJson()

                assertEquals("off", json["mode"]?.jsonPrimitive?.content)
                assertEquals("false", json["access_granted"]?.jsonPrimitive?.content)
            }

        @Test
        fun `set_do_not_disturb sets the mode`() =
            runTest {
                every { audio.setDnd(DndMode.TOTAL_SILENCE) } returns DndState(DndMode.TOTAL_SILENCE, true)

                val arguments = buildJsonObject { put("mode", "total_silence") }

                val json = SetDoNotDisturbHandler(audio).execute(arguments).audioText().audioJson()

                assertEquals("total_silence", json["mode"]?.jsonPrimitive?.content)
            }

        @Test
        fun `set_do_not_disturb refuses an unknown mode and passes on the missing access`() =
            runTest {
                every { audio.setDnd(DndMode.ALARMS) } throws McpToolException.PermissionDenied("dnd")

                assertThrows<McpToolException.InvalidParams> {
                    SetDoNotDisturbHandler(audio).execute(buildJsonObject { put("mode", "on") })
                }
                assertThrows<McpToolException.PermissionDenied> {
                    SetDoNotDisturbHandler(audio).execute(buildJsonObject { put("mode", "alarms") })
                }
            }
    }

    @Test
    fun `volume percent and index round within the range`() {
        assertEquals(33, AudioToolJson.volumePercent(5, 0, 15))
        assertEquals(0, AudioToolJson.volumePercent(3, 3, 3))
        assertEquals(8, AudioToolJson.volumeIndex(50, 0, 15))
        assertEquals(7, AudioToolJson.volumeIndex(100, 1, 7))
        assertEquals(1, AudioToolJson.volumeIndex(0, 1, 7))
    }
}
