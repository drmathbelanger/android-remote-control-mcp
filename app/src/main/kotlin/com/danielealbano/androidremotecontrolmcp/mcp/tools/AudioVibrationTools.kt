package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.audio.VibrationController
import com.danielealbano.androidremotecontrolmcp.services.audio.VibrationRequest
import com.danielealbano.androidremotecontrolmcp.services.audio.VibrationUsage
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import javax.inject.Inject

private const val MAX_STEP_MS = 10_000L
private const val MAX_PATTERN_MS = 60_000L
private const val MAX_PATTERN_STEPS = 64
private const val MAX_AMPLITUDE = 255L

/** This number as a Long when it is an integer (100 or 100.0), else null. */
private fun JsonPrimitive.integer(): Long? {
    val number = content.toDoubleOrNull() ?: return null
    return number.toLong().takeIf { it.toDouble() == number }
}

/** The optional array of integers [name], or null when absent. */
private fun optionalLongArray(
    arguments: JsonObject?,
    name: String,
): List<Long>? {
    val element = arguments?.get(name) ?: return null
    val values = (element as? JsonArray)?.map { (it as? JsonPrimitive)?.takeUnless { p -> p.isString }?.integer() }
    if (values == null || values.any { it == null }) {
        throw McpToolException.InvalidParams("Parameter '$name' must be an array of integers")
    }
    return values.filterNotNull()
}

// ─────────────────────────────────────────────────────────────────────────────
// vibrate
// ─────────────────────────────────────────────────────────────────────────────

/** `vibrate`: one buzz, or a waveform pattern, optionally repeated. */
class VibrateHandler
    @Inject
    constructor(
        private val vibration: VibrationController,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val usage =
                AudioArguments.optionalChoice(arguments, "usage", USAGES, VibrationUsage.Companion::fromKey)
                    ?: VibrationUsage.ALARM
            val pattern = optionalLongArray(arguments, "pattern")
            val duration = AudioArguments.optionalLong(arguments, "duration_ms")
            if ((pattern == null) == (duration == null)) {
                throw McpToolException.InvalidParams("Give exactly one of 'duration_ms' and 'pattern'")
            }
            val request =
                if (pattern != null) patternRequest(arguments, pattern, usage) else oneShotRequest(arguments, usage)
            vibration.vibrate(request)
            val strengths = request.amplitude != null || request.amplitudes != null
            val note =
                if (strengths && !vibration.info().hasAmplitudeControl) {
                    " (this vibrator has no amplitude control: the strengths are ignored)"
                } else {
                    ""
                }
            return McpToolUtils.textResult(describe(request) + note)
        }

        private fun oneShotRequest(
            arguments: JsonObject?,
            usage: VibrationUsage,
        ): VibrationRequest {
            if (arguments?.get("amplitudes") != null || arguments?.get("repeat") != null) {
                throw McpToolException.InvalidParams("'amplitudes' and 'repeat' go with 'pattern' only")
            }
            val duration = McpToolUtils.requireLong(arguments, "duration_ms")
            AudioArguments.requireInRange(duration, "duration_ms", 1L..MAX_STEP_MS)
            val amplitude = AudioArguments.optionalLong(arguments, "amplitude")
            amplitude?.let { AudioArguments.requireInRange(it, "amplitude", 1L..MAX_AMPLITUDE) }
            return VibrationRequest(duration, amplitude?.toInt(), null, null, NO_REPEAT, usage)
        }

        private fun patternRequest(
            arguments: JsonObject?,
            pattern: List<Long>,
            usage: VibrationUsage,
        ): VibrationRequest {
            if (pattern.isEmpty() || pattern.size > MAX_PATTERN_STEPS || arguments?.get("amplitude") != null) {
                throw McpToolException.InvalidParams(
                    "'pattern' must hold 1 to $MAX_PATTERN_STEPS steps, and goes with 'amplitudes', not 'amplitude'",
                )
            }
            pattern.forEach { AudioArguments.requireInRange(it, "pattern", 0L..MAX_STEP_MS) }
            AudioArguments.requireInRange(pattern.sum(), "pattern total", 1L..MAX_PATTERN_MS)
            val amplitudes = optionalLongArray(arguments, "amplitudes")
            if (amplitudes != null && amplitudes.size != pattern.size) {
                throw McpToolException.InvalidParams("'amplitudes' must hold one value per 'pattern' step")
            }
            amplitudes?.forEach { AudioArguments.requireInRange(it, "amplitudes", 0L..MAX_AMPLITUDE) }
            val repeat = McpToolUtils.optionalLong(arguments, "repeat", NO_REPEAT.toLong())
            AudioArguments.requireInRange(repeat, "repeat", NO_REPEAT.toLong()..pattern.lastIndex.toLong())
            return VibrationRequest(null, null, pattern, amplitudes?.map { it.toInt() }, repeat.toInt(), usage)
        }

        private fun describe(request: VibrationRequest): String {
            val timings = request.timings ?: return "Vibrating for ${request.durationMs} ms"
            val repeating =
                if (request.repeatIndex == NO_REPEAT) {
                    ""
                } else {
                    ", repeating from step ${request.repeatIndex} until cancel_vibration"
                }
            return "Vibrating a pattern of ${timings.size} steps lasting ${timings.sum()} ms$repeating"
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Vibrates once for duration_ms, or plays a pattern of alternating off/on durations (the first is " +
                    "a wait), optionally repeated until cancel_vibration. Usage alarm (default) works in silent.",
                ToolSchema(
                    properties =
                        buildJsonObject {
                            audioProperty("duration_ms", "integer", "One vibration, 1-$MAX_STEP_MS ms")
                            audioProperty("amplitude", "integer", "Strength 1-255 for duration_ms. Default: device's")
                            audioArrayProperty(
                                "pattern",
                                "integer",
                                "Off/on durations in ms (wait, vibrate, wait...), up to $MAX_PATTERN_STEPS steps, " +
                                    "$MAX_PATTERN_MS ms in all",
                            )
                            audioArrayProperty("amplitudes", "integer", "Strength 0-255 per pattern step (0 is off)")
                            audioProperty("repeat", "integer", "Pattern index to loop from, -1 plays once. Default: -1")
                            audioChoiceProperty("usage", "Vibration usage. Default: alarm", USAGES)
                        },
                    required = listOf(),
                ),
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "vibrate"
            private const val NO_REPEAT = -1
            private val USAGES = VibrationUsage.entries.map { it.key }
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// cancel_vibration
// ─────────────────────────────────────────────────────────────────────────────

/** `cancel_vibration`: stops the vibration this app started. */
class CancelVibrationHandler
    @Inject
    constructor(
        private val vibration: VibrationController,
    ) {
        @Suppress("UnusedParameter")
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            vibration.cancel()
            return McpToolUtils.textResult("Vibration cancelled")
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Stops the vibration this app started, a repeating pattern included.",
                AUDIO_NO_ARGUMENTS_SCHEMA,
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "cancel_vibration"
        }
    }
