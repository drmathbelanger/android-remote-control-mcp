package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.CallParty
import com.danielealbano.androidremotecontrolmcp.data.model.PrivacyModeConfig
import com.danielealbano.androidremotecontrolmcp.data.model.SimAccount
import com.danielealbano.androidremotecontrolmcp.mcp.IdempotencyStore
import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyModeManager
import com.danielealbano.androidremotecontrolmcp.privacy.PseudonymStore
import com.danielealbano.androidremotecontrolmcp.services.calls.CallPartyResolver
import com.danielealbano.androidremotecontrolmcp.services.calls.CallsManager
import com.danielealbano.androidremotecontrolmcp.services.mcp.CallsToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.TelephonyToolDeps
import com.danielealbano.androidremotecontrolmcp.services.screencapture.ScreenshotRedactor
import com.danielealbano.androidremotecontrolmcp.services.telephony.BlockedNumberStore
import com.danielealbano.androidremotecontrolmcp.services.telephony.CallCompanion
import com.danielealbano.androidremotecontrolmcp.services.telephony.CallLogWriter
import com.danielealbano.androidremotecontrolmcp.services.telephony.InCallAudioPlatform
import com.danielealbano.androidremotecontrolmcp.services.telephony.UssdSender
import com.danielealbano.androidremotecontrolmcp.services.telephony.VoicemailStore
import com.danielealbano.androidremotecontrolmcp.testutil.PrivacyToolTestDoubles
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.JsonObject

internal const val GRANT_COMMAND = "adb shell appops set com.example MANAGE_ONGOING_CALLS allow"

/** The SIM every telephony test sees: subscription 3 in slot 0. */
internal val TEST_SIM =
    SimAccount(
        accountId = 3,
        simSlot = 0,
        displayName = "SIM 1",
        carrierName = "Carrier",
        defaultForCalls = true,
        handleId = "handle-3",
        handleComponent = "com.android.phone/.TelephonyConnectionService",
    )

/**
 * The advanced calls tools over mocked services, a mocked [CallsManager] with [TEST_SIM], a [CallPartyResolver] that
 * keeps each number with no contact, a real [IdempotencyStore] on the test's scheduler, the passthrough gate and a
 * real substitutor over [pseudonyms].
 */
internal class TelephonyToolFixture(
    scope: TestScope,
) {
    val manager = mockk<CallsManager> { coEvery { listAccounts() } returns Result.success(listOf(TEST_SIM)) }
    val resolver =
        mockk<CallPartyResolver> {
            coEvery { resolve(any(), any()) } answers { firstArg<List<String?>>().map { CallParty(it, null) } }
        }
    val callLogWriter = mockk<CallLogWriter>()
    val ussdSender = mockk<UssdSender>()
    val audio = mockk<InCallAudioPlatform>()
    val companion =
        mockk<CallCompanion> {
            every { grantCommand } returns GRANT_COMMAND
            every { isConnected() } returns false
            every { setSpeaker(any()) } returns false
            every { setMuted(any()) } returns false
        }
    val blockedNumbers = mockk<BlockedNumberStore>()
    val voicemails = mockk<VoicemailStore>()
    val pseudonyms = PseudonymStore()
    private val privacyModeManager =
        mockk<PrivacyModeManager> { coEvery { currentConfig() } returns PrivacyModeConfig(enabled = false) }
    private val store = IdempotencyStore(StandardTestDispatcher(scope.testScheduler))
    val gate = PrivacyToolTestDoubles.passthroughGate()
    private val privacy =
        PrivacyToolDeps(
            gate,
            PlaceholderSubstitutor(pseudonyms),
            ScreenshotRedactor(),
        )
    private val deps =
        TelephonyToolDeps(
            calls = CallsToolDeps(manager, store, privacyModeManager, resolver),
            callLogWriter = callLogWriter,
            ussdSender = ussdSender,
            inCallAudio = audio,
            callCompanion = companion,
            blockedNumbers = blockedNumbers,
            voicemails = voicemails,
        )
    private val context = TelephonyToolContext(deps, privacy, PREFIX)
    private val tools =
        callLogWriteTools(context) + ussdTools(context) + inCallAudioTools(context) + blockedNumberTools(context) +
            voicemailTools(context)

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
