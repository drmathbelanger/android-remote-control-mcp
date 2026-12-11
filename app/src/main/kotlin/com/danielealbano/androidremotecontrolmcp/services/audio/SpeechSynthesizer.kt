package com.danielealbano.androidremotecontrolmcp.services.audio

/**
 * A `speak_text` request. [language] is a BCP 47 tag and [voice] a voice name from [SpeechSynthesizer.voices]; with
 * neither, the engine's default voice speaks. [enqueue] adds the text after the speech in progress instead of
 * replacing it.
 */
data class SpeechRequest(
    val text: String,
    val language: String?,
    val voice: String?,
    val rate: Float,
    val pitch: Float,
    val enqueue: Boolean,
    val waitUntilDone: Boolean,
)

/** The utterance started; [finished] is true only when the caller waited and the engine finished speaking it. */
data class SpeechResult(
    val utteranceId: String,
    val finished: Boolean,
)

/** One voice of the text-to-speech engine (names and locales come from the engine, outside the app). */
data class TtsVoice(
    val name: String,
    val locale: String,
    val quality: Int,
    val latency: Int,
    val networkRequired: Boolean,
    val installed: Boolean,
)

/** The engine in use (its package), its default voice, and every voice it offers. */
data class TtsVoices(
    val engine: String?,
    val defaultVoice: String?,
    val voices: List<TtsVoice>,
)

/** Text-to-speech through Android's engine, kept ready between calls and shut down when the MCP server stops. */
interface SpeechSynthesizer {
    /**
     * Speaks [request].
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed when no engine is ready, or
     *         the language or voice is not available.
     */
    suspend fun speak(request: SpeechRequest): SpeechResult

    /** Stops speaking and drops the queued texts; returns false when nothing was being spoken. */
    fun stop(): Boolean

    /** The engine's voices. */
    suspend fun voices(): TtsVoices

    /** Releases the engine; the next call starts it again. */
    fun shutdown()
}
