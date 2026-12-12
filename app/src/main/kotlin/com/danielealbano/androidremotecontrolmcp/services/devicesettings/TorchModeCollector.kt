package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.hardware.camera2.CameraManager
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

/**
 * Collects the torch modes Android reports to a torch callback (on registration it reports every flash unit at
 * once), until each camera of [expected] has reported. Its callbacks may run on any thread.
 */
internal class TorchModeCollector(
    private val expected: Set<String>,
) : CameraManager.TorchCallback() {
    private val modes = ConcurrentHashMap<String, TorchMode>()
    private val allReported = CompletableDeferred<Unit>()

    override fun onTorchModeChanged(
        cameraId: String,
        enabled: Boolean,
    ) {
        record(cameraId, if (enabled) TorchMode.ON else TorchMode.OFF)
    }

    override fun onTorchModeUnavailable(cameraId: String) {
        record(cameraId, TorchMode.UNAVAILABLE)
    }

    /** Suspends until every expected camera has reported. */
    suspend fun awaitAll() {
        allReported.await()
    }

    /** The modes reported so far, by camera id. */
    fun modes(): Map<String, TorchMode> = HashMap(modes)

    private fun record(
        cameraId: String,
        mode: TorchMode,
    ) {
        modes[cameraId] = mode
        if (modes.keys.containsAll(expected)) allReported.complete(Unit)
    }
}
