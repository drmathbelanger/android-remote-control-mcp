package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.keys.KeyCodeCatalog
import com.danielealbano.androidremotecontrolmcp.services.keys.KeyCodeInfo
import com.danielealbano.androidremotecontrolmcp.services.keys.MediaKeyDispatcher
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Key code tools")
class KeyCodeToolsTest {
    private val volumeUp = KeyCodeInfo("KEYCODE_VOLUME_UP", VOLUME_UP, mediaSessionKey = false)
    private val mediaNext = KeyCodeInfo("KEYCODE_MEDIA_NEXT", MEDIA_NEXT, mediaSessionKey = true)
    private val catalog = mockk<KeyCodeCatalog>()
    private val mediaKeys = mockk<MediaKeyDispatcher>()
    private val elevated = mockk<ElevatedCommandRunner>()

    @BeforeEach
    fun setUp() {
        every { catalog.byName(any()) } returns null
        every { catalog.byName("KEYCODE_VOLUME_UP") } returns volumeUp
        every { catalog.byName("volume_up") } returns volumeUp
        every { catalog.byName("KEYCODE_MEDIA_NEXT") } returns mediaNext
        every { catalog.byCode(any()) } returns null
        every { catalog.byCode(VOLUME_UP) } returns volumeUp
        every { catalog.byCode(MEDIA_NEXT) } returns mediaNext
        every { catalog.all() } returns listOf(volumeUp, mediaNext)
        every { mediaKeys.press(any(), any()) } returns true
        coEvery { elevated.run(any(), any()) } returns ElevatedCommandResult(0, "", false)
    }

    private fun text(result: CallToolResult): String = (result.content[0] as TextContent).text

    private fun args(vararg pairs: Pair<String, Any>): JsonObject =
        buildJsonObject {
            pairs.forEach { (key, value) ->
                when (value) {
                    is String -> put(key, value)
                    is Int -> put(key, value)
                    is Boolean -> put(key, value)
                    else -> error("unsupported $value")
                }
            }
        }

    @Nested
    @DisplayName("press_key_code")
    inner class PressKeyCode {
        private val handler = PressKeyCodeHandler(catalog, mediaKeys, elevated)

        @Test
        @DisplayName("sends a media key without elevation")
        fun mediaKeyWithoutElevation() =
            runTest {
                val result = handler.execute(args("key" to "KEYCODE_MEDIA_NEXT"))

                verify(exactly = 1) { mediaKeys.press(MEDIA_NEXT, 1) }
                coVerify(exactly = 0) { elevated.run(any(), any()) }
                assertTrue(text(result).contains("media key"))
                assertTrue(result.isError != true)
            }

        @Test
        @DisplayName("repeats a media key")
        fun repeatsMediaKey() =
            runTest {
                handler.execute(args("key_code" to MEDIA_NEXT, "repeat" to 3))

                verify(exactly = 1) { mediaKeys.press(MEDIA_NEXT, 3) }
            }

        @Test
        @DisplayName("long-presses a media key through the elevated shell")
        fun longPressMediaKeyIsElevated() =
            runTest {
                handler.execute(args("key" to "KEYCODE_MEDIA_NEXT", "long_press" to true))

                coVerify(exactly = 1) { elevated.run("input keyevent --longpress $MEDIA_NEXT", any()) }
                verify(exactly = 0) { mediaKeys.press(any(), any()) }
            }

        @Test
        @DisplayName("presses a system key by name through the elevated shell")
        fun systemKeyByNameIsElevated() =
            runTest {
                val result = handler.execute(args("key" to "volume_up"))

                coVerify(exactly = 1) { elevated.run("input keyevent $VOLUME_UP", any()) }
                assertTrue(text(result).contains("elevated shell"))
                assertFalse(text(result).startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
            }

        @Test
        @DisplayName("presses a key by number, repeated, in one command")
        fun systemKeyByCodeRepeated() =
            runTest {
                handler.execute(args("key_code" to VOLUME_UP, "repeat" to 3))

                coVerify(exactly = 1) { elevated.run("input keyevent $VOLUME_UP $VOLUME_UP $VOLUME_UP", any()) }
            }

        @Test
        @DisplayName("returns a command's output marked untrusted")
        fun outputIsUntrusted() =
            runTest {
                coEvery { elevated.run(any(), any()) } returns ElevatedCommandResult(0, "note\n", false)

                val result = handler.execute(args("key_code" to VOLUME_UP))

                assertTrue(text(result).startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
                assertTrue(text(result).contains("note"))
            }

        @Test
        @DisplayName("a non-zero exit code is an error result with the output marked untrusted")
        fun nonZeroExitIsError() =
            runTest {
                coEvery { elevated.run(any(), any()) } returns ElevatedCommandResult(1, "Error: boom", true)

                val result = handler.execute(args("key_code" to VOLUME_UP))

                assertEquals(true, result.isError)
                assertTrue(text(result).startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
                assertTrue(text(result).contains("exit code 1"))
                assertTrue(text(result).contains("(truncated)"))
                assertTrue(text(result).contains("Error: boom"))
            }

        @Test
        @DisplayName("an elevation refusal goes through unchanged")
        fun elevationRefusalPropagates() =
            runTest {
                coEvery { elevated.run(any(), any()) } throws McpToolException.PermissionDenied("Elevation is off")

                val error =
                    assertThrows<McpToolException.PermissionDenied> { handler.execute(args("key_code" to VOLUME_UP)) }

                assertEquals("Elevation is off", error.message)
            }

        @Test
        @DisplayName("fails when Android's audio service is missing")
        fun audioServiceMissing() =
            runTest {
                every { mediaKeys.press(any(), any()) } returns false

                assertThrows<McpToolException.ActionFailed> { handler.execute(args("key" to "KEYCODE_MEDIA_NEXT")) }
            }

        @Test
        @DisplayName("refuses both key and key_code, or neither")
        fun refusesBothOrNeither() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(args("key" to "KEYCODE_VOLUME_UP", "key_code" to VOLUME_UP))
                }
                assertThrows<McpToolException.InvalidParams> { handler.execute(args()) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
            }

        @Test
        @DisplayName("refuses a key name that is not a plain name, without running anything")
        fun refusesInjectedName() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(args("key" to "VOLUME_UP; reboot"))
                }
                coVerify(exactly = 0) { elevated.run(any(), any()) }
                verify(exactly = 0) { catalog.byName(any()) }
            }

        @Test
        @DisplayName("refuses an unknown key name or number")
        fun refusesUnknownKeys() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(args("key" to "KEYCODE_NOPE")) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(args("key_code" to UNKNOWN_CODE)) }
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }

        @Test
        @DisplayName("refuses arguments of the wrong type")
        fun refusesWrongTypes() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(args("key_code" to "24")) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(JsonObject(mapOf("key" to JsonPrimitive(VOLUME_UP))))
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(args("key_code" to VOLUME_UP, "long_press" to "yes"))
                }
            }

        @Test
        @DisplayName("refuses a repeat outside 1 to 20")
        fun refusesRepeatOutOfRange() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(args("key_code" to VOLUME_UP, "repeat" to 0))
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(args("key_code" to VOLUME_UP, "repeat" to PressKeyCodeHandler.MAX_REPEAT + 1))
                }
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }
    }

    @Nested
    @DisplayName("list_key_codes")
    inner class ListKeyCodes {
        private val handler = ListKeyCodesHandler(catalog)

        @Test
        @DisplayName("lists every key with its number and the media keys")
        fun listsEveryKey() {
            val json = Json.parseToJsonElement(text(handler.execute(null))).jsonObject

            assertEquals(2, json.getValue("count").jsonPrimitive.int)
            val keys = json.getValue("keys").jsonObject
            assertEquals(VOLUME_UP, keys.getValue("KEYCODE_VOLUME_UP").jsonPrimitive.int)
            assertEquals(
                listOf("KEYCODE_MEDIA_NEXT"),
                json.getValue("media_keys").jsonArray.map { it.jsonPrimitive.content },
            )
        }

        @Test
        @DisplayName("filters by name, ignoring case")
        fun filtersByName() {
            val json = Json.parseToJsonElement(text(handler.execute(args("filter" to "volume")))).jsonObject

            assertEquals(1, json.getValue("count").jsonPrimitive.int)
            assertEquals(setOf("KEYCODE_VOLUME_UP"), json.getValue("keys").jsonObject.keys)
            assertTrue(json.getValue("media_keys").jsonArray.isEmpty())
        }

        @Test
        @DisplayName("refuses a filter that is too long or not a string")
        fun refusesBadFilter() {
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("filter" to "x".repeat(ListKeyCodesHandler.MAX_FILTER_LENGTH + 1)))
            }
            assertThrows<McpToolException.InvalidParams> { handler.execute(args("filter" to 1)) }
        }
    }

    private companion object {
        const val VOLUME_UP = 24
        const val MEDIA_NEXT = 87
        const val UNKNOWN_CODE = 9999
    }
}
