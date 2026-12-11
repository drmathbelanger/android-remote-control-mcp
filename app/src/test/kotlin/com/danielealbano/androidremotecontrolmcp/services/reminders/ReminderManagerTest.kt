package com.danielealbano.androidremotecontrolmcp.services.reminders

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@DisplayName("Reminders and scheduled actions, with their alarms")
class ReminderManagerTest {
    @TempDir
    lateinit var tempDir: File

    private val now = 1_767_225_600_000L
    private val clock = ReminderClock { now }
    private val alarms = mockk<AlarmScheduler>(relaxed = true)
    private val poster = mockk<AgentNotificationPoster>(relaxed = true)
    private val locator = RemindersFileLocator { File(tempDir, it) }

    private fun reminders() = ReminderManagerImpl(ReminderRepositoryImpl(locator), alarms, poster, clock)

    private fun scheduledActions() = ScheduledActionManagerImpl(ScheduledActionRepositoryImpl(locator, clock), alarms)

    @Test
    fun `a reminder is stored and armed, exact when Android allows it`() =
        runTest {
            every { alarms.schedule(AlarmKind.REMINDER, any(), now + 60_000) } returns true

            val created = reminders().create(AgentNotification("Stand up"), now + 60_000)

            assertTrue(created!!.exact)
            assertEquals(listOf(created.reminder), reminders().pending())
            verify { alarms.schedule(AlarmKind.REMINDER, created.reminder.id, now + 60_000) }
        }

    @Test
    fun `a due reminder is posted once and forgotten`() =
        runTest {
            val manager = reminders()
            val reminder = manager.create(AgentNotification("Stand up"), now + 1)!!.reminder

            manager.fire(reminder.id)
            manager.fire(reminder.id)

            verify(exactly = 1) { poster.post(AgentNotification("Stand up"), null) }
            assertTrue(manager.pending().isEmpty())
        }

    @Test
    fun `a cancelled reminder is disarmed and never posted`() =
        runTest {
            val manager = reminders()
            val reminder = manager.create(AgentNotification("Stand up"), now + 1)!!.reminder

            assertTrue(manager.cancel(reminder.id))
            assertFalse(manager.cancel(reminder.id))
            manager.fire(reminder.id)

            verify { alarms.cancel(AlarmKind.REMINDER, reminder.id) }
            verify(exactly = 0) { poster.post(any(), any()) }
        }

    @Test
    fun `no more than the maximum of reminders wait at once`() =
        runTest {
            val manager = reminders()
            repeat(MAX_PENDING_REMINDERS) { manager.create(AgentNotification("R$it"), now + 1) }

            assertNull(manager.create(AgentNotification("One too many"), now + 1))
        }

    @Test
    fun `rearming arms every waiting reminder and pending action again`() =
        runTest {
            val reminder = reminders().create(AgentNotification("Stand up"), now + 5)!!.reminder
            val action = scheduledActions().schedule("tap", buildJsonObject {}, now + 7)!!
            val cancelled = scheduledActions().schedule("tap", buildJsonObject {}, now + 9)!!
            scheduledActions().cancel(cancelled.id)

            RemindersRearmer(reminders(), scheduledActions()).rearm()

            verify(exactly = 2) { alarms.schedule(AlarmKind.REMINDER, reminder.id, now + 5) }
            verify(exactly = 2) { alarms.schedule(AlarmKind.SCHEDULED_ACTION, action.id, now + 7) }
            verify(exactly = 1) { alarms.schedule(AlarmKind.SCHEDULED_ACTION, cancelled.id, now + 9) }
            verify { alarms.cancel(AlarmKind.SCHEDULED_ACTION, cancelled.id) }
        }

    @Test
    fun `an action keeps the kind of alarm Android gave it`() =
        runTest {
            every { alarms.canScheduleExact() } returns true
            every { alarms.schedule(AlarmKind.SCHEDULED_ACTION, any(), any()) } returns false

            val action = scheduledActions().schedule("tap", buildJsonObject {}, now + 7)!!

            assertFalse(action.exact)
            assertFalse(scheduledActions().get(action.id)!!.exact)
        }
}
