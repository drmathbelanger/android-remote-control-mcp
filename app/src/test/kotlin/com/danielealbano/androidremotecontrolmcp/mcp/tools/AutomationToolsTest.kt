package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.content.Intent
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.assistant.AssistantResolver
import com.danielealbano.androidremotecontrolmcp.services.assistant.AssistantTarget
import com.danielealbano.androidremotecontrolmcp.services.intents.IntentDispatcher
import com.danielealbano.androidremotecontrolmcp.services.intents.SendIntentRequest
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerClient
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerState
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerStatus
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerTask
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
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

@DisplayName("Automation tools")
class AutomationToolsTest {
    private val tasker = mockk<TaskerClient>(relaxUnitFun = true)
    private val intentDispatcher = mockk<IntentDispatcher>()
    private val assistantResolver = mockk<AssistantResolver>()

    @BeforeEach
    fun setUp() {
        every { tasker.appPackageName } returns APP_PACKAGE
        every { tasker.status() } returns TaskerStatus(TaskerState.READY, TASKER_PACKAGE)
        every { tasker.listTasks() } returns listOf(TaskerTask("Lights", "Home"), TaskerTask("Loose", null))
        coEvery { intentDispatcher.sendIntent(any()) } returns Result.success(Unit)
        every { assistantResolver.resolve(any()) } returns AssistantTarget.Direct(GOOGLE)
    }

    private fun text(result: CallToolResult): String = (result.content[0] as TextContent).text

    private fun args(vararg pairs: Pair<String, JsonElement>): JsonObject = JsonObject(mapOf(*pairs))

    private fun strings(vararg values: String): JsonArray = JsonArray(values.map { JsonPrimitive(it) })

    @Nested
    @DisplayName("run_tasker_task")
    inner class RunTaskerTask {
        private val handler = RunTaskerTaskHandler(tasker)

        @Test
        @DisplayName("sends the task with its parameters and variables to the installed Tasker")
        fun runsTask() {
            val result =
                handler.execute(
                    args(
                        "task" to JsonPrimitive("Lights"),
                        "parameters" to strings("on", "50"),
                        "variables" to JsonObject(mapOf("room" to JsonPrimitive("kitchen"))),
                    ),
                )

            verify(exactly = 1) {
                tasker.runTask(
                    TASKER_PACKAGE,
                    "Lights",
                    listOf("%par1" to "on", "%par2" to "50", "%room" to "kitchen"),
                )
            }
            assertTrue(text(result).contains("Lights"))
        }

        @Test
        @DisplayName("sends a task without parameters")
        fun runsTaskWithoutParameters() {
            handler.execute(args("task" to JsonPrimitive("Lights")))

            verify(exactly = 1) { tasker.runTask(TASKER_PACKAGE, "Lights", emptyList()) }
        }

        @Test
        @DisplayName("says Tasker is missing")
        fun taskerMissing() {
            every { tasker.status() } returns TaskerStatus(TaskerState.NOT_INSTALLED, null)

            assertThrows<McpToolException.ActionFailed> { handler.execute(args("task" to JsonPrimitive("Lights"))) }
            verify(exactly = 0) { tasker.runTask(any(), any(), any()) }
        }

        @Test
        @DisplayName("names the permission and the adb command that grants it")
        fun permissionMissing() {
            every { tasker.status() } returns TaskerStatus(TaskerState.PERMISSION_MISSING, TASKER_PACKAGE)

            val error =
                assertThrows<McpToolException.PermissionDenied> {
                    handler.execute(args("task" to JsonPrimitive("Lights")))
                }

            assertTrue(
                error.message!!.contains(
                    "adb shell pm grant $APP_PACKAGE net.dinglisch.android.tasker.PERMISSION_RUN_TASKS",
                ),
            )
        }

        @Test
        @DisplayName("says Tasker is off, or refuses other apps")
        fun taskerOffOrClosed() {
            every { tasker.status() } returns TaskerStatus(TaskerState.DISABLED, TASKER_PACKAGE)
            assertThrows<McpToolException.ActionFailed> { handler.execute(args("task" to JsonPrimitive("Lights"))) }

            every { tasker.status() } returns TaskerStatus(TaskerState.EXTERNAL_ACCESS_OFF, TASKER_PACKAGE)
            val error =
                assertThrows<McpToolException.PermissionDenied> {
                    handler.execute(args("task" to JsonPrimitive("Lights")))
                }
            assertTrue(error.message!!.contains("Allow External Access"))
            verify(exactly = 0) { tasker.runTask(any(), any(), any()) }
        }

        @Test
        @DisplayName("refuses a missing, blank, too long or non-string task")
        fun refusesBadTask() {
            assertThrows<McpToolException.InvalidParams> { handler.execute(null) }
            assertThrows<McpToolException.InvalidParams> { handler.execute(args("task" to JsonPrimitive(" "))) }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args("task" to JsonPrimitive("x".repeat(RunTaskerTaskHandler.MAX_TEXT_LENGTH + 1))))
            }
            assertThrows<McpToolException.InvalidParams> { handler.execute(args("task" to JsonPrimitive(1))) }
        }

        @Test
        @DisplayName("refuses parameters that are not an array of at most 10 strings")
        fun refusesBadParameters() {
            val task = "task" to JsonPrimitive("Lights")
            val tooMany = strings(*Array(RunTaskerTaskHandler.MAX_PARAMETERS + 1) { "v" })
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args(task, "parameters" to JsonPrimitive("on")))
            }
            assertThrows<McpToolException.InvalidParams> {
                handler.execute(args(task, "parameters" to JsonArray(listOf(JsonPrimitive(1)))))
            }
            assertThrows<McpToolException.InvalidParams> { handler.execute(args(task, "parameters" to tooMany)) }
            verify(exactly = 0) { tasker.runTask(any(), any(), any()) }
        }

        @Test
        @DisplayName("refuses variables with a name that is not lower-case or a value that is not a string")
        fun refusesBadVariables() {
            val task = "task" to JsonPrimitive("Lights")
            listOf(
                JsonObject(mapOf("Room" to JsonPrimitive("kitchen"))),
                JsonObject(mapOf("room;x" to JsonPrimitive("kitchen"))),
                JsonObject(mapOf("room" to JsonPrimitive(1))),
                JsonObject(mapOf("room" to JsonNull)),
            ).forEach { variables ->
                assertThrows<McpToolException.InvalidParams> { handler.execute(args(task, "variables" to variables)) }
            }
            assertThrows<McpToolException.InvalidParams> { handler.execute(args(task, "variables" to strings("a"))) }
            verify(exactly = 0) { tasker.runTask(any(), any(), any()) }
        }
    }

    @Nested
    @DisplayName("list_tasker_tasks")
    inner class ListTaskerTasks {
        private val handler = ListTaskerTasksHandler(tasker)

        @Test
        @DisplayName("lists the tasks with their projects, marked untrusted")
        fun listsTasks() {
            val result = handler.execute(null)

            assertTrue(text(result).startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
            val json = Json.parseToJsonElement(stripUntrustedWarning(text(result))).jsonObject
            assertEquals(2, json.getValue("count").jsonPrimitive.int)
            val tasks = json.getValue("tasks").jsonArray
            val first = tasks[0].jsonObject
            assertEquals("Lights", first.getValue("name").jsonPrimitive.content)
            assertEquals("Home", first.getValue("project").jsonPrimitive.content)
            assertEquals(JsonNull, tasks[1].jsonObject.getValue("project"))
        }

        @Test
        @DisplayName("lists the tasks even while Tasker is off")
        fun listsWhileTaskerOff() {
            every { tasker.status() } returns TaskerStatus(TaskerState.DISABLED, TASKER_PACKAGE)

            assertTrue(text(handler.execute(null)).contains("Lights"))
        }

        @Test
        @DisplayName("needs Tasker installed and its permission granted")
        fun needsTaskerAndPermission() {
            every { tasker.status() } returns TaskerStatus(TaskerState.NOT_INSTALLED, null)
            assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

            every { tasker.status() } returns TaskerStatus(TaskerState.PERMISSION_MISSING, TASKER_PACKAGE)
            assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }
            verify(exactly = 0) { tasker.listTasks() }
        }

        @Test
        @DisplayName("fails when Tasker gives no task list")
        fun noTaskList() {
            every { tasker.listTasks() } returns null

            assertThrows<McpToolException.ActionFailed> { handler.execute(null) }
        }
    }

    @Nested
    @DisplayName("start_voice_assistant")
    inner class StartVoiceAssistant {
        private val handler = StartVoiceAssistantHandler(intentDispatcher, assistantResolver)

        private fun request(
            action: String,
            packageName: String,
        ) = SendIntentRequest(type = "activity", action = action, packageName = packageName)

        @Test
        @DisplayName("starts the assistant Android would start, by default")
        fun startsAssistant() =
            runTest {
                val result = handler.execute(null)

                coVerify(exactly = 1) { intentDispatcher.sendIntent(request(Intent.ACTION_ASSIST, GOOGLE)) }
                assertTrue(text(result).contains("started (assist): $GOOGLE"))
            }

        @Test
        @DisplayName("starts the voice command screen")
        fun startsVoiceCommand() =
            runTest {
                every { assistantResolver.resolve(Intent.ACTION_VOICE_COMMAND) } returns AssistantTarget.Direct(GOOGLE)

                val result = handler.execute(args("mode" to JsonPrimitive("voice_command")))

                coVerify(exactly = 1) { intentDispatcher.sendIntent(request(Intent.ACTION_VOICE_COMMAND, GOOGLE)) }
                assertTrue(text(result).contains("voice_command"))
            }

        @Test
        @DisplayName("starts the default assistant app instead of Android's app chooser, and says so")
        fun startsDefaultAssistantInsteadOfChooser() =
            runTest {
                every { assistantResolver.resolve(Intent.ACTION_ASSIST) } returns
                    AssistantTarget.DefaultAssistant(GOOGLE)

                val result = handler.execute(null)

                coVerify(exactly = 1) { intentDispatcher.sendIntent(request(Intent.ACTION_ASSIST, GOOGLE)) }
                assertTrue(text(result).contains("default assistant app"))
            }

        @Test
        @DisplayName("starts nothing and says Android would only show its app chooser")
        fun refusesChooser() =
            runTest {
                every { assistantResolver.resolve(Intent.ACTION_ASSIST) } returns
                    AssistantTarget.Chooser(listOf(GOOGLE, OTHER_ASSISTANT))

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(error.message!!.contains("app chooser"))
                assertTrue(error.message!!.contains(OTHER_ASSISTANT))
                coVerify(exactly = 0) { intentDispatcher.sendIntent(any()) }
            }

        @Test
        @DisplayName("says no app handles the action")
        fun refusesUnhandled() =
            runTest {
                every { assistantResolver.resolve(Intent.ACTION_ASSIST) } returns AssistantTarget.Unhandled

                assertThrows<McpToolException.ActionFailed> { handler.execute(null) }
                coVerify(exactly = 0) { intentDispatcher.sendIntent(any()) }
            }

        @Test
        @DisplayName("refuses an unknown mode")
        fun refusesUnknownMode() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(args("mode" to JsonPrimitive("x"))) }
                coVerify(exactly = 0) { intentDispatcher.sendIntent(any()) }
            }

        @Test
        @DisplayName("fails when Android does not start the assistant")
        fun failsWhenStartFails() =
            runTest {
                coEvery { intentDispatcher.sendIntent(any()) } returns
                    Result.failure(IllegalArgumentException("No activity found to handle intent"))

                val error = assertThrows<McpToolException.ActionFailed> { handler.execute(null) }

                assertTrue(error.message!!.contains("No activity found"))
            }
    }

    private companion object {
        const val APP_PACKAGE = "com.danielealbano.androidremotecontrolmcp"
        const val TASKER_PACKAGE = "net.dinglisch.android.taskerm"
        const val GOOGLE = "com.google.android.googlequicksearchbox"
        const val OTHER_ASSISTANT = "com.example.assistant"
    }
}
