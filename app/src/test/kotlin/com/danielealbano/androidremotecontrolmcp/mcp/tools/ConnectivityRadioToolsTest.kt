package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.connectivity.Radio
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Connectivity radio tools")
class ConnectivityRadioToolsTest {
    private val fixture = ConnectivityToolFixture()
    private val wifi = SetWifiEnabledHandler(fixture.deps)

    private fun enabled(value: Boolean) = buildJsonObject { put("enabled", value) }

    @Nested
    @DisplayName("set_wifi_enabled")
    inner class SetWifiEnabled {
        @Test
        fun `does nothing when Wi-Fi is already in the asked state`() =
            runTest {
                every { fixture.state.radioState(Radio.WIFI) } returns true

                val text = fixture.textOf(wifi.execute(enabled(true)))

                assertEquals("Wi-Fi is already on", text)
                coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
            }

        @Test
        fun `runs cmd wifi and reads Wi-Fi back until it changed`() =
            runTest {
                every { fixture.state.radioState(Radio.WIFI) } returnsMany listOf(false, false, true)
                coEvery { fixture.elevated.run("cmd wifi set-wifi-enabled enabled", any()) } returns fixture.result()

                val text = fixture.textOf(wifi.execute(enabled(true)))

                assertEquals("Wi-Fi turned on", text)
                coVerify(exactly = 1) { fixture.elevated.run(any(), any()) }
            }

        @Test
        fun `falls back to svc wifi when cmd wifi does not exist`() =
            runTest {
                every { fixture.state.radioState(Radio.WIFI) } returnsMany listOf(true, false)
                coEvery { fixture.elevated.run("cmd wifi set-wifi-enabled disabled", any()) } returns
                    fixture.result("cmd: Can't find service: wifi", exitCode = 20)
                coEvery { fixture.elevated.run("svc wifi disable", any()) } returns fixture.result()

                val text = fixture.textOf(wifi.execute(enabled(false)))

                assertEquals("Wi-Fi turned off", text)
                coVerify { fixture.elevated.run("svc wifi disable", any()) }
            }

        @Test
        fun `fails with the untrusted output when the command exits non-zero`() =
            runTest {
                every { fixture.state.radioState(Radio.WIFI) } returns false
                coEvery { fixture.elevated.run(any(), any()) } returns fixture.result("boom", exitCode = 255)

                val e = assertThrows<McpToolException.ActionFailed> { wifi.execute(enabled(true)) }

                assertTrue(e.message!!.contains("exited 255"))
                assertTrue(e.message!!.contains(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
                assertTrue(e.message!!.contains("boom"))
            }

        @Test
        fun `fails when the output reports a failure despite exit code 0`() =
            runTest {
                every { fixture.state.radioState(Radio.WIFI) } returns false
                coEvery { fixture.elevated.run(any(), any()) } returns
                    fixture.result("Exception occurred while executing 'set-wifi-enabled'")

                assertThrows<McpToolException.ActionFailed> { wifi.execute(enabled(true)) }
            }

        @Test
        fun `fails when Wi-Fi did not change after the command`() =
            runTest {
                every { fixture.state.radioState(Radio.WIFI) } returns false
                coEvery { fixture.elevated.run(any(), any()) } returns fixture.result()

                val e = assertThrows<McpToolException.ActionFailed> { wifi.execute(enabled(true)) }

                assertTrue(e.message!!.contains("'cmd wifi set-wifi-enabled enabled' exited 0, but Wi-Fi stayed off"))
                assertTrue(e.message!!.contains("'svc wifi enable' exited 0, but Wi-Fi stayed off"), e.message)
                coVerify(exactly = 2) { fixture.elevated.run(any(), any()) }
            }

        @Test
        fun `reports success without confirmation when the state cannot be read`() =
            runTest {
                every { fixture.state.radioState(Radio.WIFI) } returnsMany listOf(false, null)
                coEvery { fixture.elevated.run(any(), any()) } returns fixture.result()

                val text = fixture.textOf(wifi.execute(enabled(true)))

                assertTrue(text.contains("cannot be read back"), text)
            }

        @Test
        fun `lets the runner's PermissionDenied through`() =
            runTest {
                every { fixture.state.radioState(Radio.WIFI) } returns false
                coEvery { fixture.elevated.run(any(), any()) } throws McpToolException.PermissionDenied("Refused")

                assertThrows<McpToolException.PermissionDenied> { wifi.execute(enabled(true)) }
            }

        @Test
        fun `refuses a missing or non-boolean enabled`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { wifi.execute(null) }
                assertThrows<McpToolException.InvalidParams> {
                    wifi.execute(buildJsonObject { put("enabled", JsonPrimitive("true")) })
                }
                coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
            }
    }

    @Nested
    @DisplayName("the other switches")
    inner class OtherSwitches {
        private fun expectCommand(
            handler: RadioToggleHandler,
            radio: Radio,
            on: Boolean,
            command: String,
        ) = runTest {
            every { fixture.state.radioState(radio) } returnsMany listOf(!on, on)
            coEvery { fixture.elevated.run(command, any()) } returns fixture.result()

            handler.execute(enabled(on))

            coVerify(exactly = 1) { fixture.elevated.run(command, any()) }
        }

        @Test
        fun `bluetooth runs cmd bluetooth_manager`() {
            val handler = SetBluetoothEnabledHandler(fixture.deps)
            expectCommand(handler, Radio.BLUETOOTH, true, "cmd bluetooth_manager enable")
        }

        @Test
        fun `mobile data runs svc data`() {
            expectCommand(SetMobileDataEnabledHandler(fixture.deps), Radio.MOBILE_DATA, false, "svc data disable")
        }

        @Test
        fun `airplane mode runs cmd connectivity airplane-mode`() {
            val handler = SetAirplaneModeHandler(fixture.deps)
            expectCommand(handler, Radio.AIRPLANE_MODE, true, "cmd connectivity airplane-mode enable")
        }

        @Test
        fun `nfc runs the NFC service's own command first`() {
            expectCommand(SetNfcEnabledHandler(fixture.deps), Radio.NFC, true, "cmd nfc enable-nfc")
        }

        @Test
        fun `nfc off keeps NFC off after a reboot, as svc nfc does`() {
            expectCommand(SetNfcEnabledHandler(fixture.deps), Radio.NFC, false, "cmd nfc disable-nfc '[persist]'")
        }

        @Test
        fun `location runs cmd location set-location-enabled`() {
            val handler = SetLocationEnabledHandler(fixture.deps)
            expectCommand(handler, Radio.LOCATION, false, "cmd location set-location-enabled false")
        }

        @Test
        fun `nfc falls back to svc nfc on Android 13 and 14, which have no NFC shell command`() =
            runTest {
                every { fixture.state.radioState(Radio.NFC) } returnsMany listOf(false, true)
                coEvery { fixture.elevated.run("cmd nfc enable-nfc", any()) } returns
                    fixture.result("No shell command implementation.")
                coEvery { fixture.elevated.run("svc nfc enable", any()) } returns fixture.result()

                val text = fixture.textOf(SetNfcEnabledHandler(fixture.deps).execute(enabled(true)))

                assertEquals("NFC turned on", text)
                coVerify { fixture.elevated.run("svc nfc enable", any()) }
            }

        @Test
        fun `nfc falls back to svc nfc when the NFC command left NFC unchanged`() =
            runTest {
                var svcRan = false
                every { fixture.state.radioState(Radio.NFC) } answers { !svcRan }
                coEvery { fixture.elevated.run("cmd nfc disable-nfc '[persist]'", any()) } returns fixture.result()
                coEvery { fixture.elevated.run("svc nfc disable", any()) } answers {
                    svcRan = true
                    fixture.result()
                }

                SetNfcEnabledHandler(fixture.deps).execute(enabled(false))

                coVerify { fixture.elevated.run("svc nfc disable", any()) }
            }

        @Test
        fun `nfc says what Android did with each command when all fail, killed included`() =
            runTest {
                every { fixture.state.radioState(Radio.NFC) } returns true
                coEvery { fixture.elevated.run("cmd nfc disable-nfc '[persist]'", any()) } returns fixture.result()
                coEvery { fixture.elevated.run("svc nfc disable", any()) } returns fixture.result(exitCode = 137)
                val handler = SetNfcEnabledHandler(fixture.deps)

                val e = assertThrows<McpToolException.ActionFailed> { handler.execute(enabled(false)) }

                assertTrue(e.message!!.contains("exited 0, but NFC stayed on"), e.message)
                assertTrue(e.message!!.contains("'svc nfc disable' was killed (signal 9, exit 137)"), e.message)
            }

        @Test
        fun `refuses a radio the device does not have`() =
            runTest {
                every { fixture.state.isSupported(Radio.NFC) } returns false

                val handler = SetNfcEnabledHandler(fixture.deps)

                val e = assertThrows<McpToolException.ActionFailed> { handler.execute(enabled(true)) }

                assertEquals("This device has no NFC", e.message)
                coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
            }
    }

    @Nested
    @DisplayName("ConnectivityShell")
    inner class Shell {
        @Test
        fun `a refusal to the shell user becomes PermissionDenied naming root`() {
            val output = "Uid 2000 does not have access to stop-softap wifi command"
            val run = ElevatedRun("cmd wifi stop-softap", fixture.result(output, 255))

            val e = ConnectivityShell.failure("Stopping the hotspot", run)

            assertTrue(e is McpToolException.PermissionDenied)
            assertTrue(e.message!!.contains("needs root"))
        }

        @Test
        fun `a missing command is recognized only with a non-zero exit code`() {
            assertTrue(ConnectivityShell.isMissing(fixture.result("/system/bin/sh: svc: not found", 127)))
            assertFalse(ConnectivityShell.isMissing(fixture.result("Network not found here", 0)))
            assertTrue(ConnectivityShell.isMissing(fixture.result("No shell command implementation.", 0)))
        }
    }
}
