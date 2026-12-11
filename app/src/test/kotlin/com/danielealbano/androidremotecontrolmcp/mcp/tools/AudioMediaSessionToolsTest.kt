package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyToolGate
import com.danielealbano.androidremotecontrolmcp.services.audio.MediaCommand
import com.danielealbano.androidremotecontrolmcp.services.audio.MediaControlOutcome
import com.danielealbano.androidremotecontrolmcp.services.audio.MediaSessionInfo
import com.danielealbano.androidremotecontrolmcp.services.audio.MediaSessions
import com.danielealbano.androidremotecontrolmcp.testutil.PrivacyToolTestDoubles
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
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

@DisplayName("Audio media session tools")
class AudioMediaSessionToolsTest {
    private lateinit var sessions: MediaSessions

    private val playing =
        MediaSessionInfo(
            packageName = "com.example.player",
            appLabel = "Player",
            state = "playing",
            positionMs = 12_000L,
            speed = 1f,
            title = "Song",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            actions = listOf("play", "pause", "seek_to"),
        )

    @BeforeEach
    fun setUp() {
        sessions = mockk()
    }

    @Nested
    @DisplayName("list_media_sessions")
    inner class ListMediaSessions {
        @Test
        fun `lists the sessions as untrusted JSON`() =
            runTest {
                every { sessions.list() } returns listOf(playing)

                val handler = ListMediaSessionsHandler(sessions, PrivacyToolTestDoubles.passthroughGate())

                val text = handler.execute(null).audioText()

                assertTrue(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
                val session = text.audioJson()["sessions"]!!.jsonArray[0].jsonObject
                assertEquals("com.example.player", session["package_name"]?.jsonPrimitive?.content)
                assertEquals("Song", session["title"]?.jsonPrimitive?.content)
                assertEquals("Album", session["album"]?.jsonPrimitive?.content)
                assertEquals("Player", session["app_label"]?.jsonPrimitive?.content)
                assertEquals("seek_to", session["actions"]!!.jsonArray[2].jsonPrimitive.content)
            }

        @Test
        fun `applies Privacy Mode to the titles, artists and albums`() =
            runTest {
                every { sessions.list() } returns listOf(playing)
                val gate = mockk<PrivacyToolGate>()
                coEvery { gate.texts(any()) } answers {
                    firstArg<List<Pair<String?, String>>>().map { "[${it.second}]" }
                }

                val json = ListMediaSessionsHandler(sessions, gate).execute(null).audioText().audioJson()

                val session = json["sessions"]!!.jsonArray[0].jsonObject

                assertEquals("[media_title]", session["title"]?.jsonPrimitive?.content)
                assertEquals("[media_artist]", session["artist"]?.jsonPrimitive?.content)
                assertEquals("[media_album]", session["album"]?.jsonPrimitive?.content)
                assertEquals("[media_app]", session["app_label"]?.jsonPrimitive?.content)
            }

        @Test
        fun `passes on the missing notification access`() =
            runTest {
                every { sessions.list() } throws McpToolException.PermissionDenied("Notification access")

                assertThrows<McpToolException.PermissionDenied> {
                    ListMediaSessionsHandler(sessions, PrivacyToolTestDoubles.passthroughGate()).execute(null)
                }
            }
    }

    @Nested
    @DisplayName("media_control")
    inner class MediaControl {
        @Test
        fun `sends the command to the targeted session`() =
            runTest {
                every { sessions.control(MediaCommand.PAUSE, "com.example.player", null) } returns
                    MediaControlOutcome(viaSession = true, packageName = "com.example.player")
                val arguments =
                    buildJsonObject {
                        put("action", "pause")
                        put("package_name", "com.example.player")
                    }

                val text = MediaControlHandler(sessions).execute(arguments).audioText()

                assertTrue(stripUntrustedWarning(text).contains("media session of com.example.player"))
            }

        @Test
        fun `says when a media key stood in for a session`() =
            runTest {
                every { sessions.control(MediaCommand.NEXT, null, null) } returns
                    MediaControlOutcome(viaSession = false, packageName = null)

                val text = MediaControlHandler(sessions).execute(buildJsonObject { put("action", "next") }).audioText()

                assertTrue(text.contains("media key event"))
            }

        @Test
        fun `seeks to the position given`() =
            runTest {
                every { sessions.control(MediaCommand.SEEK_TO, null, 30_000L) } returns
                    MediaControlOutcome(viaSession = true, packageName = "com.example.player")
                val arguments =
                    buildJsonObject {
                        put("action", "seek_to")
                        put("position_ms", 30_000)
                    }

                MediaControlHandler(sessions).execute(arguments)

                verify { sessions.control(MediaCommand.SEEK_TO, null, 30_000L) }
            }

        @Test
        fun `refuses seek_to without a position, and a position without seek_to`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    MediaControlHandler(sessions).execute(buildJsonObject { put("action", "seek_to") })
                }
                assertThrows<McpToolException.InvalidParams> {
                    MediaControlHandler(sessions).execute(
                        buildJsonObject {
                            put("action", "play")
                            put("position_ms", 1)
                        },
                    )
                }
            }

        @Test
        fun `refuses a negative position, an unknown action and an invalid package name`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    MediaControlHandler(sessions).execute(
                        buildJsonObject {
                            put("action", "seek_to")
                            put("position_ms", -1)
                        },
                    )
                }
                assertThrows<McpToolException.InvalidParams> {
                    MediaControlHandler(sessions).execute(buildJsonObject { put("action", "shuffle") })
                }
                assertThrows<McpToolException.InvalidParams> {
                    MediaControlHandler(sessions).execute(
                        buildJsonObject {
                            put("action", "play")
                            put("package_name", "not a package; rm -rf")
                        },
                    )
                }
            }

        @Test
        fun `passes on a session that cannot be found`() =
            runTest {
                every { sessions.control(MediaCommand.PLAY, "com.example.other", null) } throws
                    McpToolException.ActionFailed("No active media session")
                val arguments =
                    buildJsonObject {
                        put("action", "play")
                        put("package_name", "com.example.other")
                    }

                assertThrows<McpToolException.ActionFailed> { MediaControlHandler(sessions).execute(arguments) }
            }
    }
}
