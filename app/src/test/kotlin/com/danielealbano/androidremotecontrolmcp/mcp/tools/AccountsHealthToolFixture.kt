package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.PrivacyModeConfig
import com.danielealbano.androidremotecontrolmcp.mcp.InFlightToolCalls
import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyModeManager
import com.danielealbano.androidremotecontrolmcp.privacy.PseudonymStore
import com.danielealbano.androidremotecontrolmcp.services.accounts.DeviceAccountsReader
import com.danielealbano.androidremotecontrolmcp.services.health.HealthConnectGateway
import com.danielealbano.androidremotecontrolmcp.services.mcp.AccountsHealthToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps
import com.danielealbano.androidremotecontrolmcp.services.screencapture.ScreenshotRedactor
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import com.danielealbano.androidremotecontrolmcp.testutil.PrivacyToolTestDoubles
import com.danielealbano.androidremotecontrolmcp.testutil.RecordingServerLogRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** 10:00 in Toronto on 2026-12-11. */
internal val HEALTH_TEST_CLOCK: Clock = Clock.fixed(Instant.parse("2026-12-11T15:00:00Z"), ZoneId.of("America/Toronto"))

internal const val HEALTH_TEST_PACKAGE = "com.example.arc"

/**
 * The accounts & health tools over mocked services, the passthrough gate and a real substitutor, on Android 17 with
 * Health Connect available and every permission granted unless a test says otherwise.
 */
internal class AccountsHealthToolFixture(
    privacyEnabled: Boolean = false,
) {
    val accounts = mockk<DeviceAccountsReader>()
    val health = mockk<HealthConnectGateway>()
    val elevated = mockk<ElevatedCommandRunner>()
    val gate = PrivacyToolTestDoubles.passthroughGate()
    private val privacyModeManager =
        mockk<PrivacyModeManager> { coEvery { currentConfig() } returns PrivacyModeConfig(enabled = privacyEnabled) }
    val context =
        AccountsHealthToolContext(
            AccountsHealthToolDeps(accounts, health, elevated, privacyModeManager),
            PrivacyToolDeps(gate, PlaceholderSubstitutor(PseudonymStore()), ScreenshotRedactor()),
            PREFIX,
        ) { HEALTH_TEST_CLOCK }

    suspend fun read(values: JsonObject) = ReadHealthRecordsHandler(context).execute(values)

    suspend fun aggregate(values: JsonObject) = AggregateHealthDataHandler(context).execute(values)

    init {
        every { health.sdkInt } returns ANDROID_17
        every { health.packageName } returns HEALTH_TEST_PACKAGE
        every { health.isAvailable() } returns true
        every { health.isGranted(any()) } returns true
    }

    private companion object {
        const val ANDROID_17 = 37
    }
}

/** What a registration put on the SDK server: each tool's name, description and input schema, in order. */
internal class RegisteredTools(
    val names: List<String>,
    val descriptions: List<String>,
    val schemas: List<ToolSchema>,
)

/** Runs a registration against a [LoggedToolRegistrar] over a mocked SDK [Server] and returns what it registered. */
internal object AccountsHealthRegistrationProbe {
    fun register(block: (LoggedToolRegistrar) -> Unit): RegisteredTools {
        val server = mockk<Server>(relaxed = true)
        val names = mutableListOf<String>()
        val descriptions = mutableListOf<String>()
        val schemas = mutableListOf<ToolSchema>()
        every {
            server.addTool(
                name = capture(names),
                description = capture(descriptions),
                inputSchema = capture(schemas),
                handler = any(),
            )
        } returns Unit
        block(LoggedToolRegistrar(server, RecordingServerLogRepository(), inFlightToolCalls = InFlightToolCalls()))
        return RegisteredTools(names, descriptions, schemas)
    }
}

/** The failure of [block], or null when it succeeded. */
internal suspend fun toolFailure(block: suspend () -> Unit): Throwable? = runCatching { block() }.exceptionOrNull()
