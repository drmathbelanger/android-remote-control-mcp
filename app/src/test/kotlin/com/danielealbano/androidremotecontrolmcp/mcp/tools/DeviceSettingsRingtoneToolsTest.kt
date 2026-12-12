package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.RingtoneInfo
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.RingtoneSettings
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.RingtoneType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("Ringtone tools")
class DeviceSettingsRingtoneToolsTest {
    private lateinit var ringtones: RingtoneSettings
    private val chime = RingtoneInfo("content://media/internal/audio/media/12", "Chime")
    private val bell = RingtoneInfo("content://media/internal/audio/media/13", "Bell")

    @BeforeEach
    fun setUp() {
        ringtones = mockk()
    }

    private fun typeArgs(
        type: String,
        uri: String? = null,
    ): JsonObject =
        buildJsonObject {
            put("type", type)
            uri?.let { put("uri", it) }
        }

    @Test
    fun `list_ringtones lists the sounds of a type, filtered by title`() =
        runTest {
            coEvery { ringtones.list(RingtoneType.ALARM) } returns listOf(chime, bell)
            val arguments =
                buildJsonObject {
                    put("type", "alarm")
                    put("name_query", "BEL")
                }

            val json = deviceSettingsJson(ListRingtonesHandler(ringtones).execute(arguments))

            assertEquals(1, json["count"]!!.jsonPrimitive.int)
            val sound = json["ringtones"]!!.jsonArray.single().jsonObject
            assertEquals("Bell", sound["title"]!!.jsonPrimitive.content)
            assertEquals(bell.uri, sound["uri"]!!.jsonPrimitive.content)
        }

    @Test
    fun `list_ringtones rejects an unknown or missing type`() =
        runTest {
            assertThrows<McpToolException.InvalidParams> { ListRingtonesHandler(ringtones).execute(typeArgs("music")) }
            assertThrows<McpToolException.InvalidParams> { ListRingtonesHandler(ringtones).execute(null) }
        }

    @Test
    fun `get_default_ringtone returns the default sound`() =
        runTest {
            coEvery { ringtones.getDefault(RingtoneType.NOTIFICATION) } returns chime

            val json = deviceSettingsJson(GetDefaultRingtoneHandler(ringtones).execute(typeArgs("notification")))

            assertFalse(json["silent"]!!.jsonPrimitive.boolean)
            assertEquals("Chime", json["title"]!!.jsonPrimitive.content)
        }

    @Test
    fun `get_default_ringtone reports silence`() =
        runTest {
            coEvery { ringtones.getDefault(RingtoneType.RINGTONE) } returns null

            val json = deviceSettingsJson(GetDefaultRingtoneHandler(ringtones).execute(typeArgs("ringtone")))

            assertTrue(json["silent"]!!.jsonPrimitive.boolean)
            assertEquals("null", json["uri"].toString())
        }

    @Test
    fun `set_default_ringtone sets a sound and returns it read back`() =
        runTest {
            coEvery { ringtones.setDefault(RingtoneType.RINGTONE, chime.uri) } returns chime

            val json = deviceSettingsJson(SetDefaultRingtoneHandler(ringtones).execute(typeArgs("ringtone", chime.uri)))

            assertEquals(chime.uri, json["uri"]!!.jsonPrimitive.content)
        }

    @Test
    fun `set_default_ringtone sets silence`() =
        runTest {
            coEvery { ringtones.setDefault(RingtoneType.ALARM, null) } returns null

            val json = deviceSettingsJson(SetDefaultRingtoneHandler(ringtones).execute(typeArgs("alarm", "silent")))

            assertTrue(json["silent"]!!.jsonPrimitive.boolean)
        }

    @ParameterizedTest
    @ValueSource(strings = ["", "file:///sdcard/a.mp3", "https://example.com/a.mp3", "content://", "content://a b"])
    fun `set_default_ringtone rejects anything but a content URI or silent`(uri: String) =
        runTest {
            assertThrows<McpToolException.InvalidParams> {
                SetDefaultRingtoneHandler(ringtones).execute(typeArgs("ringtone", uri))
            }
            coVerify(exactly = 0) { ringtones.setDefault(any(), any()) }
        }

    @Test
    fun `set_default_ringtone rejects a missing uri`() =
        runTest {
            assertThrows<McpToolException.InvalidParams> {
                SetDefaultRingtoneHandler(ringtones).execute(typeArgs("ringtone"))
            }
        }

    @Test
    fun `set_default_ringtone passes a missing access and a refused sound through`() =
        runTest {
            coEvery { ringtones.setDefault(RingtoneType.RINGTONE, any()) } throws
                McpToolException.PermissionDenied("WRITE_SETTINGS")
            coEvery { ringtones.setDefault(RingtoneType.ALARM, any()) } throws
                McpToolException.ActionFailed("not audio")
            val handler = SetDefaultRingtoneHandler(ringtones)

            assertThrows<McpToolException.PermissionDenied> { handler.execute(typeArgs("ringtone", chime.uri)) }
            assertThrows<McpToolException.ActionFailed> { handler.execute(typeArgs("alarm", chime.uri)) }
        }
}
