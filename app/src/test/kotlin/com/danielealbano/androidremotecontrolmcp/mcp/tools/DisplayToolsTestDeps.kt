package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStore
import com.danielealbano.androidremotecontrolmcp.services.accessibility.AccessibilityServiceProvider
import com.danielealbano.androidremotecontrolmcp.services.display.DisplaySettingsController
import com.danielealbano.androidremotecontrolmcp.services.display.KeyguardController
import com.danielealbano.androidremotecontrolmcp.services.display.PinUnlocker
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenPowerController
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenPowerState
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingController
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenshotFileWriter
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenshotPrivacyMasker
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayCaptureDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayLockDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.DisplayToolDeps
import com.danielealbano.androidremotecontrolmcp.services.screencapture.ScreenCaptureProvider
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.mockk.every
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent

/** The mocked dependencies of the display tools, and the [DisplayToolDeps] built from them. */
internal class DisplayToolsTestDeps {
    val power = mockk<ScreenPowerController>(relaxed = true)
    val settings = mockk<DisplaySettingsController>(relaxed = true)
    val elevated = mockk<ElevatedCommandRunner>()
    val keyguard = mockk<KeyguardController>(relaxed = true)
    val unlocker = mockk<PinUnlocker>()
    val pinStore = mockk<UnlockPinStore>(relaxed = true)
    val accessibility = mockk<AccessibilityServiceProvider>(relaxed = true)
    val screenCapture = mockk<ScreenCaptureProvider>(relaxed = true)
    val masker = mockk<ScreenshotPrivacyMasker>()
    val writer = mockk<ScreenshotFileWriter>()
    val recording = mockk<ScreenRecordingController>(relaxed = true)

    val deps =
        DisplayToolDeps(
            power,
            settings,
            elevated,
            DisplayLockDeps(keyguard, unlocker, pinStore, accessibility),
            DisplayCaptureDeps(screenCapture, masker, writer, recording),
        )

    init {
        every { settings.packageName() } returns PACKAGE
        givenState()
    }

    /** Makes [ScreenPowerController.state] report the given state. */
    fun givenState(
        interactive: Boolean = true,
        keyguardLocked: Boolean = false,
        secure: Boolean = true,
    ) {
        every { power.state() } returns ScreenPowerState(interactive, keyguardLocked, keyguardLocked, secure, secure)
    }

    companion object {
        const val PACKAGE = "com.example.arc"

        /** A successful elevated command result. */
        val OK = ElevatedCommandResult(exitCode = 0, output = "", truncated = false)
    }
}

/** The text of the first content item of [result]. */
internal fun displayTextOf(result: CallToolResult): String = (result.content[0] as TextContent).text
