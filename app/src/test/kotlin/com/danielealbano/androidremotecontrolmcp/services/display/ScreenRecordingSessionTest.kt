package com.danielealbano.androidremotecontrolmcp.services.display

import android.net.Uri
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Screen recording session and sizing")
class ScreenRecordingSessionTest {
    private val uri = mockk<Uri>()
    private val remover =
        mockk<RecordingFileRemover> {
            every { isEmpty(uri) } returns false
            every { remove(uri) } returns true
        }
    private val session = ScreenRecordingSession(remover)
    private val request = ScreenRecordingRequest("loc", "rec/a.mp4", 60, 1280)

    @Test
    fun `waits for consent, hands the request over once, then records and finishes`() {
        assertTrue(session.begin(request, uri))
        assertEquals(ScreenRecordingState.AWAITING_CONSENT, session.status.value.state)
        assertEquals("rec/a.mp4", session.status.value.path)

        assertSame(uri, session.takePending()?.uri)
        assertNull(session.takePending())

        var stops = 0
        assertTrue(session.recording(720, 1600, 10L) { stops++ })
        assertEquals(ScreenRecordingState.RECORDING, session.status.value.state)
        assertTrue(session.requestStop())
        assertEquals(1, stops)

        session.finished(4_000L, 99L)
        assertEquals(ScreenRecordingState.FINISHED, session.status.value.state)
        assertEquals(99L, session.status.value.sizeBytes)
        assertFalse(session.requestStop())
    }

    @Test
    fun `refuses a second recording while one is busy`() {
        session.begin(request, uri)

        assertTrue(session.isBusy())
        assertFalse(session.begin(request, uri))
    }

    @Test
    fun `refuses to record a request cancelled while waiting for consent`() {
        session.begin(request, uri)
        session.takePending()
        session.failed("Cancelled before consent")

        assertFalse(session.recording(720, 1600, 10L) {})
        assertEquals(ScreenRecordingState.FAILED, session.status.value.state)
    }

    @Test
    fun `deletes the file of a recording that failed after the file was opened`() {
        session.begin(request, uri)
        session.takePending()
        session.outputOpened()
        session.recording(720, 1600, 10L) {}

        session.failed("No frame was written.")

        assertEquals("No frame was written. The unplayable file was deleted.", session.status.value.error)
        verify(exactly = 1) { remover.remove(uri) }
    }

    @Test
    fun `says where the file was left when it cannot be deleted`() {
        every { remover.remove(uri) } returns false
        session.begin(request, uri)
        session.outputOpened()

        session.failed("No frame was written.")

        val error = session.status.value.error!!
        assertTrue(error.contains("left at loc/rec/a.mp4"))
    }

    @Test
    fun `deletes the empty file created for a recording whose consent was refused`() {
        every { remover.isEmpty(uri) } returns true
        session.begin(request, uri)

        session.failed("refused")

        verify(exactly = 1) { remover.remove(uri) }
    }

    @Test
    fun `keeps a file that had content when the consent is refused`() {
        session.begin(request, uri)

        session.failed("refused")

        verify(exactly = 0) { remover.remove(any()) }
    }

    @Test
    fun `keeps the file of a finished recording`() {
        session.begin(request, uri)
        session.outputOpened()
        session.recording(720, 1600, 10L) {}

        session.finished(4_000L, 99L)

        verify(exactly = 0) { remover.remove(any()) }
    }

    @Test
    fun `records a failure and frees the session`() {
        session.begin(request, uri)

        session.failed("refused")

        assertEquals(ScreenRecordingState.FAILED, session.status.value.state)
        assertEquals("refused", session.status.value.error)
        assertNull(session.takePending())
        assertFalse(session.isBusy())
    }

    @Test
    fun `scales the screen down to the longest side, in even sizes`() {
        assertEquals(VideoSize(576, 1280), ScreenRecordingSizing.videoSize(1080, 2400, 1280))
        assertEquals(VideoSize(1080, 2400), ScreenRecordingSizing.videoSize(1080, 2400, 2560))
        assertEquals(VideoSize(1280, 576), ScreenRecordingSizing.videoSize(2400, 1080, 1280))
        assertEquals(VideoSize(320, 712), ScreenRecordingSizing.videoSize(1081, 2401, 712))
    }

    @Test
    fun `keeps the bit rate between 1 and 20 Mbit per second`() {
        assertEquals(1_000_000, ScreenRecordingSizing.bitRate(VideoSize(100, 100)))
        assertEquals(20_000_000, ScreenRecordingSizing.bitRate(VideoSize(4000, 4000)))
        assertEquals(3_317_760, ScreenRecordingSizing.bitRate(VideoSize(576, 1280)))
    }

    @Test
    fun `completes a lock screen dismissal once and forgets it`() =
        runTest {
            val id = KeyguardDismissRequests.create()

            KeyguardDismissRequests.complete(id, KeyguardDismissOutcome.SUCCEEDED)
            KeyguardDismissRequests.complete(id, KeyguardDismissOutcome.CANCELLED)

            assertEquals(KeyguardDismissOutcome.SUCCEEDED, KeyguardDismissRequests.outcome(id)?.await())
            KeyguardDismissRequests.forget(id)
            assertNull(KeyguardDismissRequests.outcome(id))
        }
}
