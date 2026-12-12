package com.danielealbano.androidremotecontrolmcp.services.health

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@DisplayName("HealthRecordType and HealthTimes")
class HealthRecordTypeTest {
    @Test
    fun `keys and permissions are unique and named as Health Connect names them`() {
        val types = HealthRecordType.entries

        assertEquals(types.size, types.map { it.key }.toSet().size)
        assertEquals(types.size, types.map { it.permission }.toSet().size)
        assertTrue(types.all { it.permission.startsWith("android.permission.health.READ_") })
        assertEquals(
            "android.permission.health.READ_ACTIVE_CALORIES_BURNED",
            HealthRecordType.ACTIVE_CALORIES.permission,
        )
        assertEquals("android.permission.health.READ_EXERCISE", HealthRecordType.EXERCISE.permission)
        assertTrue(types.all { type -> type.metrics.toSet().size == type.metrics.size && type.fields.isNotEmpty() })
    }

    @Test
    fun `fromKey finds a type by its key only`() {
        assertEquals(HealthRecordType.HEART_RATE_VARIABILITY, HealthRecordType.fromKey("heart_rate_variability"))
        assertNull(HealthRecordType.fromKey("HEART_RATE"))
        assertNull(HealthRecordType.fromKey(""))
    }

    @Test
    fun `times keep the record's offset, else the phone's zone`() {
        val instant = Instant.parse("2026-12-11T15:00:00Z")
        val toronto = ZoneId.of("America/Toronto")

        assertEquals("2026-12-11T16:00+01:00", HealthTimes.format(instant, ZoneOffset.ofHours(1), toronto))
        assertEquals("2026-12-11T10:00-05:00", HealthTimes.format(instant, null, toronto))
    }
}
