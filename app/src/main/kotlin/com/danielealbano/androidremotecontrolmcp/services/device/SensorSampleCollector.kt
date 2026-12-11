package com.danielealbano.androidremotecontrolmcp.services.device

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/** The listener of one sensor read, as registered; [unregister] removes it. */
internal fun interface SensorRegistration {
    fun unregister()
}

/** The samples of one read, and whether its duration passed before the last one arrived. */
internal data class SampleBatch(
    val samples: List<SensorSample>,
    val timedOut: Boolean,
)

/**
 * Registers a listener through [register], collects its samples until [maxSamples] arrived or [durationMs] passed,
 * and always removes the listener, also when the read is cancelled. Returns null when [register] returns null:
 * Android refused the listener.
 */
internal suspend fun collectSamples(
    maxSamples: Int,
    durationMs: Long,
    register: (onSample: (SensorSample) -> Unit) -> SensorRegistration?,
): SampleBatch? {
    val channel = Channel<SensorSample>(maxSamples, BufferOverflow.DROP_LATEST)
    val registration = register { sample -> channel.trySend(sample) } ?: return null
    val samples = ArrayList<SensorSample>(maxSamples)
    try {
        val completed =
            withTimeoutOrNull(durationMs) {
                while (samples.size < maxSamples) samples += channel.receive()
            }
        return SampleBatch(samples.toList(), timedOut = completed == null)
    } finally {
        registration.unregister()
        channel.close()
    }
}
