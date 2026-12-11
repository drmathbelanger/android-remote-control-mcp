package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.appadmin.ApkStager
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppPackageInfo
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppShortcuts
import com.danielealbano.androidremotecontrolmcp.services.appadmin.PackageDialogs
import com.danielealbano.androidremotecontrolmcp.services.mcp.AppAdminToolDeps
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandResult
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import com.danielealbano.androidremotecontrolmcp.testutil.PrivacyToolTestDoubles
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Mocked dependencies of the app administration tools and helpers to call them. */
internal class AppAdminToolFixture {
    val elevated = mockk<ElevatedCommandRunner>()
    val apkStager = mockk<ApkStager>(relaxUnitFun = true)
    val packageDialogs = mockk<PackageDialogs>()
    val packageInfo =
        mockk<AppPackageInfo> {
            every { ownPackageName } returns OWN_PACKAGE
            every { userId } returns 0
        }
    val shortcuts = mockk<AppShortcuts>()
    val deps =
        AppAdminToolDeps(
            elevated,
            apkStager,
            packageDialogs,
            packageInfo,
            shortcuts,
            PrivacyToolTestDoubles.passthroughGate(),
        )

    /** Every elevated command ends with [exitCode] and prints [output]. */
    fun elevatedReturns(
        output: String,
        exitCode: Int = 0,
    ) {
        coEvery { elevated.run(any(), any()) } returns ElevatedCommandResult(exitCode, output, truncated = false)
    }

    companion object {
        const val OWN_PACKAGE = "com.danielealbano.androidremotecontrolmcp"
        const val PACKAGE = "com.example.app"

        /** A JSON object of strings, numbers and booleans. */
        fun args(vararg pairs: Pair<String, Any>): JsonObject =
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

        /** The text of the first content block. */
        fun text(result: CallToolResult): String = (result.content[0] as TextContent).text
    }
}
