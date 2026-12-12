package com.danielealbano.androidremotecontrolmcp.services.display

import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [PinUnlocker] reading the PIN pad through [LockScreenPad]. To bring the pad up it first looks at the screen as it
 * is, then swipes up, then asks Android to dismiss the lock screen (which shows the credential prompt of a secure
 * lock screen, or unlocks a device a trust agent keeps unlocked). After the last digit it waits for an automatic
 * confirmation, presses the enter key when the device is still locked, and reports [PinUnlockOutcome.UNLOCKED] only
 * once [ScreenPowerController.state] says the device is unlocked.
 *
 * A singleton: one call types at a time, and the [UnlockPinStore.revision] of a stored PIN that failed is remembered
 * (not the PIN) until the device is seen unlocked or another PIN is stored.
 */
@Singleton
class PinUnlockerImpl
    @Inject
    constructor(
        private val pinStore: UnlockPinStore,
        private val power: ScreenPowerController,
        private val keyguard: KeyguardController,
        private val pad: LockScreenPad,
    ) : PinUnlocker {
        private val typing = Mutex()

        @Volatile
        private var failedRevision: String? = null

        override suspend fun unlock(): PinUnlockOutcome {
            if (!typing.tryLock()) return PinUnlockOutcome.BUSY
            return try {
                unlockOnce()
            } finally {
                typing.unlock()
            }
        }

        private suspend fun unlockOnce(): PinUnlockOutcome {
            val revision = pinStore.revision()
            val pin = pinStore.readPin() ?: return PinUnlockOutcome.NO_PIN
            return try {
                val outcome =
                    when {
                        isUnlocked() -> PinUnlockOutcome.ALREADY_UNLOCKED
                        revision != null && revision == failedRevision -> PinUnlockOutcome.BLOCKED_AFTER_FAILURE
                        else -> typeAndVerify(pin)
                    }
                recordOutcome(outcome, revision)
                outcome
            } finally {
                pin.fill(WIPED)
            }
        }

        private fun recordOutcome(
            outcome: PinUnlockOutcome,
            revision: String?,
        ) {
            when (outcome) {
                PinUnlockOutcome.UNLOCKED, PinUnlockOutcome.ALREADY_UNLOCKED -> failedRevision = null
                PinUnlockOutcome.STILL_LOCKED, PinUnlockOutcome.KEY_PRESS_FAILED -> failedRevision = revision
                else -> Unit
            }
        }

        private suspend fun typeAndVerify(pin: CharArray): PinUnlockOutcome {
            var dismissRequest: String? = null
            val keys =
                pollPad(FIRST_LOOK_MS)
                    ?: pollPad(BOUNCER_WAIT_MS, before = { pad.swipeUp() })
                    ?: pollPad(BOUNCER_WAIT_MS, before = { dismissRequest = keyguard.requestDismiss() })
            return try {
                when {
                    keys == null && isUnlocked() -> PinUnlockOutcome.UNLOCKED
                    keys == null -> PinUnlockOutcome.PAD_NOT_FOUND
                    keys.simPrompt -> PinUnlockOutcome.SIM_PROMPT
                    !typeDigits(keys, pin) -> PinUnlockOutcome.KEY_PRESS_FAILED
                    else -> confirm(keys)
                }
            } finally {
                dismissRequest?.let { keyguard.awaitDismiss(it, FORGET_TIMEOUT_MS) }
            }
        }

        /** Runs [before] unless the device is unlocked, then waits up to [waitMs] for the pad (or for an unlock). */
        private suspend fun pollPad(
            waitMs: Long,
            before: suspend () -> Unit = {},
        ): PinPad? {
            if (!isUnlocked()) before()
            var waited = 0L
            var found = pad.findPad()
            while (found == null && waited < waitMs && !isUnlocked()) {
                delay(POLL_MS)
                waited += POLL_MS
                found = pad.findPad()
            }
            return found
        }

        private suspend fun typeDigits(
            keys: PinPad,
            pin: CharArray,
        ): Boolean {
            for (digit in pin) {
                val key = keys.digits[digit]
                if (key == null || !pad.press(key)) return false
                delay(KEY_INTERVAL_MS)
            }
            return true
        }

        private suspend fun confirm(keys: PinPad): PinUnlockOutcome {
            if (!waitUnlocked(AUTO_CONFIRM_WAIT_MS)) {
                keys.enter?.let { pad.press(it) }
            }
            return if (waitUnlocked(VERIFY_WAIT_MS)) PinUnlockOutcome.UNLOCKED else PinUnlockOutcome.STILL_LOCKED
        }

        private suspend fun waitUnlocked(waitMs: Long): Boolean {
            var waited = 0L
            while (!isUnlocked() && waited < waitMs) {
                delay(POLL_MS)
                waited += POLL_MS
            }
            return isUnlocked()
        }

        private fun isUnlocked(): Boolean {
            val state = power.state()
            return !state.keyguardLocked && !state.deviceLocked
        }

        private companion object {
            const val WIPED = '\u0000'
            const val FIRST_LOOK_MS = 300L
            const val BOUNCER_WAIT_MS = 1_500L
            const val POLL_MS = 100L
            const val KEY_INTERVAL_MS = 80L
            const val AUTO_CONFIRM_WAIT_MS = 700L
            const val VERIFY_WAIT_MS = 3_000L
            const val FORGET_TIMEOUT_MS = 1L
        }
    }
