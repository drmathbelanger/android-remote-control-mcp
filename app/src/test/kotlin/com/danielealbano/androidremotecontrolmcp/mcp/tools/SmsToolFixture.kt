package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.CallParty
import com.danielealbano.androidremotecontrolmcp.data.model.PrivacyModeConfig
import com.danielealbano.androidremotecontrolmcp.mcp.IdempotencyStore
import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyModeManager
import com.danielealbano.androidremotecontrolmcp.privacy.PseudonymStore
import com.danielealbano.androidremotecontrolmcp.services.calls.CallPartyResolver
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.SmsToolDeps
import com.danielealbano.androidremotecontrolmcp.services.screencapture.ScreenshotRedactor
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsMessaging
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsRepository
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import com.danielealbano.androidremotecontrolmcp.testutil.PrivacyToolTestDoubles
import io.mockk.coEvery
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.JsonObject

/**
 * The SMS tools over a mocked [SmsRepository], [SmsMessaging] and [FileOperationProvider], a mocked
 * [CallPartyResolver] (each number its own party, no contact), a real [IdempotencyStore] on the test's scheduler, the
 * passthrough gate and a real substitutor over [pseudonyms].
 */
internal class SmsToolFixture(
    scope: TestScope,
    privacyEnabled: Boolean = false,
) {
    val repository = mockk<SmsRepository>()
    val messaging = mockk<SmsMessaging>()
    val files = mockk<FileOperationProvider>()
    val resolver =
        mockk<CallPartyResolver> {
            coEvery { resolve(any(), any()) } answers { firstArg<List<String?>>().map { CallParty(it, null) } }
        }
    val pseudonyms = PseudonymStore()
    private val privacyModeManager =
        mockk<PrivacyModeManager> { coEvery { currentConfig() } returns PrivacyModeConfig(enabled = privacyEnabled) }
    private val store = IdempotencyStore(StandardTestDispatcher(scope.testScheduler))
    private val privacy =
        PrivacyToolDeps(
            PrivacyToolTestDoubles.passthroughGate(),
            PlaceholderSubstitutor(pseudonyms),
            ScreenshotRedactor(),
        )
    private val context =
        SmsToolContext(SmsToolDeps(repository, messaging, store, privacyModeManager, resolver, files), privacy, PREFIX)
    private val tools = smsReadTools(context) + smsActionTools(context)

    val names: List<String> get() = tools.map { it.name }

    suspend fun call(
        name: String,
        arguments: JsonObject,
    ): CallToolResult = tools.single { it.name == name }.execute(arguments)

    /** The tool's failure, or null when it succeeded. */
    suspend fun failure(
        name: String,
        arguments: JsonObject,
    ): Throwable? = runCatching { call(name, arguments) }.exceptionOrNull()
}
