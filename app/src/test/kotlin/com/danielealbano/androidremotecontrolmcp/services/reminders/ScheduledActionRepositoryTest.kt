package com.danielealbano.androidremotecontrolmcp.services.reminders

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

@DisplayName("ScheduledActionRepositoryImpl")
class ScheduledActionRepositoryTest {
    @TempDir
    lateinit var tempDir: File

    private var now = 1_767_225_600_000L
    private val arguments = buildJsonObject { put("x", 1) }

    private fun repository() = ScheduledActionRepositoryImpl({ File(tempDir, it) }) { now }

    private val ok = ScheduledActionOutcome(ScheduledActionStatus.SUCCEEDED, ScheduledActionResult(false, "done"))

    @Test
    fun `an action is kept across instances, as a new process would read it`() =
        runTest {
            val added = repository().add("tap", arguments, now + 1000, exact = true)

            val read = repository().get(requireNotNull(added).id)

            assertEquals(added, read)
        }

    @Test
    fun `an action is claimed once, however many claims race`() =
        runTest {
            val repository = repository()
            val id = requireNotNull(repository.add("tap", arguments, now, exact = true)).id

            val claims = (1..10).map { async { repository.claim(id) } }.awaitAll()

            assertEquals(1, claims.count { it != null })
            assertEquals(ScheduledActionStatus.RUNNING, repository.get(id)?.status)
        }

    @Test
    fun `a finished action is never claimed again`() =
        runTest {
            val repository = repository()
            val id = requireNotNull(repository.add("tap", arguments, now, exact = true)).id
            repository.claim(id)
            repository.finish(id, ok)

            assertNull(repository.claim(id))
            assertEquals(ScheduledActionStatus.SUCCEEDED, repository.get(id)?.status)
            assertEquals("done", repository.get(id)?.result?.text)
        }

    @Test
    fun `an action found running by a new process becomes interrupted, never pending`() =
        runTest {
            val first = repository()
            val id = requireNotNull(first.add("tap", arguments, now, exact = true)).id
            first.claim(id)

            val second = repository()

            assertEquals(ScheduledActionStatus.INTERRUPTED, second.get(id)?.status)
            assertNull(second.claim(id))
        }

    @Test
    fun `cancel stops a pending action and leaves a finished one as it is`() =
        runTest {
            val repository = repository()
            val pending = requireNotNull(repository.add("tap", arguments, now, exact = true)).id
            val done = requireNotNull(repository.add("tap", arguments, now, exact = true)).id
            repository.claim(done)
            repository.finish(done, ok)

            assertEquals(ScheduledActionStatus.CANCELLED, repository.cancel(pending)?.status)
            assertNull(repository.claim(pending))
            assertEquals(ScheduledActionStatus.SUCCEEDED, repository.cancel(done)?.status)
            assertNull(repository.cancel(999))
        }

    @Test
    fun `no more than the maximum of actions wait at once`() =
        runTest {
            val repository = repository()
            repeat(MAX_PENDING_SCHEDULED_ACTIONS) { repository.add("tap", arguments, now, exact = true) }

            assertNull(repository.add("tap", arguments, now, exact = true))
        }

    @Test
    fun `only the most recent finished actions are kept`() =
        runTest {
            val repository = repository()
            val ids =
                (1..MAX_FINISHED_SCHEDULED_ACTIONS + 5).map {
                    val id = requireNotNull(repository.add("tap", arguments, now, exact = true)).id
                    now += 1
                    repository.claim(id)
                    repository.finish(id, ok)
                    id
                }

            val kept = repository.all().map { it.id }.toSet()

            assertEquals(MAX_FINISHED_SCHEDULED_ACTIONS, kept.size)
            assertEquals(ids.takeLast(MAX_FINISHED_SCHEDULED_ACTIONS).toSet(), kept)
        }

    @Test
    fun `setExact records the kind of alarm of a pending action`() =
        runTest {
            val repository = repository()
            val id = requireNotNull(repository.add("tap", arguments, now, exact = true)).id

            repository.setExact(id, false)

            assertEquals(false, repository.get(id)?.exact)
        }

    @Test
    fun `an unreadable file is set aside and the state starts over`() =
        runTest {
            File(tempDir, "scheduled_actions.json").writeText("{ not json")

            assertEquals(emptyList<ScheduledAction>(), repository().all())
            assertNotNull(tempDir.listFiles()?.firstOrNull { it.name.startsWith("scheduled_actions.json.unreadable-") })
        }
}
