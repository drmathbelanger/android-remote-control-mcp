package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.PACKAGE
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.args
import com.danielealbano.androidremotecontrolmcp.mcp.tools.AppAdminToolFixture.Companion.text
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppShortcut
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("App administration shortcut tools and registration")
class AppAdminShortcutToolsTest {
    private val fixture = AppAdminToolFixture()
    private val shortcut = AppShortcut("chat-1", "Chat", "Open the chat", true, true, false, false)

    @Test
    fun `list_app_shortcuts reads the launcher API when this app may`() =
        runTest {
            every { fixture.shortcuts.isHost() } returns true
            every { fixture.shortcuts.list(PACKAGE) } returns listOf(shortcut)

            val result = ListAppShortcutsHandler(fixture.deps).execute(args("package_id" to PACKAGE))

            val json = stripUntrustedWarning(text(result))
            assertTrue(json.contains("\"shortcut_id\":\"chat-1\""))
            assertTrue(json.contains("\"short_label\":\"Chat\""))
            coVerify(exactly = 0) { fixture.elevated.run(any(), any()) }
        }

    @Test
    fun `list_app_shortcuts falls back to cmd shortcut`() =
        runTest {
            every { fixture.shortcuts.isHost() } returns false
            fixture.elevatedReturns("ShortcutInfo {id=chat-1, ...}\n")

            val result = ListAppShortcutsHandler(fixture.deps).execute(args("package_id" to PACKAGE))

            assertEquals("ShortcutInfo {id=chat-1, ...}", stripUntrustedWarning(text(result)))
            coVerify { fixture.elevated.run("cmd shortcut get-shortcuts --user 0 --flags 27 '$PACKAGE'", any()) }
        }

    @Test
    fun `launch_app_shortcut starts it when this app may`() =
        runTest {
            every { fixture.shortcuts.isHost() } returns true
            every { fixture.shortcuts.start(PACKAGE, "chat-1") } returns true

            val result =
                LaunchAppShortcutHandler(fixture.deps).execute(args("package_id" to PACKAGE, "shortcut_id" to "chat-1"))

            assertEquals("Shortcut started.", text(result))
        }

    @Test
    fun `launch_app_shortcut explains why it cannot start one, or that Android failed`() =
        runTest {
            val handler = LaunchAppShortcutHandler(fixture.deps)
            val launch = args("package_id" to PACKAGE, "shortcut_id" to "chat-1")

            every { fixture.shortcuts.isHost() } returns false
            val error = assertThrows<McpToolException.ActionFailed> { handler.execute(launch) }
            assertTrue(error.message.orEmpty().contains("home app"))

            every { fixture.shortcuts.isHost() } returns true
            every { fixture.shortcuts.start(any(), any()) } returns false
            assertThrows<McpToolException.ActionFailed> { handler.execute(launch) }
        }

    @Test
    fun `launch_app_shortcut needs a shortcut_id`() =
        runTest {
            val handler = LaunchAppShortcutHandler(fixture.deps)

            assertThrows<McpToolException.InvalidParams> { handler.execute(args("package_id" to PACKAGE)) }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("package_id" to PACKAGE, "shortcut_id" to ""))
            }
        }

    @Test
    fun `every tool has a unique name and registers only when enabled`() {
        val handlers = appAdminHandlers(fixture.deps)
        val names = handlers.map { it.toolName }
        val registrar = mockk<LoggedToolRegistrar>(relaxed = true)
        val perms = ToolPermissionsConfig(disabledTools = setOf(ForceStopAppHandler.TOOL_NAME))

        registerAppAdminTools(registrar, fixture.deps, "android_", perms)

        assertEquals(EXPECTED_TOOLS, names.toSet())
        assertEquals(names.size, names.toSet().size)
        verify(exactly = names.size - 1) { registrar.addTool(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { registrar.addTool(ForceStopAppHandler.TOOL_NAME, any(), any(), any(), any()) }
        verify { registrar.addTool("install_app", "android_install_app", any(), any(), any()) }
    }

    private companion object {
        val EXPECTED_TOOLS =
            setOf(
                "install_app",
                "uninstall_app",
                "get_app_details",
                "clear_app_data",
                "clear_app_cache",
                "set_app_enabled",
                "set_app_hidden",
                "set_app_suspended",
                "force_stop_app",
                "grant_app_permission",
                "revoke_app_permission",
                "get_app_ops",
                "set_app_op",
                "get_app_usage_stats",
                "get_default_apps",
                "set_default_app",
                "list_app_shortcuts",
                "launch_app_shortcut",
            )
    }
}
