package com.danielealbano.androidremotecontrolmcp.mcp.tools

import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.danielealbano.androidremotecontrolmcp.services.telephony.InCallAudioController
import com.danielealbano.androidremotecontrolmcp.services.telephony.InCallAudioState
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** DTMF digits: `0`-`9`, `*`, `#`, and `,` for a 2 s pause, 1 to 32 characters. */
private val DTMF_DIGITS = Regex("^[0-9*#,]{1,32}$")

private const val OTHER = "other"

private val CALL_MODES = setOf(AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)

private val MODE_NAMES =
    mapOf(
        AudioManager.MODE_NORMAL to "normal",
        AudioManager.MODE_RINGTONE to "ringtone",
        AudioManager.MODE_IN_CALL to "in_call",
        AudioManager.MODE_IN_COMMUNICATION to "in_communication",
        AudioManager.MODE_CALL_SCREENING to "call_screening",
        AudioManager.MODE_CALL_REDIRECT to "call_redirect",
        AudioManager.MODE_COMMUNICATION_REDIRECT to "communication_redirect",
    )

private val DEVICE_NAMES =
    mapOf(
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE to "earpiece",
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "speaker",
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE to "speaker_safe",
        AudioDeviceInfo.TYPE_WIRED_HEADSET to "wired_headset",
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES to "wired_headphones",
        AudioDeviceInfo.TYPE_USB_HEADSET to "usb_headset",
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO to "bluetooth",
        AudioDeviceInfo.TYPE_BLE_HEADSET to "bluetooth_le",
        AudioDeviceInfo.TYPE_BLE_SPEAKER to "bluetooth_le_speaker",
        AudioDeviceInfo.TYPE_HEARING_AID to "hearing_aid",
    )

/** `get_call_audio_state`, `set_call_speakerphone`, `set_call_muted` and `send_dtmf`; server-made results. */
internal fun inCallAudioTools(context: TelephonyToolContext): List<CallTool> =
    listOf(audioStateTool(context), speakerTool(context), mutedTool(context), dtmfTool(context))

private fun audioStateTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.AUDIO_STATE, AUDIO_STATE_DESCRIPTION, noArgumentsSchema) {
        context.calls.strict(it)
        McpToolUtils.textResult(audioJson(context.audio.state()).toString())
    }

private fun speakerTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.SPEAKERPHONE, SPEAKER_DESCRIPTION, switchSchema("on", "true: speaker; false: off")) {
        val reader = ContactArgumentReader(context.calls.strict(it))
        context.calls.requireConfirm(reader)
        val on = reader.optionalBoolean("on") ?: ContactArgumentReader.invalid("on", "required")
        McpToolUtils.textResult(audioJson(context.audio.setSpeaker(on)).toString())
    }

private fun mutedTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.MUTED, MUTED_DESCRIPTION, switchSchema("muted", "true: mute; false: unmute")) {
        val reader = ContactArgumentReader(context.calls.strict(it))
        context.calls.requireConfirm(reader)
        val muted = reader.optionalBoolean("muted") ?: ContactArgumentReader.invalid("muted", "required")
        McpToolUtils.textResult(audioJson(context.audio.setMuted(muted)).toString())
    }

private fun dtmfTool(context: TelephonyToolContext) =
    CallTool(TelephonyToolNames.SEND_DTMF, dtmfDescription(context.prefix), dtmfSchema) { arguments ->
        context.calls.keyed(TelephonyToolNames.SEND_DTMF, arguments) { values, markStarted ->
            val reader = ContactArgumentReader(values)
            context.calls.requireConfirm(reader)
            val digits = reader.requireString("digits")
            if (!DTMF_DIGITS.matches(digits)) ContactArgumentReader.invalid("digits", DTMF_RULE)
            val companion = context.deps.callCompanion
            val audio = context.deps.inCallAudio
            val inCall = companion.isConnected() || audio.snapshot().mode in CALL_MODES
            if (!inCall) telephonyFail(InCallAudioController.NO_CALL_MESSAGE)
            if (!companion.isConnected()) telephonyRefuse(dtmfDeniedMessage(companion.grantCommand, context.prefix))
            if (!markStarted()) telephonyNotStarted("The DTMF tones were cancelled before they were sent")
            if (!companion.sendDtmf(digits)) telephonyFail(NO_ACTIVE_CALL_MESSAGE)
            McpToolUtils.textResult(buildJsonObject { put("status", "sent") }.toString())
        }
    }

private fun audioJson(state: InCallAudioState): JsonObject {
    val snapshot = state.snapshot
    return buildJsonObject {
        put("mode", MODE_NAMES[snapshot.mode] ?: OTHER)
        put("in_call", snapshot.mode in CALL_MODES)
        put("speakerphone", InCallAudioController.isSpeaker(snapshot))
        put("communication_device", snapshot.communicationDevice?.let { DEVICE_NAMES[it] ?: OTHER })
        putJsonArray("available_devices") {
            snapshot.availableDevices
                .map { DEVICE_NAMES[it] ?: OTHER }
                .distinct()
                .forEach { add(it) }
        }
        put("microphone_muted", snapshot.microphoneMuted)
        put("companion_connected", state.companionConnected)
    }
}

private const val DTMF_RULE = "expected 1 to 32 of 0-9, *, # and , (a 2 s pause)"

private const val NO_ACTIVE_CALL_MESSAGE =
    "No active call: DTMF tones go to the call in progress, not to a ringing or held call"

private fun dtmfDeniedMessage(
    grantCommand: String,
    prefix: String,
): String =
    "Sending DTMF tones needs Android to bind this app as a call companion, which it does, from the next call on, " +
        "only for an app allowed to manage ongoing calls: $grantCommand. If that is already allowed, the call was " +
        "started before it was, or it is a VoIP call, which Telecom does not share. Android offers no other public " +
        "way for an app that is not the phone app. To dial digits once a call connects, use " +
        "${prefix}${CallToolNames.PLACE} with ',' pauses in the number (for example '+15555550100,,1')."

private const val AUDIO_STATE_DESCRIPTION =
    "Returns the call audio: mode (in_call for a SIM call, in_communication for a VoIP call, normal, ringtone...), " +
        "in_call, speakerphone, communication_device and available_devices (earpiece, speaker, wired_headset, " +
        "bluetooth...), microphone_muted, and companion_connected (whether Android bound this app as a call " +
        "companion, which lets it route, mute and send DTMF through Telecom)."

private const val SPEAKER_DESCRIPTION =
    "Turns the speakerphone of the call in progress on or off, then reads back what Android applied: the result is " +
        "the call audio state, and a change Android did not apply is an error (during a SIM call only the phone app, " +
        "or this app once bound as a call companion, can change the route). $CALL_CONFIRM_SENTENCE"

private const val MUTED_DESCRIPTION =
    "Mutes or unmutes the microphone of the call in progress, then reads back what Android applied: the result is " +
        "the call audio state, and a change Android did not apply is an error. $CALL_CONFIRM_SENTENCE"

private fun dtmfDescription(prefix: String): String =
    "Sends DTMF tones (voice menus) on the active call: 'digits' 0-9, * and #, ',' for a 2 s pause, up to 32. " +
        "Needs this app bound as a call companion (see companion_connected in " +
        "${prefix}${TelephonyToolNames.AUDIO_STATE}); otherwise refused with how to allow it. Returns status: sent. " +
        "$CALL_CONFIRM_SENTENCE $CONTACT_KEY_SENTENCE"

private val noArgumentsSchema = ToolSchema(properties = buildJsonObject { }, required = emptyList())

private fun switchSchema(
    name: String,
    description: String,
): ToolSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                telephonyProperty(name, "boolean", description)
                telephonyConfirm(CALL_CONFIRM_SENTENCE)
            },
        required = listOf(name, "confirm"),
    )

private val dtmfSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                telephonyProperty("digits", "string", "The tones: 0-9, *, #, and , for a 2 s pause (1 to 32)")
                telephonyKey()
                telephonyConfirm(CALL_CONFIRM_SENTENCE)
            },
        required = listOf("digits", "idempotency_key", "confirm"),
    )
