package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import java.util.concurrent.atomic.AtomicReference

/**
 * The cameras with a flash unit, built from Android's camera characteristics ([cameraIds], then [describe] for each),
 * never from a torch callback, which only tells their torch mode. The last non-empty list is kept: when Android lists
 * no flash unit for a moment (its camera service restarting), the flash units known before are used instead, so a
 * torch that is on can still be turned off.
 */
internal class FlashCameraCatalog(
    private val cameraIds: () -> List<String>,
    private val describe: (String) -> FlashCamera?,
) {
    private val known = AtomicReference<List<FlashCamera>>(emptyList())

    /** The flash units Android lists now, or the last ones it listed when it lists none. */
    fun flashCameras(): List<FlashCamera> {
        val listed = cameraIds().mapNotNull(describe)
        if (listed.isNotEmpty()) known.set(listed)
        return listed.ifEmpty { known.get() }
    }

    /** Every camera id Android lists now, with a flash unit or not. */
    fun allCameraIds(): List<String> = cameraIds()
}

/** Every camera id this manager lists, or none when Android cannot list them now. */
internal fun CameraManager.cameraIdsOrEmpty(): List<String> =
    try {
        cameraIdList.toList()
    } catch (_: CameraAccessException) {
        emptyList()
    }

/** The camera [id] as a [FlashCamera] when its characteristics say it has a flash unit, null otherwise. */
internal fun CameraManager.flashCameraOrNull(id: String): FlashCamera? {
    val characteristics =
        try {
            getCameraCharacteristics(id)
        } catch (_: CameraAccessException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    val flash = characteristics?.takeIf { it.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
    return flash?.let { found ->
        FlashCamera(
            id = id,
            lensFacing = TorchTargets.facingName(found.get(CameraCharacteristics.LENS_FACING)),
            maxStrengthLevel = found.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1,
            defaultStrengthLevel = found.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL) ?: 1,
        )
    }
}
