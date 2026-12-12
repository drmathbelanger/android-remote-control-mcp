package com.danielealbano.androidremotecontrolmcp.services.devicesettings

/** The torch mode of a flash unit as Android last reported it. */
enum class TorchMode(
    val wireName: String,
) {
    ON("on"),
    OFF("off"),

    /** The camera is in use or disabled, so its torch cannot be turned on now. */
    UNAVAILABLE("unavailable"),

    /** Android did not report this torch in time. */
    UNKNOWN("unknown"),
}

/**
 * A camera with a flash unit. [maxStrengthLevel] is 1 when its brightness cannot be set; [strengthLevel] is null when
 * it could not be read.
 */
data class TorchState(
    val cameraId: String,
    val lensFacing: String,
    val mode: TorchMode,
    val strengthLevel: Int?,
    val maxStrengthLevel: Int,
    val defaultStrengthLevel: Int,
)

/**
 * What `set_flashlight` asks for: a [cameraId] (null for the first back flash to turn on, or every flash unit to turn
 * off) and a [strengthLevel] (on only).
 */
data class TorchRequest(
    val cameraId: String?,
    val enabled: Boolean,
    val strengthLevel: Int?,
)

/** The device's torches (the camera flash units used as a flashlight), through Android's `CameraManager`. */
interface TorchController {
    /**
     * Every flash unit, from the camera characteristics (the last ones listed when Android lists none for a moment),
     * and its torch mode, read from Android's torch callback, which is registered for this call only and always
     * unregistered before it returns.
     */
    suspend fun states(): List<TorchState>

    /**
     * Turns a torch on, or turns torches off, and returns the state of each camera changed (Android applies a change
     * at once). Turning on acts on one flash unit; turning off acts on the camera named in [request], even one Android
     * does not list as a flash unit at that moment, or else on every flash unit (every camera when Android lists none),
     * so that a torch left on can always be turned off.
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.InvalidParams the camera to turn on has no
     *   flash unit, or the strength level is out of range, not supported, or given to turn off
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed no flash unit is listed to
     *   turn on, or Android refused every change asked (camera in use or disabled)
     */
    suspend fun set(request: TorchRequest): List<TorchState>
}
