package com.danielealbano.androidremotecontrolmcp.services.sms

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

private const val APP = "app.id"
private const val READ_SMS = "android.permission.READ_SMS"

private fun smsRow(
    id: Long,
    body: String,
): SmsRow =
    mapOf(
        "_id" to id,
        "thread_id" to 3L,
        "type" to 1L,
        "address" to "+15555550100",
        "date" to 1_000L,
        "date_sent" to 0L,
        "read" to 1L,
        "status" to -1L,
        "sub_id" to 2L,
        "body" to body,
    )

@DisplayName("SmsRepositoryImpl")
class SmsRepositoryImplTest {
    private val device = mockk<SmsDevicePlatform>()
    private val provider = mockk<SmsProviderPlatform>()
    private val repository = SmsRepositoryImpl(device, provider)

    @BeforeEach
    fun setUp() {
        every { device.packageName } returns APP
        every { device.isGranted(any()) } returns true
        every { device.defaultSmsPackage() } returns "com.google.android.apps.messaging"
    }

    private fun rowsOf(
        table: SmsTable,
        rows: List<SmsRow>,
    ) {
        coEvery { provider.rows(match { it.table == table }, any(), any()) } returns rows
    }

    @Test
    fun `reads need READ_SMS`() =
        runTest {
            every { device.isGranted(READ_SMS) } returns false
            val error = repository.searchSms(SmsFilter(), 10, 0).exceptionOrNull()
            val denied = assertInstanceOf(SmsError.PermissionDenied::class.java, error)
            assertEquals("READ_SMS", denied.permission)
            assertEquals(APP, denied.packageName)
            coVerify(exactly = 0) { provider.rows(any(), any(), any()) }
        }

    @Test
    fun `search binds the text and writes the rest as literals`() =
        runTest {
            val query = slot<SmsQuery>()
            coEvery { provider.rows(capture(query), 4, 3) } returns
                listOf(smsRow(1, "a"), smsRow(2, "b"), smsRow(3, "c"))
            val filter = SmsFilter(null, "50%_off\\", SmsBox.INBOX, 10, 20, true, 3)
            val page = repository.searchSms(filter, 2, 4).getOrThrow()
            assertEquals(
                "type = 1 AND read = 0 AND thread_id = 3 AND date >= 10 AND date < 20 AND body LIKE ? ESCAPE '\\'",
                query.captured.selection,
            )
            assertEquals(listOf("%50\\%\\_off\\\\%"), query.captured.args)
            assertEquals("date DESC, _id DESC", query.captured.sortOrder)
            assertEquals(listOf(1L, 2L), page.messages.map { it.smsId })
            assertTrue(page.hasMore)
            val first = page.messages.first()
            assertEquals(SmsMessage(1, 3, 1, "+15555550100", 1_000, null, true, -1, 2, "a"), first)
        }

    @Test
    fun `a number becomes the ids of its conversations`() =
        runTest {
            rowsOf(
                SmsTable.CANONICAL_ADDRESSES,
                listOf(
                    mapOf("_id" to 1L, "address" to "+1 613 555 0100"),
                    mapOf("_id" to 2L, "address" to "+18195550100"),
                ),
            )
            rowsOf(
                SmsTable.THREADS,
                listOf(
                    mapOf("_id" to 5L, "recipient_ids" to "1"),
                    mapOf("_id" to 6L, "recipient_ids" to "2 1"),
                    mapOf("_id" to 7L, "recipient_ids" to "2"),
                ),
            )
            val query = slot<SmsQuery>()
            coEvery { provider.rows(capture(query), 0, 11) } returns emptyList()
            repository.searchSms(SmsFilter(number = "613-555-0100"), 10, 0).getOrThrow()
            assertEquals("thread_id IN (5,6)", query.captured.selection)

            val none = repository.searchSms(SmsFilter(number = "+1 416 555 0100"), 10, 0).getOrThrow()
            assertTrue(none.messages.isEmpty())
            assertFalse(none.hasMore)
            coVerify(exactly = 1) { provider.rows(match { it.table == SmsTable.SMS }, any(), any()) }
        }

    @Test
    fun `threads with their unread counts and numbers`() =
        runTest {
            rowsOf(
                SmsTable.THREADS,
                listOf(
                    mapOf(
                        "_id" to 5L,
                        "date" to 9L,
                        "message_count" to 4L,
                        "recipient_ids" to "1 2",
                        "snippet" to "Hey",
                        "has_attachment" to 1L,
                    ),
                ),
            )
            rowsOf(SmsTable.SMS, listOf(mapOf("thread_id" to 5L), mapOf("thread_id" to 5L)))
            rowsOf(SmsTable.MMS, listOf(mapOf("thread_id" to 5L)))
            rowsOf(
                SmsTable.CANONICAL_ADDRESSES,
                listOf(
                    mapOf("_id" to 1L, "address" to "+15555550100"),
                    mapOf("_id" to 2L, "address" to "+15555550101"),
                ),
            )
            val page = repository.threads(20, 0).getOrThrow()
            assertEquals(
                SmsThread(5, 9, 4, 3, "Hey", listOf("+15555550100", "+15555550101"), true),
                page.threads.single(),
            )
            assertFalse(page.hasMore)
        }

    @Test
    fun `an MMS with its addresses and parts`() =
        runTest {
            val subject = String("Été".toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)
            val row =
                mapOf(
                    "_id" to 9L,
                    "thread_id" to 3L,
                    "msg_box" to 2L,
                    "date" to 1_700_000_000L,
                    "read" to 1L,
                    "sub" to subject,
                    "sub_cs" to 106L,
                )
            rowsOf(SmsTable.MMS, listOf(row))
            coEvery { provider.mmsAddresses(9) } returns
                listOf(
                    mapOf("address" to "insert-address-token", "type" to 137L),
                    mapOf("address" to "+15555550100", "type" to 151L),
                )
            coEvery { provider.mmsParts(9) } returns
                listOf(
                    mapOf("_id" to 20L, "ct" to "application/smil"),
                    mapOf("_id" to 21L, "ct" to "text/plain", "text" to "Look"),
                    mapOf("_id" to 22L, "ct" to "image/jpeg", "cl" to "IMG.jpg"),
                )
            val mms = repository.mms(9).getOrThrow()
            assertEquals(1_700_000_000_000, mms.dateMillis)
            assertNull(mms.from)
            assertEquals(listOf("+15555550100"), mms.to)
            assertEquals("Été", mms.subject)
            val parts = listOf(MmsPart(21, "text/plain", null, "Look"), MmsPart(22, "image/jpeg", "IMG.jpg", null))
            assertEquals(parts, mms.parts)
            rowsOf(SmsTable.MMS, emptyList())
            assertInstanceOf(SmsError.NotFound::class.java, repository.mms(10).exceptionOrNull())
        }

    @Test
    fun `changes need the default SMS app`() =
        runTest {
            val refused = repository.markRead(5).exceptionOrNull()
            val notDefault = assertInstanceOf(SmsError.NotDefaultSmsApp::class.java, refused)
            assertEquals("com.google.android.apps.messaging", notDefault.defaultPackage)
            coVerify(exactly = 0) { provider.markRead(any(), any()) }

            every { device.defaultSmsPackage() } returns APP
            coEvery { provider.delete(SmsTable.MMS, 6) } returns 1
            coEvery { provider.delete(SmsTable.SMS, 7) } returns 0
            assertTrue(repository.delete(SmsTable.MMS, 6).isSuccess)
            assertInstanceOf(SmsError.NotFound::class.java, repository.delete(SmsTable.SMS, 7).exceptionOrNull())
        }

    @Test
    fun `status and provider failures`() =
        runTest {
            every { device.isGranted("android.permission.READ_PHONE_STATE") } returns false
            every { device.smsRoleAvailable() } returns true
            val status = repository.status().getOrThrow()
            assertFalse(status.isDefault)
            assertNull(status.sims)
            assertEquals(false, status.permissions["READ_PHONE_STATE"])
            assertEquals(true, status.permissions["READ_SMS"])

            coEvery { provider.rows(any(), any(), any()) } throws IllegalStateException("no cursor")
            assertInstanceOf(SmsError.Unreadable::class.java, repository.sms(1).exceptionOrNull())
        }
}
