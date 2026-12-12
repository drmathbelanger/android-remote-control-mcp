package com.danielealbano.androidremotecontrolmcp.services.display

import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ScreenPowerController] over [PowerManager] and [KeyguardManager].
 *
 * The screen-on wake lock levels are deprecated in favour of a window flag, but a service has no window of its own:
 * a wake lock is the only public way for it to turn the screen on or keep it on.
 */
@Singleton
class ScreenPowerControllerImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : ScreenPowerController {
        private val powerManager: PowerManager
            get() = context.getSystemService(PowerManager::class.java)

        private val keyguardManager: KeyguardManager
            get() = context.getSystemService(KeyguardManager::class.java)

        private val holdLock = Any()
        private var hold: PowerManager.WakeLock? = null
        private var holdUntil = 0L

        override fun state(): ScreenPowerState =
            ScreenPowerState(
                interactive = powerManager.isInteractive,
                keyguardLocked = keyguardManager.isKeyguardLocked,
                deviceLocked = keyguardManager.isDeviceLocked,
                keyguardSecure = keyguardManager.isKeyguardSecure,
                deviceSecure = keyguardManager.isDeviceSecure,
            )

        override suspend fun wakeUp(): Boolean {
            if (powerManager.isInteractive) return true
            val wakeLock = newWakeLock(WAKE_UP_FLAGS, WAKE_UP_TAG)
            val acquired =
                try {
                    wakeLock.acquire(WAKE_UP_HOLD_MS)
                    true
                } catch (e: SecurityException) {
                    Log.w(TAG, "Wake lock refused", e)
                    false
                }
            try {
                var waitedMs = 0L
                while (acquired && !powerManager.isInteractive && waitedMs < WAKE_UP_WAIT_MS) {
                    delay(POLL_MS)
                    waitedMs += POLL_MS
                }
            } finally {
                if (wakeLock.isHeld) wakeLock.release()
            }
            return powerManager.isInteractive
        }

        override fun holdScreenOn(durationMs: Long) {
            synchronized(holdLock) {
                hold?.takeIf { it.isHeld }?.release()
                val wakeLock = newWakeLock(HOLD_FLAGS, HOLD_TAG)
                wakeLock.setReferenceCounted(false)
                wakeLock.acquire(durationMs)
                hold = wakeLock
                holdUntil = SystemClock.elapsedRealtime() + durationMs
            }
        }

        override fun releaseScreenOn(): Boolean =
            synchronized(holdLock) {
                val held = hold?.isHeld == true
                if (held) hold?.release()
                hold = null
                held
            }

        override fun screenOnHoldRemainingMs(): Long? =
            synchronized(holdLock) {
                if (hold?.isHeld == true) (holdUntil - SystemClock.elapsedRealtime()).coerceAtLeast(0L) else null
            }

        private fun newWakeLock(
            flags: Int,
            tag: String,
        ): PowerManager.WakeLock = powerManager.newWakeLock(flags, tag)

        private companion object {
            const val TAG = "MCP:ScreenPower"
            const val WAKE_UP_TAG = "arc:wake_screen"
            const val HOLD_TAG = "arc:keep_screen_on"
            const val WAKE_UP_HOLD_MS = 3_000L
            const val WAKE_UP_WAIT_MS = 1_500L
            const val POLL_MS = 50L

            @Suppress("DEPRECATION")
            const val WAKE_UP_FLAGS =
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or
                    PowerManager.ON_AFTER_RELEASE

            @Suppress("DEPRECATION")
            const val HOLD_FLAGS = PowerManager.SCREEN_BRIGHT_WAKE_LOCK
        }
    }
