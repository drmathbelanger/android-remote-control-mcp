package com.danielealbano.androidremotecontrolmcp.services.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("ForegroundClipboardReader")
class ForegroundClipboardReaderTest {
    private val clipboard = mockk<ClipboardManager>()
    private val context = mockk<Context>()
    private val reader = ForegroundClipboardReader()

    @BeforeEach
    fun setUp() {
        every { context.getSystemService(ClipboardManager::class.java) } returns clipboard
        every { context.startActivity(any()) } returns Unit
    }

    private fun holds(text: String) {
        val clip = mockk<ClipData>()
        val item = mockk<ClipData.Item>()
        every { clipboard.primaryClip } returns clip
        every { clip.itemCount } returns 1
        every { clip.getItemAt(0) } returns item
        every { item.text } returns text
    }

    @Test
    @DisplayName("reads the text directly, without the reading screen")
    fun readsDirectly() =
        runTest {
            holds("copied text")

            assertEquals(ClipboardRead.Text("copied text"), reader.read(context))
            verify(exactly = 0) { context.startActivity(any()) }
        }

    @Test
    @DisplayName("an empty direct read goes to the reading screen, and a screen that never reads is a refusal")
    fun emptyReadUsesScreenThenRefuses() =
        runTest {
            every { clipboard.primaryClip } returns null

            val read = reader.read(context)

            verify(exactly = 1) { context.startActivity(any()) }
            assertEquals(ClipboardRead.Failed(ClipboardReadActivity.NO_FOCUS), read)
            assertEquals(ForegroundClipboardReader.READ_TIMEOUT_MS, currentTime)
        }

    @Test
    @DisplayName("says so when Android does not start the reading screen")
    fun screenNotStarted() =
        runTest {
            every { clipboard.primaryClip } returns null
            every { context.startActivity(any()) } throws SecurityException("blocked")

            assertEquals(ClipboardRead.Failed(ForegroundClipboardReader.NOT_STARTED), reader.read(context))
            assertEquals(0L, currentTime)
        }

    @Test
    @DisplayName("fails without a clipboard service, and does not start the reading screen")
    fun noClipboardService() =
        runTest {
            every { context.getSystemService(ClipboardManager::class.java) } returns null

            assertEquals(ClipboardRead.Failed("ClipboardManager not available"), reader.read(context))
            verify(exactly = 0) { context.startActivity(any()) }
        }
}
