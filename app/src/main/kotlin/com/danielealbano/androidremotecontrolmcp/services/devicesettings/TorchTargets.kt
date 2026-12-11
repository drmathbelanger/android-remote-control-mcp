package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException

/** A camera with a flash unit, as Android's camera characteristics describe it. */
internal data class FlashCamera(
    val id: String,
    val lensFacing: String,
    val maxStrengthLevel: Int,
    val defaultStrengthLevel: Int,
)

/** Picks the flash unit a torch request acts on and checks its strength level. */
internal object TorchTargets {
    const val FACING_BACK = "back"
    const val FACING_FRONT = "front"
    const val FACING_EXTERNAL = "external"
    const val FACING_UNKNOWN = "unknown"

    /**
     * The camera named [cameraId], or for null the first back camera with a flash unit (the first one of all when
     * none faces back).
     */
    fun resolve(
        cameras: List<FlashCamera>,
        cameraId: String?,
    ): FlashCamera {
        if (cameras.isEmpty()) {
            throw McpToolException.ActionFailed("This device has no camera flash unit to use as a flashlight")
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

    /** The strength level [request] asks of [camera], checked; null when it asks for none. */
    fun strengthLevel(
        camera: FlashCamera,
        request: TorchRequest,
    ): Int? {
        val level = request.strengthLevel ?: return null
        val problem =
            when {
                !request.enabled -> {
                    "Parameter 'strength_level' applies only when 'enabled' is true"
                }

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
}
