package com.danielealbano.androidremotecontrolmcp.services.health

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** How the health tools write a time: ISO-8601 with the offset the record was written with. */
object HealthTimes {
    /** [instant] at [offset], or in [fallbackZone] when the record has no offset. */
    fun format(
        instant: Instant,
        offset: ZoneOffset?,
        fallbackZone: ZoneId,
    ): String = OffsetDateTime.ofInstant(instant, offset ?: fallbackZone).toString()
}
