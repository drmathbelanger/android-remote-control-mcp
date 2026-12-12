package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.mcp.InFlightToolCalls
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioSessions
import com.danielealbano.androidremotecontrolmcp.services.mcp.AudioToolDeps
import com.danielealbano.androidremotecontrolmcp.services.mcp.PrivacyToolDeps
import com.danielealbano.androidremotecontrolmcp.testutil.PrivacyToolTestDoubles
import com.danielealbano.androidremotecontrolmcp.testutil.RecordingServerLogRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.modelcontextprotocol.kotlin.sdk.server.Server
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("registerAudioTools")
class AudioToolsRegistrationTest {
    private val server = mockk<Server>(relaxed = true)
    private val names = mutableListOf<String>()
    private val sessions = mockk<AudioSessions>(relaxed = true)

    private fun register(perms: ToolPermissionsConfig) {
        every {
            server.addTool(name = capture(names), description = any(), inputSchema = any(), handler = any())
        } returns Unit
        registerAudioTools(
            LoggedToolRegistrar(server, RecordingServerLogRepository(), inFlightToolCalls = InFlightToolCalls()),
            AudioToolDeps(mockk(relaxed = true), mockk(relaxed = true), sessions),
            PrivacyToolDeps(
                PrivacyToolTestDoubles.passthroughGate(),
                PrivacyToolTestDoubles.identitySubstitutor(),
                PrivacyToolTestDoubles.screenshotRedactor(),
            ),
            "android_",
            perms,
        )
    }

    @Test
    fun `registers the 19 audio tools with the prefix, and watches the server to release them`() {
        register(ToolPermissionsConfig())

        assertEquals(AUDIO_TOOL_NAMES.map { "android_$it" }, names)
        assertEquals(19, names.size)
        verify { sessions.watchServer(any()) }
    }

    @Test
    fun `skips the tools turned off in Settings`() {
        register(ToolPermissionsConfig(disabledTools = setOf("start_audio_recording", "speak_text")))

        assertEquals(17, names.size)
        assertEquals(false, "android_start_audio_recording" in names)
        assertEquals(false, "android_speak_text" in names)
    }
}
