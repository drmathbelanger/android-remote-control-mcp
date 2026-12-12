package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.hardware.camera2.CameraMetadata
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException

/** A camera with a flash unit, as Android's camera characteristics describe it. */
internal data class FlashCamera(
    val id: String,
    val lensFacing: String,
    val maxStrengthLevel: Int,
    val defaultStrengthLevel: Int,
)

/** Picks the flash units a torch request acts on and checks its strength level. */
internal object TorchTargets {
    const val FACING_BACK = "back"
    const val FACING_FRONT = "front"
    const val FACING_EXTERNAL = "external"
    const val FACING_UNKNOWN = "unknown"

    /**
     * The camera to turn on: the one named [cameraId], or for null the first back camera with a flash unit (the first
     * one of all when none faces back).
     */
    fun resolve(
        cameras: List<FlashCamera>,
        cameraId: String?,
    ): FlashCamera {
        if (cameras.isEmpty()) {
            throw McpToolException.ActionFailed(
                "Android lists no camera flash unit right now: the phone has none, or its camera service is " +
                    "restarting (try again in a few seconds)",
            )
        }
        val camera =
            if (cameraId == null) {
                cameras.firstOrNull { it.lensFacing == FACING_BACK } ?: cameras.first()
            } else {
                cameras.firstOrNull { it.id == cameraId }
            }
        return camera ?: throw McpToolException.InvalidParams(
            "Camera '$cameraId' has no flash unit; the cameras with one are: ${cameras.joinToString { it.id }}",
        )
    }

    /** The strength level an `enabled` [request] asks of [camera], checked; null when it asks for none. */
    fun strengthLevel(
        camera: FlashCamera,
        request: TorchRequest,
    ): Int? {
        val level = request.strengthLevel ?: return null
        val problem =
            when {
                camera.maxStrengthLevel <= 1 -> {
                    "The torch of camera '${camera.id}' has no adjustable brightness: omit 'strength_level'"
                }

                level !in 1..camera.maxStrengthLevel -> {
                    "Parameter 'strength_level' must be between 1 and ${camera.maxStrengthLevel} for camera " +
                        "'${camera.id}', got: $level"
                }

                else -> {
                    null
                }
            }
        if (problem != null) throw McpToolException.InvalidParams(problem)
        return level
    }

    /** Refuses a strength level on a request that turns the torch off. */
    fun checkOff(request: TorchRequest) {
        if (request.strengthLevel != null) {
            throw McpToolException.InvalidParams("Parameter 'strength_level' applies only when 'enabled' is true")
        }
    }

    /**
     * The cameras a request to turn off acts on: the one named [cameraId] even when Android does not list it as a
     * flash unit now; otherwise every flash unit, and when Android lists none, every camera it lists ([allCameraIds]),
     * so that a torch left on can always be turned off.
     */
    fun offTargets(
        cameraId: String?,
        cameras: List<FlashCamera>,
        allCameraIds: () -> List<String>,
    ): List<String> =
        when {
            cameraId != null -> listOf(cameraId)
            cameras.isNotEmpty() -> cameras.map { it.id }
            else -> allCameraIds()
        }

    /** The state of [camera] once Android accepted [mode] (and [strengthLevel], null when none was set). */
    fun state(
        camera: FlashCamera,
        mode: TorchMode,
        strengthLevel: Int?,
    ): TorchState =
        TorchState(
            camera.id,
            camera.lensFacing,
            mode,
            strengthLevel,
            camera.maxStrengthLevel,
            camera.defaultStrengthLevel,
        )

    /** The state of the camera [cameraId] once turned off, described from [cameras] when it is one of them. */
    fun offState(
        cameraId: String,
        cameras: List<FlashCamera>,
    ): TorchState {
        val camera = cameras.firstOrNull { it.id == cameraId } ?: FlashCamera(cameraId, FACING_UNKNOWN, 1, 1)
        return state(camera, TorchMode.OFF, null)
    }

    /** The name of an Android `LENS_FACING` value. */
    fun facingName(facing: Int?): String =
        when (facing) {
            CameraMetadata.LENS_FACING_BACK -> FACING_BACK
            CameraMetadata.LENS_FACING_FRONT -> FACING_FRONT
            CameraMetadata.LENS_FACING_EXTERNAL -> FACING_EXTERNAL
            else -> FACING_UNKNOWN
        }
}
