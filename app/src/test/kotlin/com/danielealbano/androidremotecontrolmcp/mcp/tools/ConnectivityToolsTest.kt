package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.connectivity.ActiveNetworkInfo
import com.danielealbano.androidremotecontrolmcp.services.connectivity.NetworkSnapshot
import com.danielealbano.androidremotecontrolmcp.services.connectivity.Radio
import com.danielealbano.androidremotecontrolmcp.services.connectivity.SpeedTestLimits
import com.danielealbano.androidremotecontrolmcp.services.connectivity.SpeedTestResult
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiConnectionInfo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private const val SPEED_URL = "https://speed.example/100MB.bin"

@DisplayName("Connectivity tools")
class ConnectivityToolsTest {
    private val fixture = ConnectivityToolFixture()
    private val active =
        ActiveNetworkInfo(
            transports = listOf("wifi"),
            validated = true,
            metered = false,
            interfaceName = "wlan0",
            addresses = listOf("192.168.1.20/24"),
            dnsServers = listOf("1.1.1.1"),
            privateDnsServer = null,
            downlinkKbps = 300_000,
            uplinkKbps = 50_000,
        )

    private fun snapshot(ssid: String?) =
        NetworkSnapshot(
            active = active,
            wifi = WifiConnectionInfo(ssid, null, -55, 5180, 866, "11ax"),
            cellular = null,
            radios = Radio.entries.associateWith { it == Radio.WIFI },
        )

    @Nested
    @DisplayName("get_network_state")
    inner class NetworkState {
        @Test
        fun `returns the state as untrusted JSON, with the hotspot unknown`() =
            runTest {
                coEvery { fixture.state.snapshot() } returns snapshot("Home Net")

                val json = fixture.untrustedJsonOf(GetNetworkStateHandler(fixture.deps).execute(null))

                assertEquals("Home Net", json["wifi"]!!.jsonObject["ssid"]!!.jsonPrimitive.content)
                assertEquals("wlan0", json["active_network"]!!.jsonObject["interface"]!!.jsonPrimitive.content)
                assertTrue(json["wifi_enabled"]!!.jsonPrimitive.boolean)
                assertEquals(JsonNull, json["cellular"])
                assertEquals(JsonNull, json["hotspot_enabled"])
            }

        @Test
        fun `says why the SSID is hidden without location access`() =
            runTest {
                coEvery { fixture.state.snapshot() } returns snapshot(null)
                every { fixture.state.hasFineLocation() } returns false

                val json = fixture.untrustedJsonOf(GetNetworkStateHandler(fixture.deps).execute(null))

                val reason = json["wifi"]!!.jsonObject["ssid_hidden_reason"]!!.jsonPrimitive.content
                assertTrue(reason.contains("ACCESS_FINE_LOCATION"))
            }

        @Test
        fun `says the SSID is hidden because location is off`() =
            runTest {
                val radios = Radio.entries.associateWith { it != Radio.LOCATION }
                coEvery { fixture.state.snapshot() } returns snapshot(null).copy(radios = radios)

                val json = fixture.untrustedJsonOf(GetNetworkStateHandler(fixture.deps).execute(null))

                assertEquals("location is off", json["wifi"]!!.jsonObject["ssid_hidden_reason"]!!.jsonPrimitive.content)
            }
    }

    @Nested
    @DisplayName("test_network_speed")
    inner class SpeedTest {
        private val handler = TestNetworkSpeedHandler(fixture.deps)

        @Test
        fun `measures within the given limits and returns the rate`() =
            runTest {
                every { fixture.state.activeNetwork() } returns active
                coEvery { fixture.speedTester.measure(SPEED_URL, SpeedTestLimits(2 * 1_048_576L, 5_000L)) } returns
                    SpeedTestResult(200, 2_500_000, 80, 2_000, "size_limit")
                val arguments =
                    buildJsonObject {
                        put("url", SPEED_URL)
                        put("max_megabytes", 2)
                        put("max_seconds", 5)
                    }

                val json = fixture.untrustedJsonOf(handler.execute(arguments))

                assertEquals(10.0, json["download_mbps"]!!.jsonPrimitive.double)
                assertEquals("size_limit", json["stopped_by"]!!.jsonPrimitive.content)
            }

        @Test
        fun `fails on a redirect, which is not followed, and on an error status`() =
            runTest {
                coEvery { fixture.speedTester.measure(any(), any()) } returnsMany
                    listOf(SpeedTestResult(301, 0, 10, 0, "http_status"), SpeedTestResult(404, 0, 10, 0, "http_status"))
                val arguments = buildJsonObject { put("url", SPEED_URL) }

                val redirect = assertThrows<McpToolException.ActionFailed> { handler.execute(arguments) }
                val notFound = assertThrows<McpToolException.ActionFailed> { handler.execute(arguments) }

                assertTrue(redirect.message!!.contains("not followed"), redirect.message)
                assertEquals("The server answered HTTP 404", notFound.message)
            }

        @Test
        fun `refuses limits out of range`() =
            runTest {
                listOf("max_megabytes" to 101, "max_megabytes" to 0, "max_seconds" to 31).forEach { (name, value) ->
                    val arguments =
                        buildJsonObject {
                            put("url", SPEED_URL)
                            put(name, value)
                        }
                    assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
                }
                coVerify(exactly = 0) { fixture.speedTester.measure(any(), any()) }
            }

        @Test
        fun `computes the rate in megabits per second`() {
            assertEquals(8.0, megabitsPerSecond(1_000_000, 1_000))
            assertNull(megabitsPerSecond(1_000_000, 0))
        }
    }

    @Nested
    @DisplayName("registerConnectivityTools")
    inner class Registration {
        @Test
        fun `registers the 17 tools, each under its prefixed name, and skips a disabled one`() {
            val registrar = mockk<LoggedToolRegistrar>(relaxed = true)
            val perms = ToolPermissionsConfig(disabledTools = setOf(SetHotspotEnabledHandler.TOOL_NAME))

            registerConnectivityTools(registrar, fixture.deps, "android_", perms)

            val names = connectivityToolHandlers(fixture.deps, "android_").map { it.toolName }
            assertEquals(17, names.toSet().size)
            names.filter { it != SetHotspotEnabledHandler.TOOL_NAME }.forEach { name ->
                verify(exactly = 1) { registrar.addTool(name, "android_$name", any(), any(), any()) }
            }
            verify(exactly = 0) { registrar.addTool(SetHotspotEnabledHandler.TOOL_NAME, any(), any(), any(), any()) }
        }
    }
}
