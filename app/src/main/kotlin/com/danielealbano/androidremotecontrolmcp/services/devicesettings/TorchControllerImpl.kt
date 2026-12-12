package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraManager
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
 * `getTorchStrengthLevel` (API 33). The flash units come from the camera characteristics through a
 * [FlashCameraCatalog]; a torch callback, registered for one read at a time, only tells their torch mode.
 */
class TorchControllerImpl internal constructor(
    private val cameraManager: () -> CameraManager,
    private val catalog: FlashCameraCatalog,
    private val ioDispatcher: CoroutineDispatcher,
) : TorchController {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ) : this(cameraManagerOf(context), flashCameraCatalogOf(cameraManagerOf(context)), ioDispatcher)

    override suspend fun states(): List<TorchState> {
        val cameras = withContext(ioDispatcher) { catalog.flashCameras() }
        val modes = if (cameras.isEmpty()) emptyMap() else readModes(cameras.map { it.id }.toSet())
        return withContext(ioDispatcher) { cameras.map { stateOf(it, modes[it.id] ?: TorchMode.UNKNOWN) } }
    }

    override suspend fun set(request: TorchRequest): List<TorchState> =
        withContext(ioDispatcher) {
            if (request.enabled) listOf(turnOn(request)) else turnOff(request)
        }

    private fun turnOn(request: TorchRequest): TorchState {
        val camera = TorchTargets.resolve(catalog.flashCameras(), request.cameraId)
        val level = TorchTargets.strengthLevel(camera, request)
        val failure =
            change(camera.id) { manager ->
                if (level != null) {
                    manager.turnOnTorchWithStrengthLevel(camera.id, level)
                } else {
                    manager.setTorchMode(camera.id, true)
                }
            }
        if (failure != null) throw McpToolException.ActionFailed(refusal(listOf(failure)))
        return TorchTargets.state(camera, TorchMode.ON, level)
    }

    /** Tries every camera [TorchTargets.offTargets] names, and fails only when Android refused them all. */
    private fun turnOff(request: TorchRequest): List<TorchState> {
        TorchTargets.checkOff(request)
        val cameras = catalog.flashCameras()
        val targets = TorchTargets.offTargets(request.cameraId, cameras) { catalog.allCameraIds() }
        val failures = mutableListOf<String>()
        val turnedOff = mutableListOf<TorchState>()
        for (id in targets) {
            val failure = change(id) { manager -> manager.setTorchMode(id, false) }
            if (failure == null) {
                turnedOff += TorchTargets.offState(id, cameras)
            } else {
                failures += failure
            }
        }
        if (turnedOff.isEmpty()) {
            val reason = if (failures.isEmpty()) "Android lists no camera to turn off" else refusal(failures)
            throw McpToolException.ActionFailed(reason)
        }
        return turnedOff
    }

    /** Runs [action] on the camera manager for [cameraId]; null when Android accepted it, otherwise why not. */
    private fun change(
        cameraId: String,
        action: (CameraManager) -> Unit,
    ): String? =
        try {
            action(cameraManager())
            null
        } catch (e: CameraAccessException) {
            "camera '$cameraId': ${e.message}"
        } catch (e: IllegalArgumentException) {
            "camera '$cameraId': ${e.message}"
        }

    /** Registers a torch callback for this read only, and always unregisters it, reported or not. */
    private suspend fun readModes(cameraIds: Set<String>): Map<String, TorchMode> {
        val manager = cameraManager()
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
                    cameraManager().getTorchStrengthLevel(camera.id)
                } catch (_: CameraAccessException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            } else {
                null
            }
        return TorchTargets.state(camera, mode, level)
    }

    private fun refusal(failures: List<String>): String =
        "Android refused to change the torch (the camera may be in use by another app, or disabled): " +
            failures.joinToString("; ")

    private companion object {
        /** How long a read waits for Android to report every torch; it reports them on registration. */
        const val TORCH_REPORT_TIMEOUT_MS = 1_000L
    }
}

/** The camera manager of the application [context], looked up on each call. */
private fun cameraManagerOf(context: Context): () -> CameraManager =
    {
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    }

private fun flashCameraCatalogOf(cameraManager: () -> CameraManager): FlashCameraCatalog =
    FlashCameraCatalog(
        cameraIds = { cameraManager().cameraIdsOrEmpty() },
        describe = { id -> cameraManager().flashCameraOrNull(id) },
    )
