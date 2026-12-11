package com.danielealbano.androidremotecontrolmcp.services.audio

import com.danielealbano.androidremotecontrolmcp.data.model.ServerStatus
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
@DisplayName("AudioSessions")
class AudioSessionsTest {
    private val player = mockk<AudioPlayer>(relaxed = true)
    private val speech = mockk<SpeechSynthesizer>(relaxed = true)
    private val recorder = mockk<AudioRecorder>(relaxed = true)
    private val vibration = mockk<VibrationController>(relaxed = true)
    private val sessions = AudioSessions(player, speech, recorder, vibration)
    private val running = mockk<ServerStatus.Running>()

    private fun verifyReleased(times: Int) {
        verify(exactly = times) { player.stop() }
        verify(exactly = times) { speech.shutdown() }
        verify(exactly = times) { recorder.shutdown() }
        verify(exactly = times) { vibration.cancel() }
    }

    @Test
    fun `releases everything once the server, having run, stops`() =
        runTest {
            val status = MutableStateFlow<ServerStatus>(ServerStatus.Starting)
            sessions.watchServerIn(status, backgroundScope)
            advanceUntilIdle()
            status.value = running
            advanceUntilIdle()
            verifyReleased(0)

            status.value = ServerStatus.Stopping
            advanceUntilIdle()

            verifyReleased(1)
        }

    @Test
    fun `waits for the server to run before watching it stop`() =
        runTest {
            val status = MutableStateFlow<ServerStatus>(ServerStatus.Stopped)
            sessions.watchServerIn(status, backgroundScope)
            advanceUntilIdle()

            verifyReleased(0)
        }

    @Test
    fun `a new watch replaces the previous one`() =
        runTest {
            val first = MutableStateFlow<ServerStatus>(running)
            val second = MutableStateFlow<ServerStatus>(running)
            sessions.watchServerIn(first, backgroundScope)
            sessions.watchServerIn(second, backgroundScope)
            advanceUntilIdle()

            first.value = ServerStatus.Stopped
            advanceUntilIdle()
            verifyReleased(0)

            second.value = ServerStatus.Stopped
            advanceUntilIdle()
            verifyReleased(1)
        }
}
