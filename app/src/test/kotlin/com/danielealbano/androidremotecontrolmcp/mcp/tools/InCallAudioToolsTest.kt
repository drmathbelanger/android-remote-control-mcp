package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.telephony.CallAudioSnapshot
import com.danielealbano.androidremotecontrolmcp.services.telephony.InCallAudioController
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

private val DEVICES = listOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
private val IN_CALL =
    CallAudioSnapshot(AudioManager.MODE_IN_CALL, false, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, DEVICES)
private val ON_SPEAKER = IN_CALL.copy(communicationDevice = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
private val MUTED = IN_CALL.copy(microphoneMuted = true)
private val IDLE = CallAudioSnapshot(AudioManager.MODE_NORMAL, false, null, DEVICES)

@DisplayName("In-call audio tools")
class InCallAudioToolsTest {
    private fun switch(
        name: String,
        value: Boolean,
    ): JsonObject =
        buildJsonObject {
            put(name, value)
            put("confirm", true)
        }

    private fun dtmf(
        digits: String,
        key: String = digits,
    ): JsonObject =
        buildJsonObject {
            put("digits", digits)
            put("idempotency_key", key)
            put("confirm", true)
        }

    private fun failed(error: Throwable?) = assertInstanceOf(McpToolException.ActionFailed::class.java, error).message

    private fun invalid(error: Throwable?) = assertInstanceOf(McpToolException.InvalidParams::class.java, error).message

    @Test
    fun `state names the mode and the devices`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.audio.snapshot() } returns IN_CALL

            val result = tools.call(TelephonyToolNames.AUDIO_STATE, buildJsonObject { })

            assertEquals(
                """{"mode":"in_call","in_call":true,"speakerphone":false,"communication_device":"earpiece",""" +
                    """"available_devices":["earpiece","speaker"],"microphone_muted":false,""" +
                    """"companion_connected":false}""",
                firstLineOf(result),
            )

            coEvery { tools.audio.snapshot() } returns CallAudioSnapshot(99, true, null, listOf(999, 998))
            val unknown = tools.call(TelephonyToolNames.AUDIO_STATE, buildJsonObject { })
            assertEquals(
                """{"mode":"other","in_call":false,"speakerphone":false,"communication_device":null,""" +
                    """"available_devices":["other"],"microphone_muted":true,"companion_connected":false}""",
                firstLineOf(unknown),
            )
        }

    @Test
    fun `speaker through AudioManager reports what Android applied`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.audio.snapshot() } returnsMany listOf(IN_CALL, IN_CALL, ON_SPEAKER)
            coEvery { tools.audio.requestSpeaker(true) } returns true

            val result = tools.call(TelephonyToolNames.SPEAKERPHONE, switch("on", true))

            assertTrue(firstLineOf(result).contains(""""speakerphone":true"""))
            coVerify(exactly = 0) { tools.audio.requestSpeaker(false) }
        }

    @Test
    fun `speaker not applied is an error and the request is withdrawn`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.audio.snapshot() } returns IN_CALL
            coEvery { tools.audio.requestSpeaker(any()) } returns true

            val error = tools.failure(TelephonyToolNames.SPEAKERPHONE, switch("on", true))

            assertEquals(
                "Android did not move the call to the speaker. During a SIM call Android usually lets only the phone " +
                    "app change the route of the call. Let Telecom bind this app's call companion service, which " +
                    "applies to the next call: $GRANT_COMMAND",
                failed(error),
            )
            coVerify { tools.audio.requestSpeaker(false) }
        }

    @Test
    fun `speaker refused by AudioManager is an error`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.audio.snapshot() } returns IN_CALL
            coEvery { tools.audio.requestSpeaker(true) } returns false
            coEvery { tools.audio.requestSpeaker(false) } returns true

            val error = tools.failure(TelephonyToolNames.SPEAKERPHONE, switch("on", true))

            assertTrue(failed(error)!!.startsWith("Android did not move the call to the speaker"))
        }

    @Test
    fun `speaker goes through the call companion when bound`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            every { tools.companion.isConnected() } returns true
            every { tools.companion.setSpeaker(false) } returns true
            coEvery { tools.audio.snapshot() } returnsMany listOf(ON_SPEAKER, ON_SPEAKER, IN_CALL)

            val result = tools.call(TelephonyToolNames.SPEAKERPHONE, switch("on", false))

            assertTrue(firstLineOf(result).contains(""""companion_connected":true"""))
            verify { tools.companion.setSpeaker(false) }
            coVerify(exactly = 0) { tools.audio.requestSpeaker(any()) }
        }

    @Test
    fun `speaker and mute need a call`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.audio.snapshot() } returns IDLE

            val calls =
                listOf(
                    switch("on", true) to TelephonyToolNames.SPEAKERPHONE,
                    switch("muted", true) to TelephonyToolNames.MUTED,
                )
            calls.forEach { (arguments, name) ->
                assertEquals(InCallAudioController.NO_CALL_MESSAGE, failed(tools.failure(name, arguments)))
            }
            coVerify(exactly = 0) { tools.audio.requestSpeaker(any()) }
            coVerify(exactly = 0) { tools.audio.setMicrophoneMute(any()) }
        }

    @Test
    fun `speaker and mute validate their arguments`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            listOf(
                Triple(TelephonyToolNames.SPEAKERPHONE, buildJsonObject { put("on", true) }, CONFIRM_RULE),
                Triple(TelephonyToolNames.SPEAKERPHONE, buildJsonObject { put("confirm", true) }, "on: required"),
                Triple(
                    TelephonyToolNames.SPEAKERPHONE,
                    buildJsonObject {
                        put("on", "yes")
                        put("confirm", true)
                    },
                    "on: expected a boolean",
                ),
                Triple(TelephonyToolNames.MUTED, buildJsonObject { put("muted", true) }, CONFIRM_RULE),
                Triple(TelephonyToolNames.MUTED, buildJsonObject { put("confirm", true) }, "muted: required"),
            ).forEach { (name, arguments, message) ->
                assertEquals(message, invalid(tools.failure(name, arguments)))
            }
        }

    @Test
    fun `mute through AudioManager reports what Android applied`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.audio.snapshot() } returnsMany listOf(IN_CALL, MUTED)
            coEvery { tools.audio.setMicrophoneMute(true) } just Runs

            val result = tools.call(TelephonyToolNames.MUTED, switch("muted", true))

            assertTrue(firstLineOf(result).contains(""""microphone_muted":true"""))
            coVerify { tools.audio.setMicrophoneMute(true) }
        }

    @Test
    fun `mute not applied is an error`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.audio.snapshot() } returns IN_CALL
            coEvery { tools.audio.setMicrophoneMute(true) } just Runs

            val error = tools.failure(TelephonyToolNames.MUTED, switch("muted", true))

            assertEquals(
                "Android did not mute the microphone of the call. Let Telecom bind this app's call companion " +
                    "service, which applies to the next call: $GRANT_COMMAND",
                failed(error),
            )
        }

    @Test
    fun `mute goes through the call companion when bound`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            every { tools.companion.isConnected() } returns true
            every { tools.companion.setMuted(true) } returns true
            coEvery { tools.audio.snapshot() } returnsMany listOf(IN_CALL, MUTED)

            tools.call(TelephonyToolNames.MUTED, switch("muted", true))

            coVerify(exactly = 0) { tools.audio.setMicrophoneMute(any()) }
        }

    @Test
    fun `dtmf without a call says so`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.audio.snapshot() } returns IDLE

            val error = tools.failure(TelephonyToolNames.SEND_DTMF, dtmf("1"))

            assertEquals(InCallAudioController.NO_CALL_MESSAGE, failed(error))
            coVerify(exactly = 0) { tools.companion.sendDtmf(any()) }
        }

    @Test
    fun `dtmf without the call companion says how to allow it`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            coEvery { tools.audio.snapshot() } returns IN_CALL

            val error = tools.failure(TelephonyToolNames.SEND_DTMF, dtmf("1"))

            val message = assertInstanceOf(McpToolException.PermissionDenied::class.java, error).message!!
            assertTrue(message.contains(GRANT_COMMAND))
            assertTrue(message.contains("android_place_call"))
            coVerify(exactly = 0) { tools.companion.sendDtmf(any()) }
        }

    @Test
    fun `dtmf plays the digits once per key`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            every { tools.companion.isConnected() } returns true
            coEvery { tools.companion.sendDtmf("12,#") } returns true

            val first = tools.call(TelephonyToolNames.SEND_DTMF, dtmf("12,#"))
            val retry = tools.call(TelephonyToolNames.SEND_DTMF, dtmf("12,#"))

            assertEquals("""{"status":"sent"}""", firstLineOf(first))
            assertEquals(firstLineOf(first), firstLineOf(retry))
            coVerify(exactly = 1) { tools.companion.sendDtmf("12,#") }
        }

    @Test
    fun `dtmf needs an active call`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            every { tools.companion.isConnected() } returns true
            coEvery { tools.companion.sendDtmf(any()) } returns false

            val error = tools.failure(TelephonyToolNames.SEND_DTMF, dtmf("5"))

            assertEquals(
                "No active call: DTMF tones go to the call in progress, not to a ringing or held call",
                failed(error),
            )
        }

    @Test
    fun `dtmf validates the digits and confirm`() =
        runTest {
            val tools = TelephonyToolFixture(this)
            val rule = "digits: expected 1 to 32 of 0-9, *, # and , (a 2 s pause)"
            listOf("", "12a", "1".repeat(33), "+1").forEach { digits ->
                assertEquals(rule, invalid(tools.failure(TelephonyToolNames.SEND_DTMF, dtmf(digits, "k$digits"))))
            }
            val unconfirmed = JsonObject(dtmf("1").filterKeys { it != "confirm" })
            assertEquals(CONFIRM_RULE, invalid(tools.failure(TelephonyToolNames.SEND_DTMF, unconfirmed)))
        }

    private companion object {
        const val CONFIRM_RULE = "confirm: must be true, set ONLY after the user explicitly asked for this"
    }
}
