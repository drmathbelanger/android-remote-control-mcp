package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraManager
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.concurrent.Executor

@DisplayName("TorchControllerImpl and FlashCameraCatalog")
class TorchControllerImplTest {
    private val back = FlashCamera("0", TorchTargets.FACING_BACK, maxStrengthLevel = 21, defaultStrengthLevel = 21)
    private val front = FlashCamera("1", TorchTargets.FACING_FRONT, maxStrengthLevel = 1, defaultStrengthLevel = 1)

    private lateinit var manager: CameraManager
    private var listedIds = listOf("0", "1", "2")
    private var described = mapOf("0" to back, "1" to front)
    private lateinit var controller: TorchControllerImpl

    @BeforeEach
    fun setUp() {
        manager = mockk(relaxed = true)
        every { manager.setTorchMode(any(), any()) } just Runs
        val catalog = FlashCameraCatalog(cameraIds = { listedIds }, describe = { described[it] })
        controller = TorchControllerImpl({ manager }, catalog, Dispatchers.Unconfined)
    }

    private fun androidListsNothing() {
        listedIds = emptyList()
    }

    @Test
    fun `the catalog builds the flash units from the characteristics only`() {
        val catalog = FlashCameraCatalog(cameraIds = { listedIds }, describe = { described[it] })

        assertEquals(listOf(back, front), catalog.flashCameras())
        assertEquals(listOf("0", "1", "2"), catalog.allCameraIds())
    }

    @Test
    fun `the catalog keeps the flash units it listed when Android lists none for a moment`() {
        val catalog = FlashCameraCatalog(cameraIds = { listedIds }, describe = { described[it] })
        catalog.flashCameras()

        androidListsNothing()

        assertEquals(listOf(back, front), catalog.flashCameras())
    }

    @Test
    fun `the catalog is empty when Android never listed a flash unit`() {
        val catalog = FlashCameraCatalog(cameraIds = { emptyList() }, describe = { described[it] })

        assertEquals(emptyList<FlashCamera>(), catalog.flashCameras())
    }

    @Test
    fun `turning on uses the back flash at the asked strength`() =
        runTest {
            val states = controller.set(TorchRequest(null, enabled = true, strengthLevel = 1))

            verify { manager.turnOnTorchWithStrengthLevel("0", 1) }
            assertEquals(listOf(TorchState("0", "back", TorchMode.ON, 1, 21, 21)), states)
        }

    @Test
    fun `turning on fails clearly when no flash unit is listed`() =
        runTest {
            androidListsNothing()

            val error =
                assertThrows<McpToolException.ActionFailed> {
                    controller.set(TorchRequest(null, enabled = true, strengthLevel = null))
                }

            assertTrue(error.message.orEmpty().contains("camera service is restarting"), error.message)
        }

    @Test
    fun `turning on reports a refusal of Android`() =
        runTest {
            every { manager.setTorchMode("0", true) } throws CameraAccessException(CameraAccessException.CAMERA_IN_USE)

            assertThrows<McpToolException.ActionFailed> {
                controller.set(TorchRequest(null, enabled = true, strengthLevel = null))
            }
        }

    @Test
    fun `turning off without a camera turns off every flash unit`() =
        runTest {
            val states = controller.set(TorchRequest(null, enabled = false, strengthLevel = null))

            verify { manager.setTorchMode("0", false) }
            verify { manager.setTorchMode("1", false) }
            verify(exactly = 0) { manager.setTorchMode("2", any()) }
            assertEquals(listOf("0", "1"), states.map { it.cameraId })
        }

    @Test
    fun `turning off still works on the known flash units while Android lists none`() =
        runTest {
            controller.states()
            androidListsNothing()

            val states = controller.set(TorchRequest(null, enabled = false, strengthLevel = null))

            verify { manager.setTorchMode("0", false) }
            assertEquals(listOf("0", "1"), states.map { it.cameraId })
        }

    @Test
    fun `turning off tries every camera when no flash unit was ever listed`() =
        runTest {
            described = emptyMap()

            val states = controller.set(TorchRequest(null, enabled = false, strengthLevel = null))

            verify { manager.setTorchMode("2", false) }
            assertEquals(listOf("0", "1", "2"), states.map { it.cameraId })
        }

    @Test
    fun `turning off a named camera never depends on the list`() =
        runTest {
            androidListsNothing()

            val states = controller.set(TorchRequest("0", enabled = false, strengthLevel = null))

            verify { manager.setTorchMode("0", false) }
            assertEquals(listOf(TorchState("0", TorchTargets.FACING_UNKNOWN, TorchMode.OFF, null, 1, 1)), states)
        }

    @Test
    fun `turning off succeeds when one camera refuses and another accepts`() =
        runTest {
            every { manager.setTorchMode("1", false) } throws IllegalArgumentException("no flash")

            val states = controller.set(TorchRequest(null, enabled = false, strengthLevel = null))

            assertEquals(listOf("0"), states.map { it.cameraId })
        }

    @Test
    fun `turning off fails only when every camera refuses`() =
        runTest {
            every { manager.setTorchMode(any(), false) } throws IllegalArgumentException("refused")

            val error =
                assertThrows<McpToolException.ActionFailed> {
                    controller.set(TorchRequest(null, enabled = false, strengthLevel = null))
                }

            assertTrue(error.message.orEmpty().contains("camera '0': refused"), error.message)
        }

    @Test
    fun `turning off refuses a strength level`() =
        runTest {
            assertThrows<McpToolException.InvalidParams> {
                controller.set(TorchRequest(null, enabled = false, strengthLevel = 3))
            }
            verify(exactly = 0) { manager.setTorchMode(any(), any()) }
        }

    @Test
    fun `states reads the torch modes from a callback it always unregisters`() =
        runTest {
            val callback = slot<CameraManager.TorchCallback>()
            every { manager.registerTorchCallback(any<Executor>(), capture(callback)) } answers {
                callback.captured.onTorchModeChanged("0", true)
                callback.captured.onTorchModeUnavailable("1")
            }
            every { manager.getTorchStrengthLevel("0") } returns 7

            val states = controller.states()

            assertEquals(TorchState("0", "back", TorchMode.ON, 7, 21, 21), states[0])
            assertEquals(TorchState("1", "front", TorchMode.UNAVAILABLE, null, 1, 1), states[1])
            verify { manager.unregisterTorchCallback(callback.captured) }
        }

    @Test
    fun `states reports unknown when Android does not answer in time, and unregisters`() =
        runTest {
            val states = controller.states()

            assertEquals(listOf(TorchMode.UNKNOWN, TorchMode.UNKNOWN), states.map { it.mode })
            verify { manager.unregisterTorchCallback(any<CameraManager.TorchCallback>()) }
        }
}
