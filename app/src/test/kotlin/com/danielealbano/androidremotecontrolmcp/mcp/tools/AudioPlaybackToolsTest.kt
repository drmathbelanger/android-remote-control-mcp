package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioPlayer
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioSource
import com.danielealbano.androidremotecontrolmcp.services.audio.ByteArrayMediaDataSource
import com.danielealbano.androidremotecontrolmcp.services.audio.PlaybackRequest
import com.danielealbano.androidremotecontrolmcp.services.audio.PlaybackStatus
import com.danielealbano.androidremotecontrolmcp.services.audio.PlaybackUsage
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Audio playback tools")
class AudioPlaybackToolsTest {
    private lateinit var player: AudioPlayer
    private val playing = PlaybackStatus("playing", "https://example.com/a.mp3", 0L, 5_000L, loop = false, error = null)

    @BeforeEach
    fun setUp() {
        player = mockk()
    }

    @Nested
    @DisplayName("play_audio")
    inner class PlayAudio {
        @Test
        fun `plays a URL with the defaults`() =
            runTest {
                val request = slot<PlaybackRequest>()
                coEvery { player.play(capture(request)) } returns playing

                val json =
                    PlayAudioHandler(player)
                        .execute(buildJsonObject { put("url", "https://example.com/a.mp3") })
                        .audioText()
                        .audioJson()

                assertEquals("playing", json["state"]?.jsonPrimitive?.content)
                assertEquals(AudioSource.Url("https://example.com/a.mp3"), request.captured.source)
                assertEquals(PlaybackUsage.MEDIA, request.captured.usage)
                assertEquals(1f, request.captured.volume)
                assertEquals(false, request.captured.loop)
            }

        @Test
        fun `plays a storage file looping at the volume and usage given`() =
            runTest {
                val request = slot<PlaybackRequest>()
                coEvery { player.play(capture(request)) } returns playing
                val arguments =
                    buildJsonObject {
                        put("location_id", "downloads")
                        put("path", "sounds/bell.ogg")
                        put("loop", true)
                        put("volume", 0.5)
                        put("usage", "alarm")
                    }

                PlayAudioHandler(player).execute(arguments)

                assertEquals(AudioSource.StorageFile("downloads", "sounds/bell.ogg"), request.captured.source)
                assertEquals(PlaybackUsage.ALARM, request.captured.usage)
                assertEquals(0.5f, request.captured.volume)
                assertEquals(true, request.captured.loop)
            }

        @Test
        fun `refuses no source, two sources, or half a storage file`() =
            runTest {
                val handler = PlayAudioHandler(player)
                assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(
                        buildJsonObject {
                            put("url", "https://example.com/a.mp3")
                            put("location_id", "downloads")
                            put("path", "a.mp3")
                        },
                    )
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(buildJsonObject { put("location_id", "downloads") })
                }
            }

        @Test
        fun `refuses a volume outside 0 to 1 and an unknown usage`() =
            runTest {
                val handler = PlayAudioHandler(player)
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(
                        buildJsonObject {
                            put("url", "https://example.com/a.mp3")
                            put("volume", 1.5)
                        },
                    )
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(
                        buildJsonObject {
                            put("url", "https://example.com/a.mp3")
                            put("usage", "ringtone")
                        },
                    )
                }
            }

        @Test
        fun `passes on a sound Android cannot play`() =
            runTest {
                coEvery { player.play(any()) } throws McpToolException.ActionFailed("Android cannot play this sound")

                assertThrows<McpToolException.ActionFailed> {
                    PlayAudioHandler(player).execute(buildJsonObject { put("url", "https://example.com/a.txt") })
                }
            }
    }

    @Test
    fun `stop_audio says whether a sound was playing`() =
        runTest {
            every { player.stop() } returnsMany listOf(true, false)

            assertEquals("Audio stopped", StopAudioHandler(player).execute(null).audioText())
            assertEquals("No audio was playing", StopAudioHandler(player).execute(null).audioText())
        }

    @Test
    fun `get_audio_playback_state returns the state with its error`() =
        runTest {
            every { player.status() } returns playing.copy(state = "error", error = "Android stopped the playback")

            val json = GetAudioPlaybackStateHandler(player).execute(null).audioText().audioJson()

            assertEquals("error", json["state"]?.jsonPrimitive?.content)
            assertEquals("Android stopped the playback", json["error"]?.jsonPrimitive?.content)
        }

    @Test
    fun `the in-memory data source reads at any position and ends with -1`() {
        val source = ByteArrayMediaDataSource(byteArrayOf(1, 2, 3, 4, 5))
        val buffer = ByteArray(4)

        assertEquals(5L, source.getSize())
        assertEquals(3, source.readAt(2L, buffer, 1, 3))
        assertArrayEquals(byteArrayOf(0, 3, 4, 5), buffer)
        assertEquals(1, source.readAt(4L, buffer, 0, 4))
        assertEquals(-1, source.readAt(5L, buffer, 0, 4))
    }
}
