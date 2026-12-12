package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ServerConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ShellConfig
import com.danielealbano.androidremotecontrolmcp.data.model.ShellLimit
import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.device.LogTail
import com.danielealbano.androidremotecontrolmcp.services.device.LogcatReader
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

private const val PACKAGE = "com.danielealbano.androidremotecontrolmcp"

@DisplayName("Diagnostics tools")
class DiagnosticsToolsTest {
    private val logcat = mockk<LogcatReader>()
    private val elevated = mockk<ElevatedCommandRunner>()
    private val settings = mockk<SettingsRepository>()
    private val command = slot<String>()

    private fun parse(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Nested
    @DisplayName("read_logcat")
    inner class LogcatTests {
        private val handler = ReadLogcatHandler(logcat, elevated, settings)
        private val dumpArgs = slot<List<String>>()

        private fun withReadLogs(
            granted: Boolean,
            outputPerCallKib: Int? = null,
        ) {
            every { logcat.hasReadLogs() } returns granted
            every { logcat.packageName } returns PACKAGE
            val limits = outputPerCallKib?.let { mapOf(ShellLimit.OUTPUT_PER_CALL_KIB to it) }.orEmpty()
            coEvery { settings.getServerConfig() } returns ServerConfig(shellConfig = ShellConfig(limits = limits))
        }

        @Test
        fun `with READ_LOGS runs logcat as the app`() =
            runTest {
                withReadLogs(true)
                coEvery { logcat.dump(capture(dumpArgs), 200, MAX_LOG_BYTES) } returns
                    LogTail(listOf("12-11 10:00:00.000  1000  1001 I Tag: hello"), 0)

                val json = untrustedJson(handler.execute(null))

                assertEquals(listOf("-v", "threadtime", "-d", "*:I"), dumpArgs.captured)
                assertEquals("read_logs", json["source"]?.jsonPrimitive?.content)
                assertEquals("app_only_in_background", json["scope"]?.jsonPrimitive?.content)
                assertTrue(json["log"]!!.jsonPrimitive.content.contains("hello"))
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }

        @Test
        fun `without READ_LOGS falls back to the elevated shell, every value quoted`() =
            runTest {
                withReadLogs(false)
                every { logcat.uidOf("com.example.app") } returns 10_123
                coEvery { elevated.run(capture(command), any()) } returns
                    ElevatedCommandResult(0, "line one\nline two\n", false)

                val json =
                    untrustedJson(
                        handler.execute(
                            buildJsonObject {
                                put("priority", "error")
                                put("tag", "ActivityManager")
                                put("package_name", "com.example.app")
                                put("lines", 50)
                                put("buffer", "system")
                            },
                        ),
                    )

                assertEquals(
                    "set -o pipefail; logcat '-b' 'system' '-v' 'threadtime' '-d' '--uid=10123' " +
                        "'ActivityManager:E' '*:S' | tail -c ${MAX_LOG_BYTES + 1}",
                    command.captured,
                )
                assertEquals("elevated", json["source"]?.jsonPrimitive?.content)
                assertEquals(0, json["exit_code"]?.jsonPrimitive?.int)
                assertEquals("all", json["scope"]?.jsonPrimitive?.content)
                assertEquals(2, json["line_count"]?.jsonPrimitive?.int)
            }

        @Test
        fun `a small Shell output per call keeps the newest lines within it`() =
            runTest {
                withReadLogs(false, outputPerCallKib = 16)
                coEvery { elevated.run(capture(command), any()) } returns ElevatedCommandResult(0, "only line\n", false)

                val json = untrustedJson(handler.execute(null))

                assertTrue(command.captured.endsWith("| tail -c ${16 * 1024}"))
                assertEquals(1, json["line_count"]?.jsonPrimitive?.int)
            }

        @Test
        fun `as the app, lines counts the lines the priority filter kept`() =
            runTest {
                withReadLogs(true)
                coEvery { logcat.dump(capture(dumpArgs), 5, MAX_LOG_BYTES) } returns LogTail(listOf("W one"), 0)

                handler.execute(buildJsonObject { put("lines", 5) })

                assertEquals(listOf("-v", "threadtime", "-d", "*:I"), dumpArgs.captured)
                assertFalse("-t" in dumpArgs.captured)
            }

        @Test
        fun `through the elevated shell, the priority filter runs first and the newest lines are kept after it`() =
            runTest {
                withReadLogs(false)
                val filtered = (1..10).joinToString("\n", postfix = "\n") { "12-11 10:00:00.000 1 W Tag: warning $it" }
                coEvery { elevated.run(capture(command), any()) } returns ElevatedCommandResult(0, filtered, false)

                val json =
                    untrustedJson(
                        handler.execute(
                            buildJsonObject {
                                put("lines", 3)
                                put("priority", "warn")
                            },
                        ),
                    )

                assertFalse(command.captured.contains("'-t'"))
                assertTrue(command.captured.contains("'-d' '*:W' | tail -c"))
                assertEquals(3, json["line_count"]?.jsonPrimitive?.int)
                assertEquals(7, json["dropped_lines"]?.jsonPrimitive?.int)
                val kept = json["log"]!!.jsonPrimitive.content.lines()
                assertEquals(listOf("warning 8", "warning 9", "warning 10"), kept.map { it.substringAfter("Tag: ") })
            }

        @Test
        fun `since dumps from that time`() =
            runTest {
                withReadLogs(true)
                coEvery { logcat.dump(capture(dumpArgs), any(), any()) } returns LogTail(emptyList(), 0)

                handler.execute(buildJsonObject { put("since", "1970-01-01T00:00:01.5Z") })

                assertEquals(listOf("-v", "threadtime", "-d", "-T", "1.500", "*:I"), dumpArgs.captured)
            }

        @Test
        fun `elevated true uses the elevated shell even with READ_LOGS`() =
            runTest {
                withReadLogs(true)
                coEvery { elevated.run(any(), any()) } returns ElevatedCommandResult(0, "", false)

                handler.execute(buildJsonObject { put("elevated", true) })

                coVerify(exactly = 1) { elevated.run(any(), any()) }
                coVerify(exactly = 0) { logcat.dump(any(), any(), any()) }
            }

        @Test
        fun `elevated false without READ_LOGS names the adb grant`() =
            runTest {
                withReadLogs(false)

                val error =
                    assertThrows<McpToolException.PermissionDenied> {
                        handler.execute(buildJsonObject { put("elevated", false) })
                    }

                assertTrue(error.message!!.contains("adb shell pm grant $PACKAGE android.permission.READ_LOGS"))
            }

        @Test
        fun `an elevation refusal also names the READ_LOGS grant`() =
            runTest {
                withReadLogs(false)
                coEvery { elevated.run(any(), any()) } throws McpToolException.PermissionDenied("Refused: disabled.")

                val error = assertThrows<McpToolException.PermissionDenied> { handler.execute(null) }

                assertTrue(error.message!!.startsWith("Refused: disabled."))
                assertTrue(error.message!!.contains("pm grant $PACKAGE android.permission.READ_LOGS"))
            }

        @Test
        fun `a cut first line of the elevated output is dropped and the answer marked truncated`() =
            runTest {
                withReadLogs(false)
                val longOutput = "partial line\n" + "x".repeat(MAX_LOG_BYTES)
                coEvery { elevated.run(any(), any()) } returns ElevatedCommandResult(0, longOutput, false)

                val json = untrustedJson(handler.execute(null))

                assertEquals("true", json["truncated"]?.jsonPrimitive?.content)
                assertFalse(json["log"]!!.jsonPrimitive.content.contains("partial"))
            }

        @Test
        fun `an unknown package is refused`() =
            runTest {
                withReadLogs(true)
                every { logcat.uidOf("com.example.missing") } returns null

                assertThrows<McpToolException.InvalidParams> {
                    handler.execute(buildJsonObject { put("package_name", "com.example.missing") })
                }
            }

        @ParameterizedTest
        @ValueSource(
            strings = [
                """{"priority":"loud"}""",
                """{"tag":"Tag; reboot"}""",
                """{"tag":"Tag:E"}""",
                """{"tag":"*"}""",
                """{"tag":""}""",
                """{"package_name":"com.example;reboot"}""",
                """{"since":"yesterday"}""",
                """{"since":"1969-12-31T23:59:59Z"}""",
                """{"lines":0}""",
                """{"lines":5001}""",
                """{"buffer":"kernel"}""",
                """{"elevated":"yes"}""",
            ],
        )
        fun `refuses invalid arguments before running anything`(arguments: String) =
            runTest {
                withReadLogs(true)

                assertThrows<McpToolException.InvalidParams> { handler.execute(parse(arguments)) }
                coVerify(exactly = 0) { logcat.dump(any(), any(), any()) }
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }
    }

    @Nested
    @DisplayName("dumpsys")
    inner class DumpsysTests {
        private val handler = DumpsysHandler(elevated)

        @Test
        fun `runs dumpsys with the quoted service and arguments`() =
            runTest {
                coEvery { elevated.run(capture(command), any()) } returns
                    ElevatedCommandResult(0, "Current Battery Service state:\n", false)

                val json =
                    untrustedJson(
                        handler.execute(
                            buildJsonObject {
                                put("service", "battery")
                                putJsonArray("args") {
                                    add("--checkin")
                                }
                            },
                        ),
                    )

                assertEquals("dumpsys 'battery' '--checkin'", command.captured)
                assertEquals(0, json["exit_code"]?.jsonPrimitive?.int)
                assertEquals(JsonNull, json["next_offset"])
            }

        @Test
        fun `an offset skips bytes and a truncated answer gives the next offset`() =
            runTest {
                coEvery { elevated.run(capture(command), any()) } returns
                    ElevatedCommandResult(0, "é".repeat(10), true)

                val json = untrustedJson(handler.execute(parse("""{"service":"activity","offset":100}""")))

                assertEquals("dumpsys 'activity' | tail -c '+101'", command.captured)
                assertEquals(120, json["next_offset"]?.jsonPrimitive?.int)
            }

        @Test
        fun `an elevation refusal reaches the client`() =
            runTest {
                coEvery { elevated.run(any(), any()) } throws McpToolException.PermissionDenied("Refused")

                assertThrows<McpToolException.PermissionDenied> { handler.execute(parse("""{"service":"battery"}""")) }
            }

        @ParameterizedTest
        @ValueSource(
            strings = [
                """{}""",
                """{"service":""}""",
                """{"service":"-l"}""",
                """{"service":"battery; reboot"}""",
                """{"service":"battery","args":"-a"}""",
                """{"service":"battery","args":[1]}""",
                """{"service":"battery","args":["$(reboot)"]}""",
                """{"service":"battery","args":["a b"]}""",
                """{"service":"battery","offset":-1}""",
            ],
        )
        fun `refuses invalid arguments before running anything`(arguments: String) =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler.execute(parse(arguments)) }
                coVerify(exactly = 0) { elevated.run(any(), any()) }
            }

        @Test
        fun `refuses more than the maximum number of arguments`() =
            runTest {
                val arguments =
                    buildJsonObject {
                        put("service", "battery")
                        putJsonArray("args") {
                            repeat(DumpsysParams.MAX_ARGS + 1) { add("-a") }
                        }
                    }

                assertThrows<McpToolException.InvalidParams> { handler.execute(arguments) }
            }
    }

    @Nested
    @DisplayName("list_dumpsys_services")
    inner class ListServicesTests {
        private val handler = ListDumpsysServicesHandler(elevated)

        @Test
        fun `lists the service names`() =
            runTest {
                coEvery { elevated.run(LIST_SERVICES_COMMAND, any()) } returns
                    ElevatedCommandResult(0, "Currently running services:\n  activity\n  battery\n", false)

                val json = untrustedJson(handler.execute())

                assertEquals(2, json["count"]?.jsonPrimitive?.int)
                assertEquals("battery", json["services"]!!.jsonArray[1].jsonPrimitive.content)
            }

        @Test
        fun `a failed command is an error`() =
            runTest {
                coEvery { elevated.run(any(), any()) } returns ElevatedCommandResult(1, "error", false)

                assertThrows<McpToolException.ActionFailed> { handler.execute() }
            }
    }
}
