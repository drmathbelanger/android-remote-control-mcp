package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingDeletion
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingEntry
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingRead
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingSource
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingWrite
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingsListing
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingsNamespace
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SystemSettingsProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/** The JSON of an untrusted tool result, its warning checked and removed. */
internal fun deviceSettingsJson(result: CallToolResult): JsonObject {
    val text = (result.content.single() as TextContent).text
    assertTrue(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING), text)
    return Json.parseToJsonElement(stripUntrustedWarning(text)).jsonObject
}

@DisplayName("Device settings tools")
class DeviceSettingsToolsTest {
    private lateinit var settings: SystemSettingsProvider

    @BeforeEach
    fun setUp() {
        settings = mockk()
    }

    private fun args(
        namespace: String = "system",
        key: String = "screen_off_timeout",
    ): JsonObject =
        buildJsonObject {
            put("namespace", namespace)
            put("key", key)
        }

    @Nested
    @DisplayName("get_setting")
    inner class GetSetting {
        @Test
        fun `returns the value and where it came from, as untrusted content`() =
            runTest {
                coEvery { settings.get(SettingsNamespace.SYSTEM, "screen_off_timeout") } returns
                    SettingRead("30000", SettingSource.API)

                val json = deviceSettingsJson(GetSettingHandler(settings).execute(args()))

                assertEquals("30000", json["value"]?.jsonPrimitive?.content)
                assertEquals("api", json["source"]?.jsonPrimitive?.content)
                assertEquals("system", json["namespace"]?.jsonPrimitive?.content)
            }

        @Test
        fun `an unset key has a null value`() =
            runTest {
                coEvery { settings.get(any(), any()) } returns SettingRead(null, SettingSource.ELEVATED_SHELL)

                val json = deviceSettingsJson(GetSettingHandler(settings).execute(args(namespace = "global")))

                assertEquals("null", json["value"].toString())
            }

        @Test
        fun `rejects an unknown namespace`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    GetSettingHandler(settings).execute(args(namespace = "vendor"))
                }
            }

        @ParameterizedTest
        @ValueSource(strings = ["", "-user", "a b", "a;reboot", "a'b", "\$(id)", ".a", "a\nb"])
        fun `rejects a key that is not a settings key`(key: String) =
            runTest {
                assertThrows<McpToolException.InvalidParams> { GetSettingHandler(settings).execute(args(key = key)) }
                coVerify(exactly = 0) { settings.get(any(), any()) }
            }

        @Test
        fun `rejects missing arguments`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { GetSettingHandler(settings).execute(null) }
            }

        @Test
        fun `passes a refusal through`() =
            runTest {
                coEvery { settings.get(any(), any()) } throws McpToolException.PermissionDenied("no elevation")

                assertThrows<McpToolException.PermissionDenied> { GetSettingHandler(settings).execute(args()) }
            }
    }

    @Nested
    @DisplayName("list_settings")
    inner class ListSettings {
        private val entries = (1..5).map { SettingEntry("key_$it", "v$it") } + SettingEntry("other", "x".repeat(400))

        private fun listArgs(
            name: String,
            value: Int,
            namespace: String = "system",
        ): JsonObject =
            buildJsonObject {
                put("namespace", namespace)
                put(name, value)
            }

        @Test
        fun `filters by key, pages and cuts long values`() =
            runTest {
                coEvery { settings.list(SettingsNamespace.SECURE, false) } returns
                    SettingsListing(entries, SettingSource.API, complete = true)
                val arguments =
                    buildJsonObject {
                        put("namespace", "secure")
                        put("filter", "KEY")
                        put("offset", 1)
                        put("limit", 2)
                    }

                val json = deviceSettingsJson(ListSettingsHandler(settings).execute(arguments))

                val page = json["settings"]!!.jsonArray.map { it.jsonObject["key"]!!.jsonPrimitive.content }
                assertEquals(listOf("key_2", "key_3"), page)
                assertEquals(5, json["total"]!!.jsonPrimitive.int)
                assertTrue(json["has_more"]!!.jsonPrimitive.boolean)
            }

        @Test
        fun `a provider listing is not complete and points to elevated`() =
            runTest {
                coEvery { settings.list(SettingsNamespace.SECURE, false) } returns
                    SettingsListing(entries, SettingSource.API, complete = false)

                val json = deviceSettingsJson(ListSettingsHandler(settings).execute(listArgs("limit", 1, "secure")))

                assertFalse(json["complete"]!!.jsonPrimitive.boolean)
                assertTrue(json["note"]!!.jsonPrimitive.content.contains("elevated: true"))
            }

        @Test
        fun `a complete elevated listing has no note`() =
            runTest {
                coEvery { settings.list(SettingsNamespace.SECURE, true) } returns
                    SettingsListing(entries, SettingSource.ELEVATED_SHELL, complete = true)
                val arguments =
                    buildJsonObject {
                        put("namespace", "secure")
                        put("elevated", true)
                    }

                val json = deviceSettingsJson(ListSettingsHandler(settings).execute(arguments))

                assertTrue(json["complete"]!!.jsonPrimitive.boolean)
                assertFalse(json.containsKey("note"))
            }

        @Test
        fun `cuts a value over 300 characters and says so`() =
            runTest {
                coEvery { settings.list(any(), any()) } returns SettingsListing(entries, SettingSource.API, true)
                val arguments =
                    buildJsonObject {
                        put("namespace", "secure")
                        put("filter", "other")
                    }

                val json = deviceSettingsJson(ListSettingsHandler(settings).execute(arguments))

                val entry = json["settings"]!!.jsonArray.single().jsonObject
                assertEquals(300, entry["value"]!!.jsonPrimitive.content.length)
                assertTrue(entry["value_truncated"]!!.jsonPrimitive.boolean)
                assertFalse(json["has_more"]!!.jsonPrimitive.boolean)
            }

        @Test
        fun `passes elevated to the provider and reports an incomplete listing`() =
            runTest {
                coEvery { settings.list(SettingsNamespace.GLOBAL, true) } returns
                    SettingsListing(entries, SettingSource.ELEVATED_SHELL, complete = false)
                val arguments =
                    buildJsonObject {
                        put("namespace", "global")
                        put("elevated", true)
                    }

                val json = deviceSettingsJson(ListSettingsHandler(settings).execute(arguments))

                assertEquals("elevated_shell", json["source"]!!.jsonPrimitive.content)
                assertFalse(json["complete"]!!.jsonPrimitive.boolean)
                assertTrue(json["note"]!!.jsonPrimitive.content.contains("cut"))
            }

        @Test
        fun `rejects a limit or offset out of range`() =
            runTest {
                val handler = ListSettingsHandler(settings)
                assertThrows<McpToolException.InvalidParams> { handler.execute(listArgs("limit", 0)) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(listArgs("limit", 501)) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(listArgs("offset", -1)) }
            }

        @Test
        fun `passes an elevated failure through`() =
            runTest {
                coEvery { settings.list(any(), any()) } throws McpToolException.ActionFailed("exit 1")

                assertThrows<McpToolException.ActionFailed> {
                    ListSettingsHandler(settings).execute(buildJsonObject { put("namespace", "system") })
                }
            }
    }

    @Nested
    @DisplayName("put_setting")
    inner class PutSetting {
        private fun putArgs(value: String): JsonObject =
            buildJsonObject {
                put("namespace", "system")
                put("key", "screen_off_timeout")
                put("value", value)
            }

        @Test
        fun `writes and returns the previous value`() =
            runTest {
                coEvery { settings.put(SettingsNamespace.SYSTEM, "screen_off_timeout", "60000") } returns
                    SettingWrite(SettingRead("30000", SettingSource.API), SettingSource.API)

                val json = deviceSettingsJson(PutSettingHandler(settings).execute(putArgs("60000")))

                assertEquals("30000", json["previous_value"]!!.jsonPrimitive.content)
                assertTrue(json["previous_value_known"]!!.jsonPrimitive.boolean)
                assertEquals("60000", json["value"]!!.jsonPrimitive.content)
            }

        @Test
        fun `says when the previous value is unknown`() =
            runTest {
                coEvery { settings.put(any(), any(), any()) } returns SettingWrite(null, SettingSource.ELEVATED_SHELL)

                val json = deviceSettingsJson(PutSettingHandler(settings).execute(putArgs("1")))

                assertFalse(json["previous_value_known"]!!.jsonPrimitive.boolean)
                assertFalse(json.containsKey("previous_value"))
                assertEquals("elevated_shell", json["source"]!!.jsonPrimitive.content)
            }

        @Test
        fun `rejects a missing value, a NUL character and a value too long`() =
            runTest {
                val handler = PutSettingHandler(settings)
                assertThrows<McpToolException.InvalidParams> { handler.execute(args()) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(putArgs("a\u0000b")) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(putArgs("x".repeat(16_385))) }
                coVerify(exactly = 0) { settings.put(any(), any(), any()) }
            }

        @Test
        fun `passes a missing access through`() =
            runTest {
                coEvery { settings.put(any(), any(), any()) } throws McpToolException.PermissionDenied("WRITE_SETTINGS")

                assertThrows<McpToolException.PermissionDenied> { PutSettingHandler(settings).execute(putArgs("1")) }
            }
    }

    @Nested
    @DisplayName("delete_setting")
    inner class DeleteSetting {
        @Test
        fun `reports whether a row was deleted`() =
            runTest {
                coEvery { settings.delete(SettingsNamespace.GLOBAL, "k") } returns SettingDeletion(1, "Deleted 1 rows")

                val result = DeleteSettingHandler(settings).execute(args(namespace = "global", key = "k"))
                val json = deviceSettingsJson(result)

                assertTrue(json["deleted"]!!.jsonPrimitive.boolean)
                assertEquals("Deleted 1 rows", json["output"]!!.jsonPrimitive.content)
            }

        @Test
        fun `deleted is false for a key that did not exist, null when unknown`() =
            runTest {
                coEvery { settings.delete(any(), "a") } returns SettingDeletion(0, "Deleted 0 rows")
                coEvery { settings.delete(any(), "b") } returns SettingDeletion(null, "?")
                val handler = DeleteSettingHandler(settings)

                assertFalse(deviceSettingsJson(handler.execute(args(key = "a")))["deleted"]!!.jsonPrimitive.boolean)
                assertEquals("null", deviceSettingsJson(handler.execute(args(key = "b")))["deleted"].toString())
            }

        @Test
        fun `rejects an invalid key`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    DeleteSettingHandler(settings).execute(args(key = "a b"))
                }
            }

        @Test
        fun `passes a refused elevation through`() =
            runTest {
                coEvery { settings.delete(any(), any()) } throws McpToolException.PermissionDenied("disabled")

                assertThrows<McpToolException.PermissionDenied> { DeleteSettingHandler(settings).execute(args()) }
            }
    }
}
