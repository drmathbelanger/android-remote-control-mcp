package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.connectivity.BluetoothDeviceEntry
import com.danielealbano.androidremotecontrolmcp.services.connectivity.Radio
import io.mockk.coEvery
import io.mockk.every
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.boolean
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

private const val HEADPHONES = "AA:BB:CC:DD:EE:01"

@DisplayName("Connectivity Bluetooth tools")
class ConnectivityBluetoothToolsTest {
    private val fixture = ConnectivityToolFixture()
    private val headphones = BluetoothDeviceEntry("Headphones", HEADPHONES, "classic", "audio_video", listOf("a2dp"))
    private val watch = BluetoothDeviceEntry("Watch", "AA:BB:CC:DD:EE:02", "le", "wearable", emptyList())

    @BeforeEach
    fun setUp() {
        every { fixture.bluetooth.hasConnectPermission() } returns true
        every { fixture.state.radioState(Radio.BLUETOOTH) } returns true
        coEvery { fixture.bluetooth.pairedDevices() } returns listOf(headphones, watch)
    }

    private fun address(value: String) = buildJsonObject { put("address", value) }

    @Nested
    @DisplayName("list_bluetooth_devices")
    inner class ListDevices {
        private val handler = ListBluetoothDevicesHandler(fixture.deps)

        @Test
        fun `lists the paired devices as untrusted JSON`() =
            runTest {
                val json = fixture.untrustedJsonOf(handler.execute(null))

                assertTrue(json["bluetooth_enabled"]!!.jsonPrimitive.boolean)
                val first = json["devices"]!!.jsonArray[0].jsonObject
                assertEquals("Headphones", first["name"]!!.jsonPrimitive.content)
                assertTrue(first["connected"]!!.jsonPrimitive.boolean)
            }

        @Test
        fun `refuses without BLUETOOTH_CONNECT, naming the adb grant`() =
            runTest {
                every { fixture.bluetooth.hasConnectPermission() } returns false

                val e = assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }

                val grant = "adb shell pm grant ${ConnectivityToolFixture.PACKAGE} android.permission.BLUETOOTH_CONNECT"
                assertTrue(e.message!!.contains(grant), e.message)
            }

        @Test
        fun `refuses on a device without Bluetooth`() =
            runTest {
                every { fixture.state.isSupported(Radio.BLUETOOTH) } returns false

                assertThrows<McpToolException.ActionFailed> { handler.execute(null) }
            }
    }

    @Nested
    @DisplayName("connect_bluetooth_device and disconnect_bluetooth_device")
    inner class Connection {
        private val connect = ConnectBluetoothDeviceHandler(fixture.deps, "android_")
        private val disconnect = DisconnectBluetoothDeviceHandler(fixture.deps, "android_")

        @Test
        fun `succeeds when the device is already in the asked state`() =
            runTest {
                val headphonesText = fixture.textOf(connect.execute(address(HEADPHONES)))
                val watchText = fixture.textOf(disconnect.execute(address("aa:bb:cc:dd:ee:02")))

                assertTrue(headphonesText.startsWith("$HEADPHONES is already connected"), headphonesText)
                assertTrue(watchText.startsWith("AA:BB:CC:DD:EE:02 is already disconnected"), watchText)
            }

        @Test
        fun `explains that Android gives apps no way, and how to do it, otherwise`() =
            runTest {
                val connecting = assertThrows<McpToolException.ActionFailed> { connect.execute(address(watch.address)) }
                val disconnecting =
                    assertThrows<McpToolException.ActionFailed> { disconnect.execute(address(HEADPHONES)) }

                assertTrue(connecting.message!!.contains("android.settings.BLUETOOTH_SETTINGS"), connecting.message)
                assertTrue(disconnecting.message!!.contains("android_set_bluetooth_enabled"), disconnecting.message)
            }

        @Test
        fun `refuses an unpaired address, a malformed address and Bluetooth off`() =
            runTest {
                val unpaired =
                    assertThrows<McpToolException.ActionFailed> { connect.execute(address("AA:AA:AA:AA:AA:AA")) }
                assertTrue(unpaired.message!!.contains("android_list_bluetooth_devices"), unpaired.message)
                assertThrows<McpToolException.InvalidParams> { connect.execute(address("headphones")) }
                every { fixture.state.radioState(Radio.BLUETOOTH) } returns false
                assertThrows<McpToolException.ActionFailed> { connect.execute(address(HEADPHONES)) }
            }
    }
}
