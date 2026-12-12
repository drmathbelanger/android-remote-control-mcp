package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.services.audio.SpeechRequest
import com.danielealbano.androidremotecontrolmcp.services.audio.SpeechResult
import com.danielealbano.androidremotecontrolmcp.services.audio.SpeechSynthesizer
import com.danielealbano.androidremotecontrolmcp.services.audio.TtsVoice
import com.danielealbano.androidremotecontrolmcp.services.audio.TtsVoices
import com.danielealbano.androidremotecontrolmcp.testutil.PrivacyToolTestDoubles
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@DisplayName("Audio speech tools")
class AudioSpeechToolsTest {
    private lateinit var speech: SpeechSynthesizer

    @BeforeEach
    fun setUp() {
        speech = mockk()
    }

    @Nested
    @DisplayName("speak_text")
    inner class SpeakText {
        private val request = slot<SpeechRequest>()

        private fun handler(substitutor: PlaceholderSubstitutor = PrivacyToolTestDoubles.identitySubstitutor()) =
            SpeakTextHandler(speech, substitutor)

        @BeforeEach
        fun stub() {
            coEvery { speech.speak(capture(request)) } returns SpeechResult("arc-1", finished = false)
        }

        @Test
        fun `speaks with the defaults`() =
            runTest {
                val json = handler().execute(buildJsonObject { put("text", "Hello") }).audioText().audioJson()

                assertEquals("arc-1", json["utterance_id"]?.jsonPrimitive?.content)
                assertEquals("false", json["finished"]?.jsonPrimitive?.content)
                val expected =
                    SpeechRequest("Hello", null, null, rate = 1f, pitch = 1f, enqueue = false, waitUntilDone = false)
                assertEquals(expected, request.captured)
            }

        @Test
        fun `passes the language, voice, rate, pitch, queue and wait`() =
            runTest {
                val arguments =
                    buildJsonObject {
                        put("text", "Bonjour")
                        put("language", "fr-CA")
                        put("voice", "fr-ca-x-caa-local")
                        put("rate", 1.5)
                        put("pitch", 0.8)
                        put("queue", "add")
                        put("wait_until_done", true)
                    }

                handler().execute(arguments)

                val expected =
                    SpeechRequest(
                        text = "Bonjour",
                        language = "fr-CA",
                        voice = "fr-ca-x-caa-local",
                        rate = 1.5f,
                        pitch = 0.8f,
                        enqueue = true,
                        waitUntilDone = true,
                    )
                assertEquals(expected, request.captured)
            }

        @Test
        fun `resolves the placeholders of the text`() =
            runTest {
                val substitutor = mockk<PlaceholderSubstitutor>()
                every { substitutor.substitute("Call [PERSON_1]") } returns "Call Ada"

                handler(substitutor).execute(buildJsonObject { put("text", "Call [PERSON_1]") })

                assertEquals("Call Ada", request.captured.text)
            }

        @Test
        fun `refuses an empty or too long text`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> { handler().execute(buildJsonObject { put("text", " ") }) }
                assertThrows<McpToolException.InvalidParams> {
                    handler().execute(buildJsonObject { put("text", "a".repeat(4_001)) })
                }
                assertThrows<McpToolException.InvalidParams> { handler().execute(null) }
            }

        @Test
        fun `refuses a malformed language, a rate out of range and an unknown queue`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    handler().execute(
                        buildJsonObject {
                            put("text", "Hi")
                            put("language", "en_US;")
                        },
                    )
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler().execute(
                        buildJsonObject {
                            put("text", "Hi")
                            put("rate", 5)
                        },
                    )
                }
                assertThrows<McpToolException.InvalidParams> {
                    handler().execute(
                        buildJsonObject {
                            put("text", "Hi")
                            put("queue", "later")
                        },
                    )
                }
            }

        @Test
        fun `passes on an engine that is not ready`() =
            runTest {
                coEvery { speech.speak(any()) } throws McpToolException.ActionFailed("No text-to-speech engine")

                assertThrows<McpToolException.ActionFailed> { handler().execute(buildJsonObject { put("text", "Hi") }) }
            }
    }

    @Test
    fun `stop_speaking says whether something was being spoken`() =
        runTest {
            every { speech.stop() } returnsMany listOf(true, false)

            assertEquals("Speech stopped", StopSpeakingHandler(speech).execute(null).audioText())
            assertEquals("Nothing was being spoken", StopSpeakingHandler(speech).execute(null).audioText())
        }

    @Nested
    @DisplayName("list_tts_voices")
    inner class ListTtsVoices {
        private val voices =
            TtsVoices(
                engine = "com.example.tts",
                defaultVoice = "en-us-1",
                voices =
                    listOf(
                        TtsVoice("en-us-1", "en-US", 400, 200, networkRequired = false, installed = true),
                        TtsVoice("fr-ca-1", "fr-CA", 300, 300, networkRequired = true, installed = false),
                        TtsVoice("fr-fr-1", "fr-FR", 300, 300, networkRequired = false, installed = true),
                    ),
            )

        @Test
        fun `lists every voice as untrusted JSON`() =
            runTest {
                coEvery { speech.voices() } returns voices

                val text = ListTtsVoicesHandler(speech).execute(null).audioText()

                assertTrue(text.startsWith(McpToolUtils.UNTRUSTED_CONTENT_WARNING))
                val json = text.audioJson()
                assertEquals("com.example.tts", json["engine"]?.jsonPrimitive?.content)
                assertEquals(3, json["total"]?.jsonPrimitive?.int)
                val voice = json["voices"]!!.jsonArray[0].jsonObject
                assertEquals("en-us-1", voice["name"]?.jsonPrimitive?.content)
            }

        @Test
        fun `filters by language and limits`() =
            runTest {
                coEvery { speech.voices() } returns voices
                val arguments =
                    buildJsonObject {
                        put("language", "FR")
                        put("limit", 1)
                    }

                val json = ListTtsVoicesHandler(speech).execute(arguments).audioText().audioJson()

                assertEquals(2, json["total"]?.jsonPrimitive?.int)
                assertEquals(1, json["voices"]!!.jsonArray.size)
                val voice = json["voices"]!!.jsonArray[0].jsonObject
                assertEquals("fr-ca-1", voice["name"]?.jsonPrimitive?.content)
            }

        @Test
        fun `matches a language by whole subtags only`() =
            runTest {
                coEvery { speech.voices() } returns
                    voices.copy(voices = voices.voices + TtsVoice("fil-ph-1", "fil-PH", 300, 300, false, true))

                val json = ListTtsVoicesHandler(speech).execute(buildJsonObject { put("language", "fi") }).audioText()

                assertEquals(0, json.audioJson()["total"]?.jsonPrimitive?.int)
            }

        @Test
        fun `refuses a limit out of range`() =
            runTest {
                assertThrows<McpToolException.InvalidParams> {
                    ListTtsVoicesHandler(speech).execute(buildJsonObject { put("limit", 0) })
                }
            }
    }
}
