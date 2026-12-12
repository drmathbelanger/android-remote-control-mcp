package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.hardware.camera2.CameraMetadata
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("TorchTargets and TorchModeCollector")
class TorchTargetsTest {
    private val front = FlashCamera("1", TorchTargets.FACING_FRONT, maxStrengthLevel = 1, defaultStrengthLevel = 1)
    private val back = FlashCamera("0", TorchTargets.FACING_BACK, maxStrengthLevel = 5, defaultStrengthLevel = 3)

    @Test
    fun `resolve picks the back flash by default`() {
        assertEquals(back, TorchTargets.resolve(listOf(front, back), null))
    }

    @Test
    fun `resolve falls back to the first flash when none faces back`() {
        assertEquals(front, TorchTargets.resolve(listOf(front), null))
    }

    @Test
    fun `resolve finds the named camera`() {
        assertEquals(front, TorchTargets.resolve(listOf(front, back), "1"))
    }

    @Test
    fun `resolve rejects a camera without flash, naming those with one`() {
        val error = assertThrows<McpToolException.InvalidParams> { TorchTargets.resolve(listOf(front, back), "7") }

        assertTrue(error.message.orEmpty().contains("1, 0"), error.message)
    }

    @Test
    fun `resolve fails on a device without flash`() {
        assertThrows<McpToolException.ActionFailed> { TorchTargets.resolve(emptyList(), null) }
    }

    @Test
    fun `strengthLevel is null when none is asked`() {
        assertNull(TorchTargets.strengthLevel(back, TorchRequest(null, enabled = true, strengthLevel = null)))
    }

    @Test
    fun `strengthLevel accepts a level within range`() {
        assertEquals(5, TorchTargets.strengthLevel(back, TorchRequest(null, enabled = true, strengthLevel = 5)))
    }

    @Test
    fun `strengthLevel rejects a level out of range`() {
        assertThrows<McpToolException.InvalidParams> {
            TorchTargets.strengthLevel(back, TorchRequest(null, enabled = true, strengthLevel = 6))
        }
        assertThrows<McpToolException.InvalidParams> {
            TorchTargets.strengthLevel(back, TorchRequest(null, enabled = true, strengthLevel = 0))
        }
    }

    @Test
    fun `strengthLevel rejects a level on a torch with fixed brightness`() {
        assertThrows<McpToolException.InvalidParams> {
            TorchTargets.strengthLevel(front, TorchRequest(null, enabled = true, strengthLevel = 1))
        }
    }

    @Test
    fun `checkOff rejects a level when turning off and accepts none`() {
        assertThrows<McpToolException.InvalidParams> {
            TorchTargets.checkOff(TorchRequest(null, enabled = false, strengthLevel = 2))
        }
        TorchTargets.checkOff(TorchRequest(null, enabled = false, strengthLevel = null))
    }

    @Test
    fun `offTargets turns off a named camera even when Android does not list it`() {
        assertEquals(listOf("7"), TorchTargets.offTargets("7", listOf(front, back)) { listOf("0", "1") })
        assertEquals(listOf("7"), TorchTargets.offTargets("7", emptyList()) { emptyList() })
    }

    @Test
    fun `offTargets turns off every flash unit by default`() {
        assertEquals(listOf("1", "0"), TorchTargets.offTargets(null, listOf(front, back)) { listOf("0", "1", "2") })
    }

    @Test
    fun `offTargets falls back to every camera when Android lists no flash unit`() {
        assertEquals(listOf("0", "1", "2"), TorchTargets.offTargets(null, emptyList()) { listOf("0", "1", "2") })
    }

    @Test
    fun `offState describes a known camera, and an unknown one with defaults`() {
        assertEquals(TorchState("0", "back", TorchMode.OFF, null, 5, 3), TorchTargets.offState("0", listOf(back)))
        assertEquals(
            TorchState("9", TorchTargets.FACING_UNKNOWN, TorchMode.OFF, null, 1, 1),
            TorchTargets.offState("9", listOf(back)),
        )
    }

    @Test
    fun `facingName names Android lens facings`() {
        assertEquals(TorchTargets.FACING_BACK, TorchTargets.facingName(CameraMetadata.LENS_FACING_BACK))
        assertEquals(TorchTargets.FACING_FRONT, TorchTargets.facingName(CameraMetadata.LENS_FACING_FRONT))
        assertEquals(TorchTargets.FACING_EXTERNAL, TorchTargets.facingName(CameraMetadata.LENS_FACING_EXTERNAL))
        assertEquals(TorchTargets.FACING_UNKNOWN, TorchTargets.facingName(null))
    }

    @Test
    fun `the collector completes once every expected camera reported`() =
        runTest {
            val collector = TorchModeCollector(setOf("0", "1"))
            val waiting = async { collector.awaitAll() }

            collector.onTorchModeChanged("0", true)
            assertFalse(waiting.isCompleted)
            collector.onTorchModeUnavailable("1")
            waiting.await()

            assertEquals(mapOf("0" to TorchMode.ON, "1" to TorchMode.UNAVAILABLE), collector.modes())
        }

    @Test
    fun `the collector keeps the latest mode of a camera`() {
        val collector = TorchModeCollector(setOf("0"))

        collector.onTorchModeChanged("0", true)
        collector.onTorchModeChanged("0", false)

        assertEquals(mapOf("0" to TorchMode.OFF), collector.modes())
    }
}
