package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.inputmethods.InputMethodController
import com.danielealbano.androidremotecontrolmcp.services.inputmethods.InputMethodEntry
import com.danielealbano.androidremotecontrolmcp.services.inputmethods.PickerOutcome
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Input method tools")
class InputMethodToolsTest {
    private val current = entry(CURRENT_ID, enabled = true, current = true)
    private val other = entry(OTHER_ID, enabled = true, current = false)
    private val disabled = entry(DISABLED_ID, enabled = false, current = false)
    private val controller = mockk<InputMethodController>()
    private val elevated = mockk<ElevatedCommandRunner>()

    @BeforeEach
    fun setUp() {
        every { controller.list() } returns listOf(current, other, disabled)
        every { controller.currentId() } returns CURRENT_ID
        every { controller.switchWithAccessibility(any()) } returns false
        coEvery { controller.showPicker() } returns PickerOutcome.SHOWN
        coEvery { elevated.run(any(), any()) } returns ElevatedCommandResult(0, "", false)
    }

    private fun entry(
        id: String,
        enabled: Boolean,
        current: Boolean,
    ) = InputMethodEntry(id, id.substringBefore('/'), "Label of $id", enabled, current, system = false)

    private fun text(result: CallToolResult): String = (result.content[0] as TextContent).text

    private fun args(vararg pairs: Pair<String, Any>): JsonObject =
        JsonObject(
            pairs.associate { (key, value) ->
                key to
                    when (value) {
                        is Boolean -> JsonPrimitive(value)
                        is Number -> JsonPrimitive(value)
                        else -> JsonPrimitive(value.toString())
                    }
            },
        )

    @Nested
    @DisplayName("list_input_methods")
    inner class ListInputMethods {
        @Test
        @DisplayName("lists the input methods, marked untrusted")
        fun listsInputMethods() {
            val result = ListInputMethodsHandler(controller).execute(null)

            assertTrue(text(result).startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
            val json = Json.parseToJsonElement(stripUntrustedWarning(text(result))).jsonObject
            assertEquals(CURRENT_ID, json.getValue("current").jsonPrimitive.content)
            val methods = json.getValue("input_methods").jsonArray.map { it.jsonObject }
            assertEquals(
                listOf(CURRENT_ID, OTHER_ID, DISABLED_ID),
                methods.map { it.getValue("id").jsonPrimitive.content },
            )
            assertEquals(false, methods[2].getValue("enabled").jsonPrimitive.boolean)
            assertEquals("Label of $OTHER_ID", methods[1].getValue("label").jsonPrimitive.content)
            assertEquals("com.other", methods[1].getValue("package_name").jsonPrimitive.content)
        }
    }

    @Nested
    @DisplayName("set_input_method")
    inner class SetInputMethod {
        private val handler = SetInputMethodHandler(controller, elevated)

        @Test
        @DisplayName("switches through the accessibility service without elevation")
        fun switchesWithAccessibility() =
            runTest {
                every { controller.switchWithAccessibility(OTHER_ID) } returns true

                val result = handler.execute(args("id" to OTHER_ID))

                assertTrue(text(result).contains("accessibility service"))
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }

        @Test
        @DisplayName("falls back to ime set with the id quoted, and checks the keyboard in use")
        fun fallsBackToImeSet() =
            runTest {
                every { controller.currentId() } returns OTHER_ID

                val result = handler.execute(args("id" to OTHER_ID))

                coVerify(exactly = 1) { elevated.run("ime set '$OTHER_ID'", any()) }
                assertTrue(text(result).contains("elevated shell"))
                assertTrue(result.isError != true)
            }

        @Test
        @DisplayName("is an error when ime set did not switch the keyboard")
        fun imeSetWithoutEffectIsError() =
            runTest {
                coEvery { elevated.run(any(), any()) } returns ElevatedCommandResult(0, "Unknown input method", false)

                val result = handler.execute(args("id" to OTHER_ID))

                assertEquals(true, result.isError)
                assertTrue(text(result).startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
                assertTrue(text(result).contains("Unknown input method"))
            }

        @Test
        @DisplayName("does nothing for the current input method")
        fun currentIsIdempotent() =
            runTest {
                val result = handler.execute(args("id" to CURRENT_ID))

                assertTrue(text(result).contains("already"))
                verify(exactly = 0) { controller.switchWithAccessibility(any()) }
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }

        @Test
        @DisplayName("refuses a disabled input method")
        fun refusesDisabled() =
            runTest {
                assertThrows<McpToolException.ActionFailed> { handler.execute(args("id" to DISABLED_ID)) }
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }

        @Test
        @DisplayName("refuses an id no installed input method has, or a malformed one")
        fun refusesUnknownOrMalformed() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(args("id" to "com.nope/.Ime")) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(args("id" to "$OTHER_ID'; reboot; '"))
                }
                assertThrows<McpToolException.InvalidParams> { handler.execute(args("id" to 1)) }
                assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }

        @Test
        @DisplayName("an elevation refusal goes through unchanged")
        fun elevationRefusalPropagates() =
            runTest {
                coEvery { elevated.run(any(), any()) } throws McpToolException.PermissionDenied("Denied")

                assertThrows<McpToolException.PermissionDenied> { handler.execute(args("id" to OTHER_ID)) }
            }
    }

    @Nested
    @DisplayName("set_input_method_enabled")
    inner class SetInputMethodEnabled {
        private val handler = SetInputMethodEnabledHandler(controller, elevated)

        @Test
        @DisplayName("enables an input method with ime enable and checks it")
        fun enables() =
            runTest {
                every { controller.list() } returnsMany
                    listOf(
                        listOf(current, other, disabled),
                        listOf(current, other, disabled.copy(enabled = true)),
                    )

                val result = handler.execute(args("id" to DISABLED_ID, "enabled" to true))

                coVerify(exactly = 1) { elevated.run("ime enable '$DISABLED_ID'", any()) }
                assertTrue(text(result).contains("enabled"))
                assertTrue(result.isError != true)
            }

        @Test
        @DisplayName("is an error when ime disable changed nothing")
        fun disableWithoutEffectIsError() =
            runTest {
                val result = handler.execute(args("id" to OTHER_ID, "enabled" to false))

                coVerify(exactly = 1) { elevated.run("ime disable '$OTHER_ID'", any()) }
                assertEquals(true, result.isError)
            }

        @Test
        @DisplayName("does nothing when the input method is already in that state")
        fun alreadyInState() =
            runTest {
                val result = handler.execute(args("id" to OTHER_ID, "enabled" to true))

                assertTrue(text(result).contains("already enabled"))
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }

        @Test
        @DisplayName("refuses a missing or non-boolean enabled")
        fun refusesBadEnabled() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(args("id" to OTHER_ID)) }
                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(args("id" to OTHER_ID, "enabled" to "true"))
                }
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }
    }

    @Nested
    @DisplayName("show_input_method_picker")
    inner class ShowInputMethodPicker {
        private val handler = ShowInputMethodPickerHandler(controller)

        @Test
        @DisplayName("confirms the picker is open only when its window was seen")
        fun pickerShown() =
            runTest {
                assertTrue(text(handler.execute(null)).contains("picker is open"))
            }

        @Test
        @DisplayName("fails, saying Android ignored the request, when no picker window was seen")
        fun pickerIgnored() =
            runTest {
                coEvery { controller.showPicker() } returns PickerOutcome.IGNORED

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(error.message!!.contains("Android ignored the request"))
            }

        @Test
        @DisplayName("fails, saying the picker screen never got the focus")
        fun pickerScreenWithoutFocus() =
            runTest {
                coEvery { controller.showPicker() } returns PickerOutcome.NO_FOCUS

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(error.message!!.contains("never got the focus"))
            }

        @Test
        @DisplayName("fails when the picker screen did not start")
        fun pickerScreenNotStarted() =
            runTest {
                coEvery { controller.showPicker() } returns PickerOutcome.NOT_STARTED

                assertThrows<McpToolException.ActionFailed> { handler.execute(null) }
            }

        @Test
        @DisplayName("needs the accessibility service")
        fun pickerNeedsAccessibility() =
            runTest {
                coEvery { controller.showPicker() } returns PickerOutcome.NO_ACCESSIBILITY

                val error = assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }

                assertTrue(error.message!!.contains("Accessibility service"))
            }
    }

    private companion object {
        const val CURRENT_ID = "com.current/.Ime"
        const val OTHER_ID = "com.other/com.other.ImeService"
        const val DISABLED_ID = "com.disabled/.Ime"
    }
}
