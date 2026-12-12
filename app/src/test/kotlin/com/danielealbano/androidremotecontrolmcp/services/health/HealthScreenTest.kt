package com.danielealbano.androidremotecontrolmcp.services.health

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("openFirstScreen")
class HealthScreenTest {
    private val screens = HealthScreen.entries

    @Test
    fun `tries the app permissions screen first, then the home screen, never the system-only actions`() {
        assertEquals(listOf(HealthScreen.APP_PERMISSIONS, HealthScreen.HOME), screens)
        assertEquals("android.health.connect.action.SHOW_HEALTH_PERMISSIONS", HealthScreen.APP_PERMISSIONS.action)
        assertEquals("android.health.connect.action.HEALTH_HOME_SETTINGS", HealthScreen.HOME.action)
        assertFalse(screens.any { it.action.endsWith("MANAGE_HEALTH_PERMISSIONS") })
    }

    @Test
    fun `stops at the first screen Android starts`() {
        val tried = mutableListOf<HealthScreen>()

        val opened = openFirstScreen(screens) { screen -> ScreenStart.STARTED.also { tried += screen } }

        assertEquals(HealthScreen.APP_PERMISSIONS, opened)
        assertEquals(listOf(HealthScreen.APP_PERMISSIONS), tried)
    }

    @Test
    fun `falls back to the home screen when the first is refused or missing`() {
        listOf(ScreenStart.REFUSED, ScreenStart.NOT_FOUND).forEach { first ->
            val opened =
                openFirstScreen(screens) { screen ->
                    if (screen == HealthScreen.APP_PERMISSIONS) first else ScreenStart.STARTED
                }

            assertEquals(HealthScreen.HOME, opened)
        }
    }

    @Test
    fun `none answering is null, a refusal among them is ScreenRefused`() {
        assertNull(openFirstScreen(screens) { ScreenStart.NOT_FOUND })
        assertThrows<HealthConnectFailure.ScreenRefused> {
            openFirstScreen(screens) { screen ->
                if (screen == HealthScreen.HOME) ScreenStart.REFUSED else ScreenStart.NOT_FOUND
            }
        }
    }
}
