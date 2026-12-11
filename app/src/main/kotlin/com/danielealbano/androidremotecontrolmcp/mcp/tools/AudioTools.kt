package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.services.mcp.AudioToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.McpServerService
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps

/** One audio tool: its un-prefixed name, and how to register it. */
private typealias AudioToolEntry = Pair<String, (LoggedToolRegistrar, String) -> Unit>

/** Every audio tool, by name, with the handler that registers it. */
private fun audioToolEntries(
    deps: AudioToolDeps,
    privacy: PrivacyToolDeps,
): List<AudioToolEntry> {
    val audio = deps.audioController
    val sessions = deps.sessions
    return listOf(
        GetAudioStateHandler.TOOL_NAME to GetAudioStateHandler(audio, privacy.privacyToolGate)::register,
        SetVolumeHandler.TOOL_NAME to SetVolumeHandler(audio)::register,
        AdjustVolumeHandler.TOOL_NAME to AdjustVolumeHandler(audio)::register,
        SetRingerModeHandler.TOOL_NAME to SetRingerModeHandler(audio)::register,
        GetDoNotDisturbHandler.TOOL_NAME to GetDoNotDisturbHandler(audio)::register,
        SetDoNotDisturbHandler.TOOL_NAME to SetDoNotDisturbHandler(audio)::register,
        ListMediaSessionsHandler.TOOL_NAME to
            ListMediaSessionsHandler(deps.mediaSessions, privacy.privacyToolGate)::register,
        MediaControlHandler.TOOL_NAME to MediaControlHandler(deps.mediaSessions)::register,
        PlayAudioHandler.TOOL_NAME to PlayAudioHandler(sessions.player)::register,
        StopAudioHandler.TOOL_NAME to StopAudioHandler(sessions.player)::register,
        GetAudioPlaybackStateHandler.TOOL_NAME to GetAudioPlaybackStateHandler(sessions.player)::register,
        SpeakTextHandler.TOOL_NAME to SpeakTextHandler(sessions.speech, privacy.placeholderSubstitutor)::register,
        StopSpeakingHandler.TOOL_NAME to StopSpeakingHandler(sessions.speech)::register,
        ListTtsVoicesHandler.TOOL_NAME to ListTtsVoicesHandler(sessions.speech)::register,
        StartAudioRecordingHandler.TOOL_NAME to StartAudioRecordingHandler(sessions.recorder)::register,
        StopAudioRecordingHandler.TOOL_NAME to StopAudioRecordingHandler(sessions.recorder)::register,
        GetAudioRecordingStateHandler.TOOL_NAME to GetAudioRecordingStateHandler(sessions.recorder)::register,
        VibrateHandler.TOOL_NAME to VibrateHandler(sessions.vibration)::register,
        CancelVibrationHandler.TOOL_NAME to CancelVibrationHandler(sessions.vibration)::register,
    )
}

/** The un-prefixed names of every audio tool, in the order Settings, MCP Tools lists them. */
internal val AUDIO_TOOL_NAMES: List<String> =
    listOf(
        GetAudioStateHandler.TOOL_NAME,
        SetVolumeHandler.TOOL_NAME,
        AdjustVolumeHandler.TOOL_NAME,
        SetRingerModeHandler.TOOL_NAME,
        GetDoNotDisturbHandler.TOOL_NAME,
        SetDoNotDisturbHandler.TOOL_NAME,
        ListMediaSessionsHandler.TOOL_NAME,
        MediaControlHandler.TOOL_NAME,
        PlayAudioHandler.TOOL_NAME,
        StopAudioHandler.TOOL_NAME,
        GetAudioPlaybackStateHandler.TOOL_NAME,
        SpeakTextHandler.TOOL_NAME,
        StopSpeakingHandler.TOOL_NAME,
        ListTtsVoicesHandler.TOOL_NAME,
        StartAudioRecordingHandler.TOOL_NAME,
        StopAudioRecordingHandler.TOOL_NAME,
        GetAudioRecordingStateHandler.TOOL_NAME,
        VibrateHandler.TOOL_NAME,
        CancelVibrationHandler.TOOL_NAME,
    )

/**
 * Registers every enabled audio tool, and has what they keep running (sound, speech, recording, vibration) released
 * when the server stops. Called by McpToolRegistration at each server start.
 */
fun registerAudioTools(
    registrar: LoggedToolRegistrar,
    deps: AudioToolDeps,
    privacy: PrivacyToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    deps.sessions.watchServer(McpServerService.serverStatus)
    audioToolEntries(deps, privacy)
        .filter { (name, _) -> perms.isToolEnabled(name) }
        .forEach { (_, register) -> register(registrar, toolNamePrefix) }
}
