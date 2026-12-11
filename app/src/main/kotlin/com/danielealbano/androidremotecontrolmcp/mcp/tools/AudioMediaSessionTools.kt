package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyToolGate
import com.danielealbano.androidremotecontrolmcp.services.audio.MediaCommand
import com.danielealbano.androidremotecontrolmcp.services.audio.MediaSessions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import javax.inject.Inject

// ─────────────────────────────────────────────────────────────────────────────
// list_media_sessions
// ─────────────────────────────────────────────────────────────────────────────

/** `list_media_sessions`: the active players and what they play, with Privacy Mode applied to the titles. */
class ListMediaSessionsHandler
    @Inject
    constructor(
        private val mediaSessions: MediaSessions,
        private val privacyToolGate: PrivacyToolGate,
    ) {
        @Suppress("UnusedParameter")
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val sessions = mediaSessions.list()
            val texts =
                privacyToolGate.texts(
                    sessions.flatMap { session ->
                        listOf(
                            session.title to "media_title",
                            session.artist to "media_artist",
                            session.album to "media_album",
                            session.appLabel to "media_app",
                        )
                    },
                )
            return McpToolUtils.untrustedTextResult(AudioToolJson.mediaSessions(sessions, texts).toString())
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Lists the active media players, highest priority first: app, state, title, artist, album, " +
                    "duration, position and supported actions. Needs notification access.",
                AUDIO_NO_ARGUMENTS_SCHEMA,
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "list_media_sessions"
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// media_control
// ─────────────────────────────────────────────────────────────────────────────

/** `media_control`: a transport command to a media player, or a media key event when no session is reachable. */
class MediaControlHandler
    @Inject
    constructor(
        private val mediaSessions: MediaSessions,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val command = AudioArguments.requireChoice(arguments, "action", ACTIONS, MediaCommand.Companion::fromKey)
            val packageName = McpToolUtils.optionalString(arguments, "package_name", "").ifEmpty { null }
            if (packageName != null && !PACKAGE_NAME.matches(packageName)) {
                throw McpToolException.InvalidParams("Parameter 'package_name' is not a valid package name")
            }
            val position = AudioArguments.optionalLong(arguments, "position_ms")
            if ((command == MediaCommand.SEEK_TO) != (position != null)) {
                throw McpToolException.InvalidParams("Parameter 'position_ms' is required by seek_to, and only by it")
            }
            position?.let { AudioArguments.requireInRange(it, "position_ms", 0L..Long.MAX_VALUE) }
            val outcome = mediaSessions.control(command, packageName, position)
            val text =
                if (outcome.viaSession) {
                    "Sent ${command.key} to the media session of ${outcome.packageName}"
                } else {
                    "Sent ${command.key} as a media key event: no media session was reachable"
                }
            return McpToolUtils.untrustedTextResult(text)
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Controls a media player: play, pause, play_pause, next, previous, stop, fast_forward, rewind or " +
                    "seek_to. Targets package_name, else the player playing, else the first session; without a " +
                    "reachable session sends a media key (not for seek_to).",
                ToolSchema(
                    properties =
                        buildJsonObject {
                            audioChoiceProperty("action", "Transport command", ACTIONS)
                            audioProperty("package_name", "string", "App of the player (from list_media_sessions)")
                            audioProperty("position_ms", "integer", "Position for seek_to, in milliseconds")
                        },
                    required = listOf("action"),
                ),
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "media_control"
            private val ACTIONS = MediaCommand.entries.map { it.key }
            private val PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
        }
    }
