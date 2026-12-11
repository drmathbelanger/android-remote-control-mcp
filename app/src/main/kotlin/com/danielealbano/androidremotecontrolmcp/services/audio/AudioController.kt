package com.danielealbano.androidremotecontrolmcp.services.audio

/**
 * Volume, ringer mode and Do Not Disturb, read and changed through Android's public audio and notification APIs.
 *
 * Changes that Android ties to Do Not Disturb (silencing the ringer, muting the ring or notification stream, changing
 * the interruption filter) throw [com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.PermissionDenied]
 * naming the adb command that grants the access when this app lacks it.
 */
interface AudioController {
    /** Every stream's volume, the ringer mode, Do Not Disturb, the audio mode and the output devices. */
    fun state(): AudioState

    /** The volume of [stream]. */
    fun streamVolume(stream: AudioStream): StreamVolume

    /** Sets [stream] to [index] (in its range), showing Android's volume panel when [showUi]; returns the result. */
    fun setVolume(
        stream: AudioStream,
        index: Int,
        showUi: Boolean,
    ): StreamVolume

    /** Applies [direction] to [stream] [steps] times (once for the mute directions); returns the result. */
    fun adjustVolume(
        stream: AudioStream,
        direction: VolumeDirection,
        steps: Int,
        showUi: Boolean,
    ): StreamVolume

    /** Sets the ringer mode; returns the mode Android reports afterwards, which can differ (no vibrator). */
    fun setRingerMode(mode: RingerMode): RingerMode?

    /** Do Not Disturb as Android reports it. */
    fun dndState(): DndState

    /** Sets Do Not Disturb to [mode]; returns the state Android reports afterwards. */
    fun setDnd(mode: DndMode): DndState
}
