package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.app.UiModeManager
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.display.DisplaySettingsSnapshot
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Display settings tools")
class DisplaySettingsToolsTest {
    private val t = DisplayToolsTestDeps()

    @BeforeEach
    fun allowWrites() {
        every { t.settings.canWriteSystemSettings() } returns true
        every { t.settings.canWriteSecureSettings() } returns true
        every { t.settings.setScreenOffTimeout(any()) } returns true
        every { t.settings.setAutoRotate(any()) } returns true
        every { t.settings.setUserRotation(any()) } returns true
        every { t.settings.setBrightness(any()) } returns true
        every { t.settings.setAutoBrightness(any()) } returns true
        every { t.settings.setStayOnWhilePluggedIn(any()) } returns true
    }

    private fun args(build: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject(build)

    @Nested
    @DisplayName("get_display_settings")
    inner class GetDisplaySettings {
        @Test
        fun `returns the settings behind the untrusted content warning`() =
            runTest {
                every { t.settings.snapshot() } returns
                    DisplaySettingsSnapshot(
                        screenOffTimeoutMs = 30_000,
                        autoRotate = false,
                        userRotation = 1,
                        brightness = 255,
                        autoBrightness = true,
                        nightMode = UiModeManager.MODE_NIGHT_YES,
                        darkActive = true,
                        stayOnWhilePluggedIn = 0,
                        canWriteSettings = true,
                        canWriteSecureSettings = false,
                    )

                val text = displayTextOf(GetDisplaySettingsHandler(t.deps).execute(null))
                val json = Json.parseToJsonElement(text.substringAfter("\n")).jsonObject

                assertTrue(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
                assertEquals(JsonPrimitive(30_000), json["screen_off_timeout_ms"])
                assertEquals(JsonPrimitive(90), json["rotation_degrees"])
                assertEquals(JsonPrimitive(100), json["brightness_percent"])
                assertEquals(JsonPrimitive("dark"), json["dark_mode"])
                assertEquals(JsonPrimitive(false), json["stay_on_while_plugged_in"])
                assertEquals(JsonPrimitive(false), json["can_write_secure_settings"])
            }
    }

    @Nested
    @DisplayName("set_screen_timeout")
    inner class SetScreenTimeout {
        private val handler = SetScreenTimeoutHandler(t.deps)

        @Test
        fun `sets the timeout in milliseconds`() =
            runTest {
                handler.execute(args { put("timeout_seconds", 60) })

                verify { t.settings.setScreenOffTimeout(60_000) }
            }

        @Test
        fun `rejects a timeout out of range or missing`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(args { put("timeout_seconds", 1) }) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
            }

        @Test
        fun `names the adb command when WRITE_SETTINGS is missing`() =
            runTest {
                every { t.settings.canWriteSystemSettings() } returns false

                val error =
                    assertThrows<McpToolException.PermissionDenied> {
                        handler.execute(args { put("timeout_seconds", 60) })
                    }

                assertTrue(error.message!!.contains("appops set ${DisplayToolsTestDeps.PACKAGE} WRITE_SETTINGS allow"))
            }

        @Test
        fun `fails when Android refuses the write`() =
            runTest {
                every { t.settings.setScreenOffTimeout(any()) } returns false

                assertThrows<McpToolException.ActionFailed> { handler.execute(args { put("timeout_seconds", 60) }) }
            }
    }

    @Nested
    @DisplayName("set_auto_rotate and set_rotation")
    inner class Rotation {
        @Test
        fun `turns auto-rotate on`() =
            runTest {
                val text = displayTextOf(SetAutoRotateHandler(t.deps).execute(args { put("enabled", true) }))

                assertEquals("Auto-rotate turned on", text)
                verify { t.settings.setAutoRotate(true) }
            }

        @Test
        fun `requires the enabled flag`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { SetAutoRotateHandler(t.deps).execute(null) }
            }

        @Test
        fun `turns auto-rotate off before forcing the rotation`() =
            runTest {
                SetRotationHandler(t.deps).execute(args { put("rotation", 270) })

                verifyOrder {
                    t.settings.setAutoRotate(false)
                    t.settings.setUserRotation(3)
                }
            }

        @Test
        fun `rejects a rotation that is not a quarter turn`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    SetRotationHandler(t.deps).execute(args { put("rotation", 45) })
                }
            }
    }

    @Nested
    @DisplayName("set_brightness")
    inner class SetBrightness {
        private val handler = SetBrightnessHandler(t.deps)

        @Test
        fun `sets a level and turns adaptive brightness off`() =
            runTest {
                handler.execute(args { put("level", 128) })

                verify { t.settings.setAutoBrightness(false) }
                verify { t.settings.setBrightness(128) }
            }

        @Test
        fun `converts a percentage to a level`() =
            runTest {
                handler.execute(args { put("percent", 100) })

                verify { t.settings.setBrightness(255) }
            }

        @Test
        fun `turns adaptive brightness on without touching the level`() =
            runTest {
                handler.execute(args { put("auto", true) })

                verify { t.settings.setAutoBrightness(true) }
                verify(exactly = 0) { t.settings.setBrightness(any()) }
            }

        @Test
        fun `rejects no value, both a level and a percentage, or values out of range`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(args {}) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(
                        args {
                            put("level", 1)
                            put("percent", 1)
                        },
                    )
                }
                assertThrows<McpToolException.InvalidParams> { handler.execute(args { put("level", 256) }) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(args { put("percent", -1) }) }
            }
    }

    @Nested
    @DisplayName("set_dark_mode")
    inner class SetDarkMode {
        private val handler = SetDarkModeHandler(t.deps)

        @Test
        fun `runs the elevated night command for each mode`() =
            runTest {
                coEvery { t.elevated.run(any(), any()) } returns DisplayToolsTestDeps.OK

                handler.execute(args { put("mode", "dark") })
                handler.execute(args { put("mode", "light") })
                handler.execute(args { put("mode", "auto") })

                coVerify { t.elevated.run("cmd uimode night yes", any()) }
                coVerify { t.elevated.run("cmd uimode night no", any()) }
                coVerify { t.elevated.run("cmd uimode night auto", any()) }
            }

        @Test
        fun `rejects an unknown mode without running anything`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(args { put("mode", "dark; reboot") }) }
                coVerify(exactly = 0) { t.elevated.run(any(), any()) }
            }

        @Test
        fun `fails when the command exits non-zero`() =
            runTest {
                coEvery { t.elevated.run(any(), any()) } returns ElevatedCommandResult(255, "Error", false)

                assertThrows<McpToolException.ActionFailed> { handler.execute(args { put("mode", "dark") }) }
            }
    }

    @Nested
    @DisplayName("set_keep_screen_on")
    inner class SetKeepScreenOn {
        private val handler = SetKeepScreenOnHandler(t.deps)

        @Test
        fun `holds the screen on for the given time`() =
            runTest {
                handler.execute(args { put("hold_seconds", 600) })

                verify { t.power.holdScreenOn(600_000L) }
            }

        @Test
        fun `releases the hold with zero`() =
            runTest {
                every { t.power.releaseScreenOn() } returns true

                val text = displayTextOf(handler.execute(args { put("hold_seconds", 0) }))

                assertEquals("Keep-screen-on hold released", text)
            }

        @Test
        fun `turns stay awake while charging on for every charger`() =
            runTest {
                handler.execute(args { put("while_plugged_in", true) })

                verify { t.settings.setStayOnWhilePluggedIn(7) }
            }

        @Test
        fun `names the adb command when WRITE_SECURE_SETTINGS is missing`() =
            runTest {
                every { t.settings.canWriteSecureSettings() } returns false

                val error =
                    assertThrows<McpToolException.PermissionDenied> {
                        handler.execute(args { put("while_plugged_in", true) })
                    }

                assertTrue(error.message!!.contains("pm grant ${DisplayToolsTestDeps.PACKAGE}"))
            }

        @Test
        fun `reports a missing WAKE_LOCK permission`() =
            runTest {
                every { t.power.holdScreenOn(any()) } throws SecurityException("WAKE_LOCK")

                assertThrows<McpToolException.PermissionDenied> { handler.execute(args { put("hold_seconds", 5) }) }
            }

        @Test
        fun `rejects no value or a hold out of range`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(args { put("hold_seconds", 90_000) }) }
            }
    }
}
