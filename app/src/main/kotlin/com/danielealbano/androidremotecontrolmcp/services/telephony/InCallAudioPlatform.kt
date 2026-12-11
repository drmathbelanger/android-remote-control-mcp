package com.danielealbano.androidremotecontrolmcp.services.telephony

/**
 * The audio of calls as `AudioManager` reports it: [mode] is an `AudioManager.MODE_*`, the devices are
 * `AudioDeviceInfo.TYPE_*` values, [communicationDevice] null when Android reports none.
 */
data class CallAudioSnapshot(
    val mode: Int,
    val microphoneMuted: Boolean,
    val communicationDevice: Int?,
    val availableDevices: List<Int>,
)

/** The seam over `AudioManager` for the in-call audio tools, returning plain data so the logic is unit-testable. */
interface InCallAudioPlatform {
    suspend fun snapshot(): CallAudioSnapshot

    /**
     * Asks Android to use the built-in speaker for communication ([on]) or drops this app's request; false when no
     * speaker is available or Android refused. During a SIM call the phone app usually owns the route, so the
     * caller reads the state back.
     */
    suspend fun requestSpeaker(on: Boolean): Boolean

    /** `AudioManager.setMicrophoneMute`, which Android ignores silently without `MODIFY_AUDIO_SETTINGS`. */
    suspend fun setMicrophoneMute(muted: Boolean)
}
