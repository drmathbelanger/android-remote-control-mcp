package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.audio.VibrationController
import com.danielealbano.androidremotecontrolmcp.services.audio.VibrationRequest
import com.danielealbano.androidremotecontrolmcp.services.audio.VibrationUsage
import com.danielealbano.androidremotecontrolmcp.services.audio.VibratorInfo
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Audio vibration tools")
class AudioVibrationToolsTest {
    private lateinit var vibration: VibrationController
    private val request = slot<VibrationRequest>()

    @BeforeEach
    fun setUp() {
        vibration = mockk()
        every { vibration.vibrate(capture(request)) } just runs
        every { vibration.info() } returns VibratorInfo(hasVibrator = true, hasAmplitudeControl = true)
    }

    private fun pattern(
        timings: List<Long>,
        extra: Map<String, Any> = emptyMap(),
    ): JsonObject =
        buildJsonObject {
            putJsonArray("pattern") { timings.forEach { add(it) } }
            extra.forEach { (key, value) ->
                when (value) {
                    is Int -> put(key, value)
                    is String -> put(key, value)
                    is List<*> -> putJsonArray(key) { value.forEach { add((it as Number).toLong()) } }
                }
            }
        }

    @Nested
    @DisplayName("vibrate")
    inner class Vibrate {
        @Test
        fun `vibrates once with the alarm usage by default`() =
            runTest {
                val text = VibrateHandler(vibration).execute(buildJsonObject { put("duration_ms", 500) }).audioText()

                assertEquals("Vibrating for 500 ms", text)
                assertEquals(VibrationRequest(500L, null, null, null, -1, VibrationUsage.ALARM), request.captured)
            }

        @Test
        fun `plays a repeated pattern with amplitudes and a usage`() =
            runTest {
                val arguments =
                    pattern(
                        listOf(0L, 200L, 100L, 300L),
                        mapOf("amplitudes" to listOf(0, 255, 0, 128), "repeat" to 1, "usage" to "notification"),
                    )

                val text = VibrateHandler(vibration).execute(arguments).audioText()

                assertTrue(text.startsWith("Vibrating a pattern of 4 steps lasting 600 ms, repeating from step 1"))
                assertEquals(listOf(0L, 200L, 100L, 300L), request.captured.timings)
                assertEquals(listOf(0, 255, 0, 128), request.captured.amplitudes)
                assertEquals(1, request.captured.repeatIndex)
                assertEquals(VibrationUsage.NOTIFICATION, request.captured.usage)
            }

        @Test
        fun `says when the vibrator ignores strengths`() =
            runTest {
                every { vibration.info() } returns VibratorInfo(hasVibrator = true, hasAmplitudeControl = false)
                val arguments =
                    buildJsonObject {
                        put("duration_ms", 100)
                        put("amplitude", 50)
                    }

                val text = VibrateHandler(vibration).execute(arguments).audioText()

                assertTrue(text.contains("no amplitude control"))
            }

        @Test
        fun `refuses both or neither of duration and pattern`() =
            runTest {
                val handler = VibrateHandler(vibration)
                assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(pattern(listOf(0L, 100L), mapOf("duration_ms" to 100)))
                }
            }

        @Test
        fun `refuses out-of-range durations, amplitudes and repeats`() =
            runTest {
                val handler = VibrateHandler(vibration)
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(buildJsonObject { put("duration_ms", 10_001) })
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(
                        buildJsonObject {
                            put("duration_ms", 100)
                            put("amplitude", 256)
                        },
                    )
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(pattern(listOf(0L, 100L), mapOf("repeat" to 2)))
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(pattern(listOf(0L, 100L), mapOf("amplitudes" to listOf(255))))
                }
            }

        @Test
        fun `refuses an empty, all-zero or non-integer pattern, and pattern options with a duration`() =
            runTest {
                val handler = VibrateHandler(vibration)
                assertThrows<McpToolException.InvalidParams> { handler.execute(pattern(emptyList())) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(pattern(listOf(0L, 0L))) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(buildJsonObject { putJsonArray("pattern") { add("100") } })
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(
                        buildJsonObject {
                            put("duration_ms", 100)
                            put("repeat", 0)
                        },
                    )
                }
            }

        @Test
        fun `passes on a device without vibrator`() =
            runTest {
                every { vibration.vibrate(any()) } throws McpToolException.ActionFailed("This device has no vibrator")

                assertThrows<McpToolException.ActionFailed> {
                    VibrateHandler(vibration).execute(buildJsonObject { put("duration_ms", 100) })
                }
            }
    }

    @Test
    fun `cancel_vibration cancels`() =
        runTest {
            every { vibration.cancel() } just runs

            assertEquals("Vibration cancelled", CancelVibrationHandler(vibration).execute(null).audioText())
            verify { vibration.cancel() }
        }
}
