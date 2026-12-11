package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.privacy.PlaceholderSubstitutor
import com.danielealbano.androidremotecontrolmcp.services.audio.SpeechRequest
import com.danielealbano.androidremotecontrolmcp.services.audio.SpeechSynthesizer
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject

private val LANGUAGE_TAG = Regex("^[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8})*$")

// ─────────────────────────────────────────────────────────────────────────────
// speak_text
// ─────────────────────────────────────────────────────────────────────────────

/** `speak_text`: speaks a text aloud with the text-to-speech engine. */
class SpeakTextHandler
    @Inject
    constructor(
        private val speech: SpeechSynthesizer,
        private val substitutor: PlaceholderSubstitutor,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val text = substitutor.substitute(McpToolUtils.requireString(arguments, "text"))
            if (text.isBlank() || text.length > MAX_TEXT_LENGTH) {
                throw McpToolException.InvalidParams("Parameter 'text' must hold 1 to $MAX_TEXT_LENGTH characters")
            }
            val language = McpToolUtils.optionalString(arguments, "language", "").ifEmpty { null }
            if (language != null && !LANGUAGE_TAG.matches(language)) {
                throw McpToolException.InvalidParams("Parameter 'language' must be a BCP 47 tag such as 'en-US'")
            }
            val rate = McpToolUtils.optionalFloat(arguments, "rate", 1f)
            val pitch = McpToolUtils.optionalFloat(arguments, "pitch", 1f)
            AudioArguments.requireInRange(rate, "rate", SPEED_RANGE)
            AudioArguments.requireInRange(pitch, "pitch", SPEED_RANGE)
            val queue = AudioArguments.optionalChoice(arguments, "queue", QUEUES) { key -> key.takeIf { it in QUEUES } }
            val request =
                SpeechRequest(
                    text = text,
                    language = language,
                    voice = McpToolUtils.optionalString(arguments, "voice", "").ifEmpty { null },
                    rate = rate,
                    pitch = pitch,
                    enqueue = queue == ADD,
                    waitUntilDone = McpToolUtils.optionalBoolean(arguments, "wait_until_done", false),
                )
            val result = speech.speak(request)
            val json =
                buildJsonObject {
                    put("utterance_id", result.utteranceId)
                    put("finished", result.finished)
                }
            return McpToolUtils.textResult(json.toString())
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Speaks a text aloud with the phone's text-to-speech engine. Returns when speech starts, or when " +
                    "it ends with wait_until_done (at most 120 s).",
                ToolSchema(
                    properties =
                        buildJsonObject {
                            audioProperty("text", "string", "Text to speak (1-$MAX_TEXT_LENGTH characters)")
                            audioProperty("language", "string", "BCP 47 language tag, e.g. 'fr-CA'. Default: engine's")
                            audioProperty("voice", "string", "Voice name from list_tts_voices")
                            audioProperty("rate", "number", "Speech rate 0.1-4.0, 1 is normal. Default: 1")
                            audioProperty("pitch", "number", "Pitch 0.1-4.0, 1 is normal. Default: 1")
                            audioChoiceProperty("queue", "flush replaces current speech, add follows it", QUEUES)
                            audioProperty("wait_until_done", "boolean", "Return when speech ends. Default: false")
                        },
                    required = listOf("text"),
                ),
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "speak_text"

            /** Android's limit, `TextToSpeech.getMaxSpeechInputLength()`. */
            private const val MAX_TEXT_LENGTH = 4_000
            private const val ADD = "add"
            private val QUEUES = listOf("flush", ADD)
            private val SPEED_RANGE = 0.1f..4f
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// stop_speaking
// ─────────────────────────────────────────────────────────────────────────────

/** `stop_speaking`: stops the speech and drops the queued texts. */
class StopSpeakingHandler
    @Inject
    constructor(
        private val speech: SpeechSynthesizer,
    ) {
        @Suppress("UnusedParameter")
        suspend fun execute(arguments: JsonObject?): CallToolResult =
            McpToolUtils.textResult(if (speech.stop()) "Speech stopped" else "Nothing was being spoken")

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Stops what speak_text is saying and drops the queued texts.",
                AUDIO_NO_ARGUMENTS_SCHEMA,
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "stop_speaking"
        }
    }

// ─────────────────────────────────────────────────────────────────────────────
// list_tts_voices
// ─────────────────────────────────────────────────────────────────────────────

/** `list_tts_voices`: the voices of the text-to-speech engine, filtered by language. */
class ListTtsVoicesHandler
    @Inject
    constructor(
        private val speech: SpeechSynthesizer,
    ) {
        suspend fun execute(arguments: JsonObject?): CallToolResult {
            val language = McpToolUtils.optionalString(arguments, "language", "")
            val limit = McpToolUtils.optionalLong(arguments, "limit", DEFAULT_LIMIT)
            AudioArguments.requireInRange(limit, "limit", 1L..MAX_LIMIT)
            val all = speech.voices()
            val matching =
                all.voices.filter {
                    language.isEmpty() ||
                        it.locale.equals(language, ignoreCase = true) ||
                        it.locale.startsWith("$language-", ignoreCase = true)
                }
            val json = AudioToolJson.voices(all.engine, all.defaultVoice, matching.take(limit.toInt()), matching.size)
            return McpToolUtils.untrustedTextResult(json.toString())
        }

        fun register(
            registrar: LoggedToolRegistrar,
            toolNamePrefix: String,
        ) {
            registrar.addAudioTool(
                TOOL_NAME,
                toolNamePrefix,
                "Lists the text-to-speech engine's voices (name, locale, quality and latency 100-500, network " +
                    "required, installed), the engine and its default voice.",
                ToolSchema(
                    properties =
                        buildJsonObject {
                            audioProperty("language", "string", "Locale prefix filter, e.g. 'fr' or 'fr-CA'")
                            audioProperty("limit", "integer", "Max voices (1-$MAX_LIMIT). Default: $DEFAULT_LIMIT")
                        },
                    required = listOf(),
                ),
            ) { execute(it) }
        }

        companion object {
            const val TOOL_NAME = "list_tts_voices"
            private const val DEFAULT_LIMIT = 100L
            private const val MAX_LIMIT = 1_000L
        }
    }
