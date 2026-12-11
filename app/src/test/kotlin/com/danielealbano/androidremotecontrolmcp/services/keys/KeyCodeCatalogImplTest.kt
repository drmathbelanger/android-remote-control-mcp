package com.danielealbano.androidremotecontrolmcp.services.keys

import android.view.KeyEvent
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("KeyCodeCatalogImpl")
class KeyCodeCatalogImplTest {
    @BeforeEach
    fun setUp() {
        mockkStatic(KeyEvent::class)
        every { KeyEvent.getMaxKeyCode() } returns 4
        every { KeyEvent.keyCodeToString(any()) } answers {
            when (firstArg<Int>()) {
                1 -> "KEYCODE_SOFT_LEFT"
                2 -> "2"
                3 -> "KEYCODE_HOME"
                else -> "KEYCODE_MEDIA_NEXT"
            }
        }
        every { KeyEvent.isMediaSessionKey(any()) } answers { firstArg<Int>() == 4 }
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(KeyEvent::class)
    }

    @Test
    @DisplayName("lists the named key codes from 1 to the maximum, skipping unnamed ones")
    fun listsNamedKeys() {
        val catalog = KeyCodeCatalogImpl()

        assertEquals(
            listOf(
                KeyCodeInfo("KEYCODE_SOFT_LEFT", 1, false),
                KeyCodeInfo("KEYCODE_HOME", 3, false),
                KeyCodeInfo("KEYCODE_MEDIA_NEXT", 4, true),
            ),
            catalog.all(),
        )
    }

    @Test
    @DisplayName("finds a key by full or short name in any case")
    fun findsByName() {
        val catalog = KeyCodeCatalogImpl()

        assertEquals(3, catalog.byName("KEYCODE_HOME")?.code)
        assertEquals(3, catalog.byName("home")?.code)
        assertEquals(3, catalog.byName("keycode_home")?.code)
        assertNull(catalog.byName("2"))
        assertNull(catalog.byName("NOPE"))
    }

    @Test
    @DisplayName("finds a key by number, and none for an unnamed or out of range number")
    fun findsByCode() {
        val catalog = KeyCodeCatalogImpl()

        assertEquals("KEYCODE_MEDIA_NEXT", catalog.byCode(4)?.name)
        assertNull(catalog.byCode(2))
        assertNull(catalog.byCode(0))
        assertNull(catalog.byCode(5))
    }
}
