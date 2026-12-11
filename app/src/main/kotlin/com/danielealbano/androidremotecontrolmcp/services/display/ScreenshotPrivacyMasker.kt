package com.danielealbano.androidremotecontrolmcp.services.display

import android.graphics.Bitmap
import com.danielealbano.androidremotecontrolmcp.mcp.tools.getFreshWindows
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyModeManager
import com.danielealbano.androidremotecontrolmcp.services.mcp.AccessibilityToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps
import javax.inject.Inject

/** Masks what Privacy Mode flags on a full-screen screenshot before it is saved. */
interface ScreenshotPrivacyMasker {
    /**
     * [bitmap] with opaque boxes over the screen content Privacy Mode flags, as `get_screen_state` masks its
     * screenshot, or [bitmap] itself when Privacy Mode is off. A new bitmap is returned only when something was masked.
     */
    suspend fun mask(bitmap: Bitmap): Bitmap
}

/**
 * [ScreenshotPrivacyMasker] over the same fresh accessibility read, privacy pipeline and redactor as
 * `get_screen_state`. With Privacy Mode off it does nothing at all (no read, no detection).
 */
class ScreenshotPrivacyMaskerImpl
    @Inject
    constructor(
        private val accessibility: AccessibilityToolDeps,
        private val privacy: PrivacyToolDeps,
        private val privacyModeManager: PrivacyModeManager,
    ) : ScreenshotPrivacyMasker {
        override suspend fun mask(bitmap: Bitmap): Bitmap {
            if (!privacyModeManager.currentConfig().enabled) return bitmap
            val provider = accessibility.accessibilityServiceProvider
            val windows = getFreshWindows(accessibility.treeParser, provider, accessibility.nodeCache)
            val flagged = privacy.privacyToolGate.tree(windows).flaggedBounds
            val screen = provider.getScreenInfo()
            return privacy.screenshotRedactor.mask(bitmap, flagged, screen.width, screen.height)
        }
    }
