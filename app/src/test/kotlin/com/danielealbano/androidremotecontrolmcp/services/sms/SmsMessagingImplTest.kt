package com.danielealbano.androidremotecontrolmcp.services.sms

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

private const val OK = -1
private const val RADIO_OFF = 2
private const val ANN = "+15555550100"
private const val BOB = "+15555550101"
private val HOME = SmsSim(1, 0, "Home", "Carrier", true)
private val WORK = SmsSim(2, 1, "Work", "Carrier", false)

@DisplayName("SmsMessagingImpl")
class SmsMessagingImplTest {
    private val device = mockk<SmsDevicePlatform>()
    private val radio = mockk<SmsRadioPlatform>()
    private val messaging = SmsMessagingImpl(device, radio)
    private var closed = 0

    @BeforeEach
    fun setUp() {
        every { device.packageName } returns "app.id"
        every { device.isGranted(any()) } returns true
        coEvery { device.sims() } returns listOf(HOME, WORK)
        every { device.defaultSmsSubscriptionId() } returns 1
        every { radio.divideMessage(any(), any()) } answers { listOf("part1", "part2") }
    }

    /** Android answers each part of each number with [code] (null: never answers). */
    private fun answer(code: (number: String) -> Int?) {
        every { radio.sendText(any(), any(), any(), any()) } answers {
            val number = secondArg<String>()
            val onResult = arg<(Int, Int) -> Unit>(3)
            code(number)?.let { result -> thirdArg<List<String>>().indices.forEach { onResult(it, result) } }
            AutoCloseable { closed++ }
        }
    }

    private fun request(
        recipients: List<String> = listOf(ANN),
        subscriptionId: Int? = null,
    ) = SmsSendRequest(recipients, "Hello", subscriptionId, 10_000)

    @Test
    fun `each number gets its result`() =
        runTest {
            answer { if (it == ANN) OK else RADIO_OFF }
            val result = messaging.sendSms(request(listOf(ANN, BOB)), markStarted = { true }).getOrThrow()
            assertEquals(1, result.subscriptionId)
            assertEquals(SmsDelivery(ANN, "sent", 2, null, null), result.deliveries[0])
            assertEquals(SmsDelivery(BOB, "failed", 2, RADIO_OFF, "radio_off"), result.deliveries[1])
            assertEquals(2, closed)
        }

    @Test
    fun `no answer is a timeout, a refusal is a failure`() =
        runTest {
            answer { null }
            val silent = messaging.sendSms(request(), markStarted = { true }).getOrThrow()
            assertEquals(SmsDelivery(ANN, "timeout", 2, null, null), silent.deliveries.single())
            assertEquals(1, closed)

            every { radio.sendText(any(), any(), any(), any()) } throws IllegalArgumentException("bad")
            val refused = messaging.sendSms(request(), markStarted = { true }).getOrThrow()
            assertEquals(SmsDelivery(ANN, "failed", 2, null, "refused"), refused.deliveries.single())
        }

    @Test
    fun `nothing is sent when the call was cancelled or not permitted`() =
        runTest {
            answer { OK }
            val cancelled = runCatching { messaging.sendSms(request(), markStarted = { false }) }.exceptionOrNull()
            assertInstanceOf(CancellationException::class.java, cancelled)
            every { device.isGranted("android.permission.SEND_SMS") } returns false
            val denied = messaging.sendSms(request(), markStarted = { true }).exceptionOrNull()
            assertEquals("SEND_SMS", assertInstanceOf(SmsError.PermissionDenied::class.java, denied).permission)
            verify(exactly = 0) { radio.sendText(any(), any(), any(), any()) }
        }

    @Test
    fun `the SIM to send from`() =
        runTest {
            answer { OK }
            val chosen = messaging.sendSms(request(subscriptionId = 2), markStarted = { true }).getOrThrow()
            assertEquals(2, chosen.subscriptionId)
            val unknown = messaging.sendSms(request(subscriptionId = 9), markStarted = { true }).exceptionOrNull()
            assertInstanceOf(SmsError.SimNotFound::class.java, unknown)

            every { device.defaultSmsSubscriptionId() } returns -1
            val choice = messaging.sendSms(request(), markStarted = { true }).exceptionOrNull()
            assertInstanceOf(SmsError.SimChoiceNeeded::class.java, choice)
            coEvery { device.sims() } returns listOf(WORK)
            assertEquals(2, messaging.sendSms(request(), markStarted = { true }).getOrThrow().subscriptionId)
            coEvery { device.sims() } returns emptyList()
            val none = messaging.sendSms(request(), markStarted = { true }).exceptionOrNull()
            assertInstanceOf(SmsError.NoSim::class.java, none)
        }

    @Test
    fun `an MMS over the carrier limit is not sent`() =
        runTest {
            every { radio.mmsMaxSize(1) } returns 100
            val mms = MmsSendRequest(listOf(ANN, BOB), null, "x".repeat(200), emptyList(), null, 10_000)
            val error = messaging.sendMms(mms, markStarted = { true }).exceptionOrNull()
            assertInstanceOf(SmsError.TooLarge::class.java, error)
            verify(exactly = 0) { radio.sendMms(any(), any(), any()) }

            every { radio.mmsMaxSize(1) } returns 300_000
            every { radio.sendMms(1, any(), any()) } answers {
                arg<(Int) -> Unit>(2)(OK)
                AutoCloseable { closed++ }
            }
            val sent = messaging.sendMms(mms, markStarted = { true }).getOrThrow()
            assertEquals(listOf(ANN, BOB), sent.deliveries.map { it.number })
            assertEquals(listOf("sent", "sent"), sent.deliveries.map { it.status })
            assertEquals(1, closed)
        }

    @Test
    fun `wait_for_sms takes the first match and always unregisters`() =
        runTest {
            every { radio.registerIncoming(any()) } answers {
                val onMessage = firstArg<(IncomingSms) -> Unit>()
                onMessage(IncomingSms(BOB, "Hi", 1, null))
                onMessage(IncomingSms(ANN, "Code 4242", 2, 1))
                AutoCloseable { closed++ }
            }
            val filter = IncomingSmsFilter("555-0100", Regex("\\d{4}"))
            assertEquals(IncomingSms(ANN, "Code 4242", 2, 1), messaging.waitForSms(filter, 1_000).getOrThrow())
            assertNull(messaging.waitForSms(IncomingSmsFilter("+19995550000", null), 1_000).getOrThrow())
            assertEquals(2, closed)
            every { device.isGranted("android.permission.RECEIVE_SMS") } returns false
            val denied = messaging.waitForSms(filter, 1_000).exceptionOrNull()
            assertInstanceOf(SmsError.PermissionDenied::class.java, denied)
        }
}
