package com.danielealbano.androidremotecontrolmcp.services.display

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

/** A [PadNode] built in memory. */
internal class FakePadNode(
    override val viewId: String? = null,
    override val text: String? = null,
    override val description: String? = null,
    override val packageName: String? = PinPadFinder.SYSTEM_UI_PACKAGE,
    private val kids: List<PadNode> = emptyList(),
) : PadNode {
    override fun children(): List<PadNode> = kids
}

/** A System UI PIN pad whose digit keys have view ids, with an enter key. */
internal fun pixelPad(): FakePadNode =
    FakePadNode(
        viewId = "com.android.systemui:id/keyguard_pin_view",
        kids =
            ('0'..'9').map { FakePadNode(viewId = "com.android.systemui:id/key$it", text = "$it") } +
                FakePadNode(viewId = "com.android.systemui:id/key_enter", description = "Enter"),
    )

@DisplayName("PinPadFinder")
class PinPadFinderTest {
    @Test
    fun `finds the ten digit keys and the enter key by view id`() {
        val pad = PinPadFinder.find(listOf(pixelPad()))

        assertNotNull(pad)
        assertEquals(('0'..'9').toSet(), pad!!.digits.keys)
        assertEquals("com.android.systemui:id/key7", pad.digits.getValue('7').viewId)
        assertEquals("com.android.systemui:id/key_enter", pad.enter?.viewId)
    }

    @Test
    fun `finds the keys by label when they have no view id`() {
        val keys = ('0'..'9').map { FakePadNode(description = if (it == '2') "2,ABC" else "$it") }
        val ok = FakePadNode(text = "OK")

        val pad = PinPadFinder.find(listOf(FakePadNode(kids = keys + ok)))

        assertNotNull(pad)
        assertSame(keys[2], pad!!.digits['2'])
        assertSame(ok, pad.enter)
    }

    @Test
    fun `finds no pad when a digit key is missing`() {
        val keys = ('0'..'8').map { FakePadNode(viewId = "com.android.systemui:id/key$it") }

        assertNull(PinPadFinder.find(listOf(FakePadNode(kids = keys))))
    }

    @Test
    fun `ignores keys that are not System UI nodes`() {
        val keys = ('0'..'9').map { FakePadNode(text = "$it", packageName = "com.example.calculator") }

        assertNull(PinPadFinder.find(listOf(FakePadNode(packageName = "com.example.calculator", kids = keys))))
    }

    @Test
    fun `marks the pad of the SIM PIN prompt`() {
        val simView = FakePadNode(viewId = "com.android.systemui:id/keyguard_sim_pin_view", kids = listOf(pixelPad()))

        assertTrue(PinPadFinder.find(listOf(simView))!!.simPrompt)
        assertFalse(PinPadFinder.find(listOf(pixelPad()))!!.simPrompt)
    }

    @Test
    fun `does not take a System UI dialog button for the enter key`() {
        val keys = ('0'..'9').map { FakePadNode(viewId = "com.android.systemui:id/key$it") }
        val dialogOk = FakePadNode(viewId = "com.android.systemui:id/ok")

        assertNull(PinPadFinder.find(listOf(FakePadNode(kids = keys + dialogOk)))!!.enter)
    }

    @Test
    fun `finds a pad without an enter key`() {
        val keys = ('0'..'9').map { FakePadNode(viewId = "com.android.systemui:id/key$it") }

        assertNull(PinPadFinder.find(listOf(FakePadNode(kids = keys)))!!.enter)
    }

    @Test
    fun `reads a key label only when it is the digit, alone or with its letters`() {
        assertEquals('5', PinPadFinder.labelDigit("5"))
        assertEquals('2', PinPadFinder.labelDigit(" 2 ABC "))
        assertEquals('9', PinPadFinder.labelDigit("9,WXYZ"))
        assertEquals('0', PinPadFinder.labelDigit("0 +"))
        assertNull(PinPadFinder.labelDigit("9:41"))
        assertNull(PinPadFinder.labelDigit("5G"))
        assertNull(PinPadFinder.labelDigit("12"))
        assertNull(PinPadFinder.labelDigit("2 minutes ago, new message"))
        assertNull(PinPadFinder.labelDigit("Enter"))
        assertNull(PinPadFinder.labelDigit(""))
        assertNull(PinPadFinder.labelDigit(null))
    }
}
