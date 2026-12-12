package com.danielealbano.androidremotecontrolmcp.services.telephony

/**
 * The calls Telecom shares with this app's call companion service ([CallCompanionService]). Telecom binds that
 * service only during calls, and only once the app may manage ongoing calls (the `MANAGE_ONGOING_CALLS` app op);
 * it is then the public way for an app that is not the phone app to send DTMF tones and to route or mute a call.
 */
interface CallCompanion {
    /** The `adb` command that lets Telecom bind the companion service, from the next call on. */
    val grantCommand: String

    /** Whether Telecom has bound the companion service (it does so only while a call exists). */
    fun isConnected(): Boolean

    /** Plays [digits] (`0`-`9`, `*`, `#`, and `,` for a pause) on the active call; false when no call is active. */
    suspend fun sendDtmf(digits: String): Boolean

    /** Routes the calls to the speaker, or back to the earpiece or wired headset; false when not connected. */
    fun setSpeaker(on: Boolean): Boolean

    /** Mutes or unmutes the calls' microphone; false when not connected. */
    fun setMuted(muted: Boolean): Boolean
}
