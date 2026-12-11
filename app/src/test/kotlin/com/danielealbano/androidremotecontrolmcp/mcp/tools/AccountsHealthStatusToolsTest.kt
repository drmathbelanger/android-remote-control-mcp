package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.health.HealthRecordType
import io.mockk.every
import io.mockk.verify
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/** The JSON of a server-made result (no untrusted-content warning). */
private fun plainJsonOf(result: CallToolResult): JsonObject =
    Json.parseToJsonElement((result.content.single() as TextContent).text).jsonObject

@DisplayName("Health Connect status, types and permission screen")
class AccountsHealthStatusToolsTest {
    private val noArguments = buildJsonObject { }

    @Test
    fun `status lists every read permission and the two special ones`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            every { tools.health.isGranted(any()) } returns false
            every { tools.health.isGranted(HealthRecordType.STEPS.permission) } returns true
            every { tools.health.isGranted(HealthRecordType.HISTORY_PERMISSION) } returns true

            val json = plainJsonOf(GetHealthConnectStatusHandler(tools.context).execute(noArguments))

            assertEquals(JsonPrimitive(true), json["available"])
            assertEquals(JsonPrimitive(1), json["granted_count"])
            val permissions = json["read_permissions"]!!.jsonArray.map { it.jsonObject }
            assertEquals(HealthRecordType.entries.size, permissions.size)
            val steps = permissions.single { it["type"] == JsonPrimitive("steps") }
            assertEquals(JsonPrimitive("android.permission.health.READ_STEPS"), steps["permission"])
            assertEquals(JsonPrimitive(true), steps["granted"])
            assertEquals(JsonPrimitive(false), json["background_read_granted"])
            assertEquals(JsonPrimitive(true), json["history_read_granted"])
        }

    @Test
    fun `status says why Health Connect is unavailable`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            every { tools.health.isAvailable() } returns false
            every { tools.health.sdkInt } returns ANDROID_13

            val onAndroid13 = plainJsonOf(GetHealthConnectStatusHandler(tools.context).execute(noArguments))
            assertEquals(JsonPrimitive(false), onAndroid13["available"])
            assertEquals(
                JsonPrimitive("Health Connect is part of Android from Android 14 (API 34); this phone runs API 33"),
                onAndroid13["reason"],
            )
            assertFalse("read_permissions" in onAndroid13)

            every { tools.health.sdkInt } returns ANDROID_14
            val missing = plainJsonOf(GetHealthConnectStatusHandler(tools.context).execute(noArguments))
            assertEquals(JsonPrimitive("Health Connect is not available on this phone"), missing["reason"])
        }

    @Test
    fun `types list fields, metrics and grants`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            every { tools.health.isGranted(HealthRecordType.SLEEP.permission) } returns false

            val types = plainJsonOf(ListHealthRecordTypesHandler(tools.context).execute(noArguments))["types"]!!
            val byType = types.jsonArray.associateBy { (it.jsonObject["type"] as JsonPrimitive).content }

            assertEquals(HealthRecordType.entries.map { it.key }.toSet(), byType.keys)
            val steps = byType.getValue("steps").jsonObject
            assertEquals(JsonArray(listOf(JsonPrimitive("steps_total"))), steps["metrics"])
            assertEquals(JsonArray(listOf(JsonPrimitive("count"))), steps["fields"])
            assertEquals(JsonPrimitive(false), byType.getValue("sleep").jsonObject["granted"])
            assertEquals(JsonArray(emptyList()), byType.getValue("oxygen_saturation").jsonObject["metrics"])
        }

    @Test
    fun `open_health_permissions opens the screen or says why it cannot`() =
        runTest {
            val tools = AccountsHealthToolFixture()
            val handler = OpenHealthPermissionsHandler(tools.context)
            every { tools.health.openPermissionScreen() } returns true

            val opened = handler.execute(noArguments)
            assertEquals(
                "Opened Health Connect's permission screen for this app: the user grants the read permissions there",
                (opened.content.single() as TextContent).text,
            )

            every { tools.health.openPermissionScreen() } returns false
            val noScreen = healthToolFailure { handler.execute(noArguments) }
            assertInstanceOf(McpToolException.ActionFailed::class.java, noScreen)

            every { tools.health.isAvailable() } returns false
            every { tools.health.sdkInt } returns ANDROID_13
            val unavailable = healthToolFailure { handler.execute(noArguments) }
            assertEquals(
                "Health Connect is part of Android from Android 14 (API 34); this phone runs API 33",
                assertInstanceOf(McpToolException.ActionFailed::class.java, unavailable).message,
            )
            verify(exactly = 2) { tools.health.openPermissionScreen() }
        }

    private companion object {
        const val ANDROID_13 = 33
        const val ANDROID_14 = 34
    }
}
