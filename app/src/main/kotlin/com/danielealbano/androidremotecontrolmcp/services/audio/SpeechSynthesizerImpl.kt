package com.danielealbano.androidremotecontrolmcp.services.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** [SpeechSynthesizer] on [TextToSpeech], started on first use. */
@Singleton
class SpeechSynthesizerImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : SpeechSynthesizer {
        private val mutex = Mutex()
        private val speaking = Mutex()

        @Volatile private var engine: TextToSpeech? = null

        // Utterance id -> completed with true when spoken to the end, false when stopped or failed
        private val utterances = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

        private val progress =
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    utteranceId?.let { utterances.remove(it)?.complete(true) }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    utteranceId?.let { utterances.remove(it)?.complete(false) }
                }

                override fun onError(
                    utteranceId: String?,
                    errorCode: Int,
                ) {
                    utteranceId?.let { utterances.remove(it)?.complete(false) }
                }

                override fun onStop(
                    utteranceId: String?,
                    interrupted: Boolean,
                ) {
                    utteranceId?.let { utterances.remove(it)?.complete(false) }
                }
            }

        override suspend fun speak(request: SpeechRequest): SpeechResult {
            val tts = ready()
            val utteranceId = "arc-${UUID.randomUUID()}"
            val done = CompletableDeferred<Boolean>()
            // The language, voice, rate and pitch belong to the whole engine: one call sets and uses them at a time
            speaking.withLock {
                applyLanguage(tts, request)
                applyVoice(tts, request.voice)
                tts.setSpeechRate(request.rate)
                tts.setPitch(request.pitch)
                // Flushed utterances may never be called back: they are over for whoever waits on them
                if (!request.enqueue) dropUtterances()
                utterances[utteranceId] = done
                val queueMode = if (request.enqueue) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
                if (tts.speak(request.text, queueMode, Bundle(), utteranceId) != TextToSpeech.SUCCESS) {
                    utterances.remove(utteranceId)
                    throw McpToolException.ActionFailed("The text-to-speech engine refused the text")
                }
            }
            val finished = request.waitUntilDone && withTimeoutOrNull(MAX_WAIT_MS) { done.await() } == true
            return SpeechResult(utteranceId, finished)
        }

        override fun stop(): Boolean {
            val tts = engine ?: return false
            val wasSpeaking = tts.isSpeaking
            tts.stop()
            dropUtterances()
            return wasSpeaking
        }

        override suspend fun voices(): TtsVoices {
            val tts = ready()
            val voices =
                tts.voices.orEmpty().map { voice ->
                    TtsVoice(
                        name = voice.name,
                        locale = voice.locale.toLanguageTag(),
                        quality = voice.quality,
                        latency = voice.latency,
                        networkRequired = voice.isNetworkConnectionRequired,
                        installed = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty(),
                    )
                }
            return TtsVoices(tts.defaultEngine, tts.defaultVoice?.name, voices.sortedBy { it.name })
        }

        override fun shutdown() {
            engine?.let {
                it.stop()
                it.shutdown()
            }
            engine = null
            dropUtterances()
        }

        private fun dropUtterances() {
            utterances.values.forEach { it.complete(false) }
            utterances.clear()
        }

        /** The engine, started on first use (its start is asynchronous: waited for, within [INIT_TIMEOUT_MS]). */
        private suspend fun ready(): TextToSpeech =
            mutex.withLock {
                engine ?: start().also { engine = it }
            }

        private suspend fun start(): TextToSpeech {
            val status = CompletableDeferred<Int>()
            val tts = withContext(Dispatchers.Main) { TextToSpeech(context) { status.complete(it) } }
            val ready =
                try {
                    withTimeoutOrNull(INIT_TIMEOUT_MS) { status.await() } == TextToSpeech.SUCCESS
                } catch (e: CancellationException) {
                    tts.shutdown()
                    throw e
                }
            if (!ready) {
                tts.shutdown()
                throw McpToolException.ActionFailed(
                    "No text-to-speech engine is ready: install or enable one in Android Settings, " +
                        "Accessibility, Text-to-speech output",
                )
            }
            tts.setOnUtteranceProgressListener(progress)
            return tts
        }

        private fun applyLanguage(
            tts: TextToSpeech,
            request: SpeechRequest,
        ) {
            val tag = request.language
            if (tag == null) {
                // Neither a language nor a voice: back to the engine's default, whatever an earlier call chose
                if (request.voice == null) tts.defaultVoice?.let { tts.setVoice(it) }
                return
            }
            val result = tts.setLanguage(Locale.forLanguageTag(tag))
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                throw McpToolException.ActionFailed(
                    "The text-to-speech engine has no voice for '$tag': list the voices with list_tts_voices, " +
                        "or install the language in Android Settings, Text-to-speech output",
                )
            }
        }

        private fun applyVoice(
            tts: TextToSpeech,
            name: String?,
        ) {
            if (name == null) return
            val voice = tts.voices.orEmpty().firstOrNull { it.name == name }
            if (voice == null || tts.setVoice(voice) != TextToSpeech.SUCCESS) {
                throw McpToolException.ActionFailed(
                    "The voice '$name' is not available: list the voices with list_tts_voices",
                )
            }
        }

        private companion object {
            const val INIT_TIMEOUT_MS = 10_000L
            const val MAX_WAIT_MS = 120_000L
        }
    }
