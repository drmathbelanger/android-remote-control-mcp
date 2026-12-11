package com.danielealbano.androidremotecontrolmcp.services.telephony

import android.content.Context
import android.telecom.CallAudioState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import javax.inject.Inject

private const val DTMF_PAUSE = ','
private const val TONE_MS = 250L
private const val GAP_MS = 150L
private const val PAUSE_MS = 2_000L

/** [CallCompanion] over [CallCompanionRegistry]: each tone plays for 250 ms, a `,` waits 2 s. */
class TelecomCallCompanion
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : CallCompanion {
        override val grantCommand: String
            get() = TelephonyAccess.appOpCommand(context.packageName, TelephonyAccess.MANAGE_ONGOING_CALLS_OP)

        override fun isConnected(): Boolean = CallCompanionRegistry.service() != null

        override suspend fun sendDtmf(digits: String): Boolean {
            val call = CallCompanionRegistry.activeCall() ?: return false
            digits.forEach { digit ->
                if (digit == DTMF_PAUSE) {
                    delay(PAUSE_MS)
                } else {
                    call.playDtmfTone(digit)
                    try {
                        delay(TONE_MS)
                    } finally {
                        call.stopDtmfTone()
                    }
                    delay(GAP_MS)
                }
            }
            return true
        }

        @Suppress("DEPRECATION")
        override fun setSpeaker(on: Boolean): Boolean {
            val service = CallCompanionRegistry.service() ?: return false
            service.setAudioRoute(if (on) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)
            return true
        }

        override fun setMuted(muted: Boolean): Boolean {
            val service = CallCompanionRegistry.service() ?: return false
            service.setMuted(muted)
            return true
        }
    }
