package com.danielealbano.androidremotecontrolmcp.mcp.tools

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Advanced calls tools")
class TelephonyToolsTest {
    @Test
    fun `every tool of the family is offered once`() =
        runTest {
            val tools = TelephonyToolFixture(this)

            assertEquals(
                listOf(
                    "add_call_log_entry",
                    "delete_call_log_entries",
                    "send_ussd",
                    "get_call_audio_state",
                    "set_call_speakerphone",
                    "set_call_muted",
                    "send_dtmf",
                    "list_blocked_numbers",
                    "block_number",
                    "unblock_number",
                    "list_voicemails",
                    "get_voicemail",
                    "delete_voicemail",
                    "get_voicemail_number",
                ),
                tools.names,
            )
        }
}
