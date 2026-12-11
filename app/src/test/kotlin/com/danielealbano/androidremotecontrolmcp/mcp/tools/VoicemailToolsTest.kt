package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.telephony.VOICEMAIL_DENIED_MESSAGE
import com.danielealbano.androidremotecontrolmcp.services.telephony.VoicemailNumber
import com.danielealbano.androidremotecontrolmcp.services.telephony.VoicemailRow
import io.mockk.coEvery
import io.mockk.coVerify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

private val VOICEMAIL =
    VoicemailRow(
        voicemailId = 5L,
        number = "+15555550100",
        dateMillis = 1_796_029_964_000L,
        durationSeconds = 21L,
        read = false,
        transcription = "Call me back",
        hasAudio = true,
        mimeType = "audio/amr",
    )

private const val VOICEMAIL_JSON =
    """{"voicemail_id":5,"number":"+15555550100","contact":null,"date":"2026-11-30T09:12:44Z",""" +
        """"duration_seconds":21,"read":false,"transcription":"Call me back","has_audio":true,""" +
        """"mime_type":"audio/amr"}"""

@DisplayName("Voicemail tools")
class VoicemailToolsTest {
    private fun invalid(error: Throwable?): String? =
        assertInstanceOf(McpToolException.InvalidParams::class.java, error).message

    private fun actionFailed(error: Throwable?): String? =
        assertInstanceOf(McpToolException.ActionFailed::class.java, error).message

    @Test
    fun `list pages the voicemails with the warning`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.voicemails.list(51, 0) } returns listOf(VOICEMAIL)

            val result = tools.call(TelephonyToolNames.LIST_VOICEMAILS, buildJsonObject { })

            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(result))
            assertEquals("""{"voicemails":[$VOICEMAIL_JSON],"offset":0,"has_more":false}""", jsonOf(result).toString())
        }

    @Test
    fun `list passes the default phone app refusal`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.voicemails.list(any(), any()) } throws
                McpToolException.PermissionDenied(VOICEMAIL_DENIED_MESSAGE)

            val error = tools.failure(TelephonyToolNames.LIST_VOICEMAILS, buildJsonObject { })

            val denied = assertInstanceOf(McpToolException.PermissionDenied::class.java, error)
            assertEquals(VOICEMAIL_DENIED_MESSAGE, denied.message)
        }

    @Test
    fun `get returns the voicemail and saves its audio when asked`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.voicemails.get(5L) } returns VOICEMAIL
            coEvery { tools.voicemails.saveAudio(5L, "downloads", "vm/5.amr") } returns 2048L

            val plain = tools.call(TelephonyToolNames.GET_VOICEMAIL, buildJsonObject { put("voicemail_id", 5) })
            val saving =
                buildJsonObject {
                    put("voicemail_id", 5)
                    put("location_id", "downloads")
                    put("path", "vm/5.amr")
                }
            val saved = tools.call(TelephonyToolNames.GET_VOICEMAIL, saving)

            assertEquals("""{"voicemail":$VOICEMAIL_JSON,"audio_bytes":null}""", jsonOf(plain).toString())
            assertEquals("""{"voicemail":$VOICEMAIL_JSON,"audio_bytes":2048}""", jsonOf(saved).toString())
            coVerify(exactly = 1) { tools.voicemails.saveAudio(any(), any(), any()) }
        }

    @Test
    fun `get validates its arguments and reports a missing voicemail`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.voicemails.get(6L) } returns null
            val pathOnly =
                buildJsonObject {
                    put("voicemail_id", 5)
                    put("path", "vm/5.amr")
                }
            val blankPath =
                buildJsonObject {
                    put("voicemail_id", 5)
                    put("location_id", "downloads")
                    put("path", " ")
                }

            assertEquals("location_id: required", invalid(tools.failure(TelephonyToolNames.GET_VOICEMAIL, pathOnly)))
            assertEquals("path: must not be blank", invalid(tools.failure(TelephonyToolNames.GET_VOICEMAIL, blankPath)))
            val noId = tools.failure(TelephonyToolNames.GET_VOICEMAIL, buildJsonObject { })
            assertEquals("voicemail_id: required", invalid(noId))
            val missing = tools.failure(TelephonyToolNames.GET_VOICEMAIL, buildJsonObject { put("voicemail_id", 6) })
            assertEquals("voicemail_id not found", actionFailed(missing))
            coVerify(exactly = 0) { tools.voicemails.saveAudio(any(), any(), any()) }
        }

    @Test
    fun `delete needs confirm and an existing voicemail`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.voicemails.delete(5L) } returns 1
            coEvery { tools.voicemails.delete(6L) } returns 0
            fun delete(id: Int) =
                buildJsonObject {
                    put("voicemail_id", id)
                    put("confirm", true)
                }

            val result = tools.call(TelephonyToolNames.DELETE_VOICEMAIL, delete(5))

            assertEquals("""{"status":"deleted"}""", firstLineOf(result))
            val missing = tools.failure(TelephonyToolNames.DELETE_VOICEMAIL, delete(6))
            assertEquals("voicemail_id not found", actionFailed(missing))
            val unconfirmed = buildJsonObject { put("voicemail_id", 5) }
            assertEquals(
                "confirm: must be true, set ONLY after the user explicitly asked for this",
                invalid(tools.failure(TelephonyToolNames.DELETE_VOICEMAIL, unconfirmed)),
            )
            coVerify(exactly = 2) { tools.voicemails.delete(any()) }
        }

    @Test
    fun `voicemail number lists each SIM`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.voicemails.voicemailNumber(TEST_SIM.accountId) } returns
                VoicemailNumber("+15555550199", "Voicemail")

            val result = tools.call(TelephonyToolNames.VOICEMAIL_NUMBER, buildJsonObject { })

            assertEquals(McpToolUtils.UNTRUSTED_CONTENT_WARNING, firstLineOf(result))
            assertEquals(
                """{"sims":[{"account_id":3,"sim_slot":0,"number":"+15555550199","alpha_tag":"Voicemail"}]}""",
                jsonOf(result).toString(),
            )
        }
}
