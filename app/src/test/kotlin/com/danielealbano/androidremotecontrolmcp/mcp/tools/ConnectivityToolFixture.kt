package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.connectivity.BluetoothDevicesProvider
import com.danielealbano.androidremotecontrolmcp.services.connectivity.ConnectivityStateProvider
import com.danielealbano.androidremotecontrolmcp.services.connectivity.NetworkSpeedTester
import com.danielealbano.androidremotecontrolmcp.services.connectivity.ShellSecretFiles
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiScanner
import com.danielealbano.androidremotecontrolmcp.services.mcp.ConnectivityToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File

/** The mocked services behind the connectivity tools, with the defaults most tests share, and their helpers. */
internal class ConnectivityToolFixture {
    val state = mockk<ConnectivityStateProvider>()
    val wifiScanner = mockk<WifiScanner>()
    val bluetooth = mockk<BluetoothDevicesProvider>()
    val speedTester = mockk<NetworkSpeedTester>()
    val elevated = mockk<ElevatedCommandRunner>()
    val secrets = mockk<ShellSecretFiles>()
    val deps = ConnectivityToolDeps(state, wifiScanner, bluetooth, speedTester, elevated, secrets)
    val secretFile = File(SECRET_PATH)

    init {
        every { state.packageName } returns PACKAGE
        every { state.isSupported(any()) } returns true
        every { state.hasFineLocation() } returns true
        every { state.radioState(any()) } returns null
        every { secrets.write(any()) } returns secretFile
        every { secrets.delete(any()) } just runs
    }

    fun result(
        output: String = "",
        exitCode: Int = 0,
    ): ElevatedCommandResult = ElevatedCommandResult(exitCode, output, truncated = false)

    /** The only text of [result]. */
    fun textOf(result: CallToolResult): String = (result.content.single() as TextContent).text

    /** The JSON of an untrusted [result], after its warning line. */
    fun untrustedJsonOf(result: CallToolResult): JsonObject {
        val text = textOf(result)
        check(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING)) { "missing the untrusted warning: $text" }
        return Json.parseToJsonElement(stripUntrustedWarning(text)).jsonObject
    }

    companion object {
        const val PACKAGE = "com.danielealbano.androidremotecontrolmcp.gms.debug"
        const val SECRET_PATH = "/storage/emulated/0/Android/data/app/cache/shell/secret-1"
    }
}
