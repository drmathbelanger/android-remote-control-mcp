package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.connectivity.Radio
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiConnectionInfo
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiScanEntry
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiScanOutcome
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private const val LIST_OUTPUT =
    "Network Id      SSID                         Security type\n" +
        "0            Home Net                         wpa2-psk\n" +
        "4                                             open\n" +
        "7            Cafe \"Corner\"                   owe/open^\n" +
        "9            Office Wi-Fi                     wpa3 enterprise/wpa2-enterprise\n"

@DisplayName("Connectivity Wi-Fi tools")
class ConnectivityWifiToolsTest {
    private val fixture = ConnectivityToolFixture()

    private fun connection(ssid: String?) = WifiConnectionInfo(ssid, null, -50, 5180, 866, "11ax")

    @Nested
    @DisplayName("saved networks")
    inner class SavedNetworks {
        @Test
        fun `parses the rows of list-networks, names with spaces and empty names included`() {
            val networks = SavedWifiNetworks.parse(LIST_OUTPUT)

            assertEquals(
                listOf(
                    SavedWifiNetwork(0, "Home Net", "wpa2-psk"),
                    SavedWifiNetwork(4, "", "open"),
                    SavedWifiNetwork(7, "Cafe \"Corner\"", "owe/open^"),
                    SavedWifiNetwork(9, "Office Wi-Fi", "wpa3 enterprise/wpa2-enterprise"),
                ),
                networks,
            )
        }

        @Test
        fun `takes the last word as the security when it is a name this code does not know`() {
            val networks = SavedWifiNetworks.parse("3            Lab                              wpa4-future\n")

            assertEquals(listOf(SavedWifiNetwork(3, "Lab", "wpa4-future")), networks)
        }

        @Test
        fun `parses no row from No networks`() {
            assertTrue(SavedWifiNetworks.parse("No networks\n").isEmpty())
        }

        @Test
        fun `list_saved_wifi_networks returns them as untrusted JSON`() =
            runTest {
                coEvery { fixture.elevated.run("cmd wifi list-networks", any()) } returns fixture.result(LIST_OUTPUT)

                val json = fixture.untrustedJsonOf(ListSavedWifiNetworksHandler(fixture.deps).execute(null))

                val first = json["networks"]!!.jsonArray[0].jsonObject
                assertEquals(0, first["network_id"]!!.jsonPrimitive.int)
                assertEquals("Home Net", first["ssid"]!!.jsonPrimitive.content)
            }

        @Test
        fun `list_saved_wifi_networks fails on a non-zero exit code`() =
            runTest {
                coEvery { fixture.elevated.run(any(), any()) } returns fixture.result("error", exitCode = 1)

                val handler = ListSavedWifiNetworksHandler(fixture.deps)

                assertThrows<McpToolException.ActionFailed> { handler.execute(null) }
            }
    }

    @Nested
    @DisplayName("forget_wifi_network")
    inner class Forget {
        private val handler = ForgetWifiNetworkHandler(fixture.deps)

        @Test
        fun `forgets by id and checks the network is gone in the same command`() =
            runTest {
                val command = "cmd wifi forget-network 4; cmd wifi list-networks"
                coEvery { fixture.elevated.run(command, any()) } returns
                    fixture.result("Forget successful\n" + LIST_OUTPUT.replace("4      ", "9      "))

                val text = fixture.textOf(handler.execute(buildJsonObject { put("network_id", 4) }))

                assertEquals("Forgot Wi-Fi network 4", text)
            }

        @Test
        fun `forgets every saved network with the given name`() =
            runTest {
                coEvery { fixture.elevated.run("cmd wifi list-networks", any()) } returns fixture.result(LIST_OUTPUT)
                coEvery { fixture.elevated.run("cmd wifi forget-network 0; cmd wifi list-networks", any()) } returns
                    fixture.result("Forget successful\nNo networks")

                val text = fixture.textOf(handler.execute(buildJsonObject { put("ssid", "Home Net") }))

                assertEquals("Forgot Wi-Fi network 0", text)
            }

        @Test
        fun `fails when the network is still saved afterwards`() =
            runTest {
                coEvery { fixture.elevated.run(any(), any()) } returns fixture.result("Forget failed\n$LIST_OUTPUT")

                val arguments = buildJsonObject { put("network_id", 7) }

                val e = assertThrows<McpToolException.ActionFailed> { handler.execute(arguments) }

                assertTrue(e.message!!.contains("still saved: 7"), e.message)
            }

        @Test
        fun `says nothing was forgotten for an unknown id or name`() =
            runTest {
                coEvery { fixture.elevated.run("cmd wifi list-networks", any()) } returns fixture.result(LIST_OUTPUT)
                coEvery { fixture.elevated.run("cmd wifi forget-network 99; cmd wifi list-networks", any()) } returns
                    fixture.result("Forget failed\n$LIST_OUTPUT")

                val byId = fixture.textOf(handler.execute(buildJsonObject { put("network_id", 99) }))
                val byName = fixture.textOf(handler.execute(buildJsonObject { put("ssid", "Nowhere") }))

                assertTrue(byId.contains("nothing to forget"), byId)
                assertTrue(byName.contains("nothing to forget"), byName)
            }

        @Test
        fun `needs exactly one of network_id and ssid`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(
                        buildJsonObject {
                            put("network_id", 1)
                            put("ssid", "Home Net")
                        },
                    )
                }
                val negative = buildJsonObject { put("network_id", -1) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(negative) }
                coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
            }
    }

    @Nested
    @DisplayName("connect_wifi")
    inner class Connect {
        private val handler = ConnectWifiHandler(fixture.deps)
        private val command = slot<String>()
        private val justification = slot<String>()

        private fun request(
            ssid: String = "Home Net",
            password: String? = "correct horse",
            extra: Map<String, Any> = emptyMap(),
        ) = buildJsonObject {
            put("ssid", ssid)
            password?.let { put("password", it) }
            extra.forEach { (key, value) ->
                when (value) {
                    is Boolean -> put(key, value)
                    is Int -> put(key, value)
                    else -> put(key, value.toString())
                }
            }
        }

        private fun acceptCommand(output: String = "Connection initiated") {
            coEvery { fixture.elevated.run(capture(command), capture(justification)) } returns fixture.result(output)
        }

        @Test
        fun `reads the password from the secret file, never from the command line`() =
            runTest {
                acceptCommand()
                coEvery { fixture.state.wifiConnection() } returns connection("Home Net")

                val text = fixture.textOf(handler.execute(request()))

                assertEquals("Connected to 'Home Net'", text)
                assertEquals(
                    "cmd wifi connect-network 'Home Net' wpa2 \"\$(cat '${ConnectivityToolFixture.SECRET_PATH}')\"",
                    command.captured,
                )
                assertFalse(command.captured.contains("correct horse"))
                assertFalse(justification.captured.contains("correct horse"))
                verify { fixture.secrets.write("correct horse") }
                verify { fixture.secrets.delete(fixture.secretFile) }
            }

        @Test
        fun `deletes the secret file even when the command throws`() =
            runTest {
                coEvery { fixture.elevated.run(any(), any()) } throws McpToolException.PermissionDenied("Refused")

                assertThrows<McpToolException.PermissionDenied> { handler.execute(request()) }

                verify { fixture.secrets.delete(fixture.secretFile) }
            }

        @Test
        fun `quotes a name that tries to inject a command, and adds the options`() =
            runTest {
                acceptCommand()
                val extra =
                    mapOf("hidden" to true, "metered" to true, "bssid" to "aa:bb:cc:dd:ee:ff", "wait_seconds" to 0)

                handler.execute(request(ssid = "x'; reboot; '", password = null, extra = extra))

                assertEquals(
                    "cmd wifi connect-network 'x'\\''; reboot; '\\''' open -h -m -b 'AA:BB:CC:DD:EE:FF'",
                    command.captured,
                )
                verify(exactly = 0) { fixture.secrets.write(any()) }
            }

        @Test
        fun `refuses invalid arguments before running anything`() =
            runTest {
                val invalid =
                    listOf(
                        request(password = "short"),
                        request(password = "accent é password"),
                        request(password = null, extra = mapOf("security" to "wpa2")),
                        request(extra = mapOf("security" to "open")),
                        request(extra = mapOf("security" to "wep")),
                        request(extra = mapOf("bssid" to "not-a-mac")),
                        request(extra = mapOf("wait_seconds" to 31)),
                        request(ssid = ""),
                        request(ssid = "a".repeat(33)),
                        request(password = null, extra = mapOf("password" to 12345678)),
                    )

                invalid.forEach { arguments ->
                    val e = assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
                    val message = e.message!!
                    val repeated = message.contains("accent") || message.contains("12345678")
                    assertFalse(repeated, "the password must not be repeated: $message")
                }
                coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
            }

        @Test
        fun `turns Android 13 and 14's refusal into PermissionDenied naming root`() =
            runTest {
                acceptCommand("Security exception: Uid 2000 does not have access to connect-network wifi command")

                val e = assertThrows<McpToolException.PermissionDenied> { handler.execute(request()) }

                assertTrue(e.message!!.contains("needs root"), e.message)
            }

        @Test
        fun `fails when Android reports the connection failed`() =
            runTest {
                acceptCommand("Connection failed")

                assertThrows<McpToolException.ActionFailed> { handler.execute(request()) }
            }

        @Test
        fun `does not confirm the network without location access`() =
            runTest {
                acceptCommand()
                every { fixture.state.hasFineLocation() } returns false

                val text = fixture.textOf(handler.execute(request()))

                assertTrue(text.contains("not confirmed"), text)
            }

        @Test
        fun `does not confirm the network with location off`() =
            runTest {
                acceptCommand()
                every { fixture.state.radioState(Radio.LOCATION) } returns false

                val text = fixture.textOf(handler.execute(request()))

                assertTrue(text.contains("not confirmed"), text)
            }

        @Test
        fun `fails when the device is not on the network after the wait`() =
            runTest {
                acceptCommand()
                coEvery { fixture.state.wifiConnection() } returns connection("Other")

                val e = assertThrows<McpToolException.ActionFailed> { handler.execute(request()) }

                assertTrue(e.message!!.contains("after 15 s"), e.message)
            }
    }

    @Nested
    @DisplayName("disconnect_wifi")
    inner class Disconnect {
        private val handler = DisconnectWifiHandler(fixture.deps, "android_")

        @Test
        fun `succeeds when Wi-Fi is not connected`() =
            runTest {
                coEvery { fixture.state.wifiConnection() } returns null

                assertEquals("Wi-Fi is not connected", fixture.textOf(handler.execute(null)))
            }

        @Test
        fun `names the two ways that exist when connected`() =
            runTest {
                coEvery { fixture.state.wifiConnection() } returns connection("Home Net")

                val e = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(e.message!!.contains("android_forget_wifi_network"))
                assertTrue(e.message!!.contains("android_set_wifi_enabled"))
            }
    }

    @Nested
    @DisplayName("scan_wifi_networks")
    inner class Scan {
        private val handler = ScanWifiNetworksHandler(fixture.deps)
        private val entry = WifiScanEntry("Home Net", "aa:bb:cc:dd:ee:ff", -40, 2412, listOf("psk"), "11n", 1200)

        @Test
        fun `refuses with the adb grant commands when permissions are missing`() =
            runTest {
                val missing = listOf("android.permission.NEARBY_WIFI_DEVICES")
                every { fixture.wifiScanner.missingPermissions() } returns missing

                val e = assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }

                assertTrue(
                    e.message!!.contains(
                        "adb shell pm grant ${ConnectivityToolFixture.PACKAGE} android.permission.NEARBY_WIFI_DEVICES",
                    ),
                    e.message,
                )
            }

        @Test
        fun `returns the networks as untrusted JSON, cut to the limit`() =
            runTest {
                every { fixture.wifiScanner.missingPermissions() } returns emptyList()
                every { fixture.state.radioState(Radio.LOCATION) } returns true
                coEvery { fixture.wifiScanner.scan(true, any()) } returns
                    WifiScanOutcome(listOf(entry, entry.copy(ssid = "Second")), fresh = true, scanStarted = true)

                val json = fixture.untrustedJsonOf(handler.execute(buildJsonObject { put("limit", 1) }))

                assertEquals(2, json["count"]!!.jsonPrimitive.int)
                val networks = json["networks"]!!.jsonArray
                assertEquals(1, networks.size)
                assertEquals("Home Net", networks[0].jsonObject["ssid"]!!.jsonPrimitive.content)
            }

        @Test
        fun `turns a revoked permission into PermissionDenied`() =
            runTest {
                every { fixture.wifiScanner.missingPermissions() } returns emptyList()
                coEvery { fixture.wifiScanner.scan(any(), any()) } throws SecurityException("revoked")

                assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }
            }

        @Test
        fun `refuses a limit out of range`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject { put("limit", 0) }) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(buildJsonObject { put("limit", 201) }) }
            }
    }
}
