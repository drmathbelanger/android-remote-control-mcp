package com.danielealbano.androidremotecontrolmcp.services.audio

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** The vibration usage, by its tool name and [VibrationAttributes] usage (alarm vibrates even in silent mode). */
enum class VibrationUsage(
    val key: String,
    val usage: Int,
) {
    ALARM("alarm", VibrationAttributes.USAGE_ALARM),
    NOTIFICATION("notification", VibrationAttributes.USAGE_NOTIFICATION),
    RINGTONE("ringtone", VibrationAttributes.USAGE_RINGTONE),
    TOUCH("touch", VibrationAttributes.USAGE_TOUCH),
    MEDIA("media", VibrationAttributes.USAGE_MEDIA),
    ;

    companion object {
        fun fromKey(key: String): VibrationUsage? = entries.firstOrNull { it.key == key }
    }
}

/**
 * A vibration: one buzz of [durationMs] at [amplitude], or a [timings] waveform (off, on, off, on… in milliseconds)
 * with optional per-step [amplitudes], repeated from [repeatIndex] (-1: played once).
 */
data class VibrationRequest(
    val durationMs: Long?,
    val amplitude: Int?,
    val timings: List<Long>?,
    val amplitudes: List<Int>?,
    val repeatIndex: Int,
    val usage: VibrationUsage,
)

/** The vibrator: whether there is one, and whether it can vary its strength. */
data class VibratorInfo(
    val hasVibrator: Boolean,
    val hasAmplitudeControl: Boolean,
)

/** The phone's vibrator. */
interface VibrationController {
    fun info(): VibratorInfo

    /** @throws McpToolException.ActionFailed when the device has no vibrator. */
    fun vibrate(request: VibrationRequest)

    /** Stops the vibration this app started. */
    fun cancel()
}

/** [VibrationController] on the default vibrator of [VibratorManager]. */
class VibrationControllerImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : VibrationController {
        private val vibrator get() = context.getSystemService(VibratorManager::class.java).defaultVibrator

        override fun info(): VibratorInfo {
            val device = vibrator
            return VibratorInfo(device.hasVibrator(), device.hasAmplitudeControl())
        }

        override fun vibrate(request: VibrationRequest) {
            val device = vibrator
            if (!device.hasVibrator()) throw McpToolException.ActionFailed("This device has no vibrator")
            val timings = request.timings
            val amplitudes = request.amplitudes
            val effect =
                when {
                    timings == null -> {
                        VibrationEffect.createOneShot(
                            request.durationMs ?: 0L,
                            request.amplitude ?: VibrationEffect.DEFAULT_AMPLITUDE,
                        )
                    }

                    amplitudes == null -> {
                        VibrationEffect.createWaveform(timings.toLongArray(), request.repeatIndex)
                    }

                    else -> {
                        VibrationEffect.createWaveform(
                            timings.toLongArray(),
                            amplitudes.toIntArray(),
                            request.repeatIndex,
                        )
                    }
                }
            device.vibrate(effect, VibrationAttributes.createForUsage(request.usage.usage))
        }

        override fun cancel() {
            vibrator.cancel()
        }
    }
