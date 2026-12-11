package com.danielealbano.androidremotecontrolmcp.mcp.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("LogcatParams")
class LogcatParamsTest {
    private fun parse(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `the defaults read the newest 200 info lines of the default buffers`() {
        val query = LogcatParams.parse(null)

        assertEquals(LogcatQuery('I', null, null, null, 200, emptyList(), null), query)
        assertEquals(listOf("-v", "threadtime", "-t", "200", "*:I"), LogcatParams.args(query, null))
    }

    @Test
    fun `a tag silences every other tag`() {
        val query = LogcatParams.parse(parse("""{"tag":"Wifi.State-1","priority":"verbose","buffer":"all"}"""))

        assertEquals(
            listOf("-b", "all", "-v", "threadtime", "-t", "200", "Wifi.State-1:V", "*:S"),
            LogcatParams.args(query, null),
        )
    }

    @Test
    fun `an app and a start time filter by uid and time`() {
        val arguments = """{"package_name":"com.example.app","since":"2026-12-11T09:30:00.25-05:00"}"""
        val query = LogcatParams.parse(parse(arguments))

        assertEquals("com.example.app", query.packageName)
        assertEquals(
            listOf("-v", "threadtime", "-d", "-T", "1796999400.250", "--uid=10200", "*:I"),
            LogcatParams.args(query, 10_200),
        )
    }

    @Test
    fun `elevated is read only when given`() {
        assertNull(LogcatParams.parse(parse("{}")).elevated)
        assertEquals(true, LogcatParams.parse(parse("""{"elevated":true}""")).elevated)
        assertEquals(false, LogcatParams.parse(parse("""{"elevated":false}""")).elevated)
    }
}
