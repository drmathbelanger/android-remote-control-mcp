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

/** What `set_flashlight` asks for: a [cameraId] (null for the first back flash) and a [strengthLevel] (on only). */
data class TorchRequest(
    val cameraId: String?,
    val enabled: Boolean,
    val strengthLevel: Int?,
)

/** The device's torches (the camera flash units used as a flashlight), through Android's `CameraManager`. */
interface TorchController {
    /**
     * Every flash unit and its torch mode, read from Android's torch callback, which is registered for this call
     * only and always unregistered before it returns.
     */
    suspend fun states(): List<TorchState>

    /**
     * Turns the torch of [request] on or off; the returned state is the requested one (Android applies it at once).
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.InvalidParams the camera has no flash
     *   unit, or the strength level is out of range or not supported
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed the device has no flash
     *   unit, or Android refused the change (camera in use or disabled)
     */
    suspend fun set(request: TorchRequest): TorchState
}
