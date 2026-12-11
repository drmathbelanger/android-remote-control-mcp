package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import javax.inject.Inject

/**
 * [TorchController] on Android's `CameraManager`: `setTorchMode`, `turnOnTorchWithStrengthLevel`,
 * `getTorchStrengthLevel` (API 33) and a torch callback registered for one read at a time.
 */
class TorchControllerImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : TorchController {
        private val cameraManager: CameraManager
            get() = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

        override suspend fun states(): List<TorchState> {
            val cameras = withContext(ioDispatcher) { flashCameras() }
            val modes = if (cameras.isEmpty()) emptyMap() else readModes(cameras.map { it.id }.toSet())
            return withContext(ioDispatcher) { cameras.map { stateOf(it, modes[it.id] ?: TorchMode.UNKNOWN) } }
        }

        override suspend fun set(request: TorchRequest): TorchState =
            withContext(ioDispatcher) {
                val camera = TorchTargets.resolve(flashCameras(), request.cameraId)
                val level = TorchTargets.strengthLevel(camera, request)
                try {
                    if (level != null) {
                        cameraManager.turnOnTorchWithStrengthLevel(camera.id, level)
                    } else {
                        cameraManager.setTorchMode(camera.id, request.enabled)
                    }
                } catch (e: CameraAccessException) {
                    throw McpToolException.ActionFailed(refusal(camera, e), e)
                } catch (e: IllegalArgumentException) {
                    throw McpToolException.ActionFailed(refusal(camera, e), e)
                }
                camera.state(if (request.enabled) TorchMode.ON else TorchMode.OFF, level)
            }

        private fun flashCameras(): List<FlashCamera> =
            try {
                val manager = cameraManager
                manager.cameraIdList.mapNotNull { id -> flashCamera(id, manager.getCameraCharacteristics(id)) }
            } catch (e: CameraAccessException) {
                throw McpToolException.ActionFailed("Android could not list the cameras: ${e.message}", e)
            }

        private fun flashCamera(
            id: String,
            characteristics: CameraCharacteristics,
        ): FlashCamera? =
            if (characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true) {
                FlashCamera(
                    id = id,
                    lensFacing = facingName(characteristics.get(CameraCharacteristics.LENS_FACING)),
                    maxStrengthLevel =
                        characteristics.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1,
                    defaultStrengthLevel =
                        characteristics.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL) ?: 1,
                )
            } else {
                null
            }

        private fun facingName(facing: Int?): String =
            when (facing) {
                CameraMetadata.LENS_FACING_BACK -> TorchTargets.FACING_BACK
                CameraMetadata.LENS_FACING_FRONT -> TorchTargets.FACING_FRONT
                CameraMetadata.LENS_FACING_EXTERNAL -> TorchTargets.FACING_EXTERNAL
                else -> TorchTargets.FACING_UNKNOWN
            }

        /** Registers a torch callback for this read only, and always unregisters it, reported or not. */
        private suspend fun readModes(cameraIds: Set<String>): Map<String, TorchMode> {
            val manager = cameraManager
            val collector = TorchModeCollector(cameraIds)
            manager.registerTorchCallback(Executor { it.run() }, collector)
            try {
                withTimeoutOrNull(TORCH_REPORT_TIMEOUT_MS) { collector.awaitAll() }
            } finally {
                manager.unregisterTorchCallback(collector)
            }
            return collector.modes()
        }

        private fun stateOf(
            camera: FlashCamera,
            mode: TorchMode,
        ): TorchState {
            val level =
                if (camera.maxStrengthLevel > 1) {
                    try {
                        cameraManager.getTorchStrengthLevel(camera.id)
                    } catch (_: CameraAccessException) {
                        null
                    }
                } else {
                    null
                }
            return camera.state(mode, level)
        }

        private fun FlashCamera.state(
            mode: TorchMode,
            strengthLevel: Int?,
        ): TorchState = TorchState(id, lensFacing, mode, strengthLevel, maxStrengthLevel, defaultStrengthLevel)

        private fun refusal(
            camera: FlashCamera,
            cause: Exception,
        ): String =
            "Android refused to change the torch of camera '${camera.id}' (it may be in use by another app, or " +
                "disabled): ${cause.message}"

        private companion object {
            /** How long a read waits for Android to report every torch; it reports them on registration. */
            const val TORCH_REPORT_TIMEOUT_MS = 1_000L
        }
    }
