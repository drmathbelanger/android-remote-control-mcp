package com.danielealbano.androidremotecontrolmcp.services.telephony

import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import kotlinx.coroutines.delay

private const val POLL_INTERVAL_MS = 100L
private const val POLLS = 10

private val CALL_MODES = setOf(AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)

/** The in-call audio with whether Telecom has bound the call companion service. */
data class InCallAudioState(
    val snapshot: CallAudioSnapshot,
    val companionConnected: Boolean,
)

/**
 * The speakerphone and microphone mute of a call. Each change goes through the call companion when Telecom has bound
 * it (Telecom then routes and mutes the call itself), otherwise through `AudioManager`; the state is then read back
 * for up to 1 s and the result is what Android reports, never what was asked. A speaker request Android did not
 * apply is withdrawn, so it cannot linger after the call.
 */
class InCallAudioController(
    private val platform: InCallAudioPlatform,
    private val callCompanion: CallCompanion,
) {
    suspend fun state(): InCallAudioState = InCallAudioState(platform.snapshot(), callCompanion.isConnected())

    suspend fun setSpeaker(on: Boolean): InCallAudioState {
        requireCall()
        val viaCompanion = callCompanion.setSpeaker(on)
        val requested = viaCompanion || platform.requestSpeaker(on)
        val reached = if (requested) waitFor { isSpeaker(it) == on } else null
        if (reached == null && !viaCompanion && on) platform.requestSpeaker(false)
        return InCallAudioState(reached ?: notApplied(speakerMessage(on)), callCompanion.isConnected())
    }

    suspend fun setMuted(muted: Boolean): InCallAudioState {
        requireCall()
        if (!callCompanion.setMuted(muted)) platform.setMicrophoneMute(muted)
        val reached = waitFor { it.microphoneMuted == muted }
        return InCallAudioState(reached ?: notApplied(muteMessage(muted)), callCompanion.isConnected())
    }

    private suspend fun requireCall() {
        if (platform.snapshot().mode !in CALL_MODES && !callCompanion.isConnected()) {
            throw McpToolException.ActionFailed(NO_CALL_MESSAGE)
        }
    }

    /** The first snapshot matching [reached] within 1 s, or null. */
    private suspend fun waitFor(reached: (CallAudioSnapshot) -> Boolean): CallAudioSnapshot? {
        var match: CallAudioSnapshot? = null
        var polls = 0
        while (match == null && polls < POLLS) {
            delay(POLL_INTERVAL_MS)
            match = platform.snapshot().takeIf(reached)
            polls++
        }
        return match
    }

    private fun speakerMessage(on: Boolean): String {
        val change = if (on) "move the call to" else "take the call off"
        val routeOwner = "During a SIM call Android usually lets only the phone app change the route of the call. "
        val hint = if (callCompanion.isConnected()) TELECOM_REFUSED else routeOwner + companionHint()
        return "Android did not $change the speaker. $hint"
    }

    private fun muteMessage(muted: Boolean): String {
        val hint = if (callCompanion.isConnected()) TELECOM_REFUSED else companionHint()
        return "Android did not ${if (muted) "mute" else "unmute"} the microphone of the call. $hint"
    }

    private fun companionHint(): String =
        "Let Telecom bind this app's call companion service, which applies to the next call: " +
            callCompanion.grantCommand

    private fun notApplied(message: String): Nothing = throw McpToolException.ActionFailed(message)

    companion object {
        private const val TELECOM_REFUSED = "The call companion service is bound, and Telecom did not apply it."

        const val NO_CALL_MESSAGE = "No call in progress: the speakerphone, the mute and DTMF tones apply to a call"

        /** Whether [state] routes the call to the built-in speaker. */
        fun isSpeaker(state: CallAudioSnapshot) = state.communicationDevice == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    }
}
