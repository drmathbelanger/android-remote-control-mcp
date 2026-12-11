package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.PrivacyModeConfig
import com.danielealbano.androidremotecontrolmcp.integration.McpIntegrationTestHelper
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyModeStatus
import com.danielealbano.androidremotecontrolmcp.services.calls.CallPartyResolver
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.SmsToolDeps
import com.danielealbano.androidremotecontrolmcp.services.screencapture.ScreenshotRedactor
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsMessage
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsPage
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

private const val NUMBER = "+15555550100"
private const val BODY = "Call me back at +1 555 555 0199"

@DisplayName("SMS tools and Privacy Mode")
class SmsToolPrivacyTest {
    private val deps = McpIntegrationTestHelper.createMockDependencies()
    private val gate = spyk(deps.privacyToolGate)
    private val repository = mockk<SmsRepository>()
    private val context =
        SmsToolContext(
            SmsToolDeps(
                repository,
                mockk(),
                deps.idempotencyStore,
                deps.privacyModeManager,
                CallPartyResolver(deps.contactsManager, deps.privacyModeManager, gate),
                mockk(),
            ),
            PrivacyToolDeps(gate, deps.placeholderSubstitutor, ScreenshotRedactor()),
            PREFIX,
        )
    private val search = smsReadTools(context).single { it.name == SmsToolNames.SEARCH_SMS }

    private fun page(body: String?) =
        Result.success(
            SmsPage(listOf(SmsMessage(1, 2, 1, NUMBER, 0, null, true, null, null, body)), 0, false),
        )

    private suspend fun messageOf() =
        jsonOf(search.execute(buildJsonObject { }))
            .getValue("messages")
            .jsonArray
            .single()
            .jsonObject

    @BeforeEach
    fun setUp() {
        McpIntegrationTestHelper.mockAndroidLog()
        coEvery { deps.contactsManager.findByNumber(any()) } returns Result.success(null)
    }

    @AfterEach
    fun tearDown() {
        McpIntegrationTestHelper.unmockAndroidLog()
    }

    @Test
    fun `off, nothing is processed`() =
        runTest {
            coEvery { repository.searchSms(any(), any(), any()) } returns page(BODY)
            val message = messageOf()
            assertEquals(NUMBER, message["number"]?.jsonPrimitive?.content)
            assertEquals(BODY, message["body"]?.jsonPrimitive?.content)
            coVerify(exactly = 0) { gate.texts(any()) }
            coVerify(exactly = 0) { gate.fields(any()) }
        }

    @Test
    fun `on, numbers are pseudonymized and texts fail closed without the model`() =
        runTest {
            McpIntegrationTestHelper.setPrivacy(
                deps,
                PrivacyModeConfig(enabled = true),
                PrivacyModeStatus.Unavailable("x"),
            )
            coEvery { repository.searchSms(any(), any(), any()) } returns page(null)
            val message = messageOf()
            val number = message["number"]?.jsonPrimitive?.content.orEmpty()
            assertTrue(number.startsWith("PHONE#"), number)

            coEvery { repository.searchSms(any(), any(), any()) } returns page(BODY)
            val error = runCatching { search.execute(buildJsonObject { }) }.exceptionOrNull()
            assertInstanceOf(McpToolException.PrivacyModeUnavailable::class.java, error)
        }
}
