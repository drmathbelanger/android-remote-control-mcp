package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStore
import com.danielealbano.androidremotecontrolmcp.services.accessibility.AccessibilityServiceProvider
import com.danielealbano.androidremotecontrolmcp.services.display.DisplaySettingsController
import com.danielealbano.androidremotecontrolmcp.services.display.KeyguardController
import com.danielealbano.androidremotecontrolmcp.services.display.PinUnlocker
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenPowerController
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingController
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenshotFileWriter
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenshotPrivacyMasker
import com.danielealbano.androidremotecontrolmcp.services.screencapture.ScreenCaptureProvider
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import javax.inject.Inject

/** What the display and power tools act through: the screen power, the display settings and the elevated shell. */
class DisplayToolDeps
    @Inject
    constructor(
        val power: ScreenPowerController,
        val settings: DisplaySettingsController,
        val elevated: ElevatedCommandRunner,
        val lock: DisplayLockDeps,
        val capture: DisplayCaptureDeps,
    )

/** What the lock screen tools act through: the lock screen, the PIN unlocker, the stored PIN, accessibility. */
class DisplayLockDeps
    @Inject
    constructor(
        val keyguard: KeyguardController,
        val unlocker: PinUnlocker,
        val unlockPinStore: UnlockPinStore,
        val accessibilityServiceProvider: AccessibilityServiceProvider,
    )

/** What the screen capture tools act through: the screenshot, its Privacy Mode mask, its file, and the recording. */
class DisplayCaptureDeps
    @Inject
    constructor(
        val screenCaptureProvider: ScreenCaptureProvider,
        val privacyMasker: ScreenshotPrivacyMasker,
        val screenshotWriter: ScreenshotFileWriter,
        val recording: ScreenRecordingController,
    )
