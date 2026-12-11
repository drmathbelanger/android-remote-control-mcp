package com.danielealbano.androidremotecontrolmcp.services.reminders

import java.util.Calendar

/** A day of the week a clock alarm repeats on, with its [Calendar] number, as the clock app expects it. */
enum class AlarmDay(
    val wireName: String,
    val calendarDay: Int,
) {
    MONDAY("monday", Calendar.MONDAY),
    TUESDAY("tuesday", Calendar.TUESDAY),
    WEDNESDAY("wednesday", Calendar.WEDNESDAY),
    THURSDAY("thursday", Calendar.THURSDAY),
    FRIDAY("friday", Calendar.FRIDAY),
    SATURDAY("saturday", Calendar.SATURDAY),
    SUNDAY("sunday", Calendar.SUNDAY),
    ;

    companion object {
        /** The day named [wireName], or null for an unknown name. */
        fun of(wireName: String): AlarmDay? = entries.firstOrNull { it.wireName == wireName }
    }
}

/** An alarm for the clock app: [hour] (0-23) and [minutes], an optional label, repeat days and vibration. */
data class ClockAlarmRequest(
    val hour: Int,
    val minutes: Int,
    val label: String? = null,
    val days: List<AlarmDay> = emptyList(),
    val vibrate: Boolean? = null,
    val skipUi: Boolean = true,
)

/** A countdown timer for the clock app, of [seconds], with an optional label. */
data class ClockTimerRequest(
    val seconds: Int,
    val label: String? = null,
    val skipUi: Boolean = true,
)

/** Which alarm the clock app dismisses. */
sealed interface AlarmSelector {
    /** The next alarm that rings. */
    data object Next : AlarmSelector

    /** Every alarm. */
    data object All : AlarmSelector

    /** The alarm set for [hour] (0-23) and [minutes]. */
    data class AtTime(
        val hour: Int,
        val minutes: Int,
    ) : AlarmSelector

    /** The alarm labelled [label]. */
    data class WithLabel(
        val label: String,
    ) : AlarmSelector
}

/** The next alarm clock of the phone: when it rings, and the app that set it when Android names it. */
data class NextAlarm(
    val triggerAtMs: Long,
    val packageName: String?,
)

/**
 * The phone's clock app, through Android's standard alarm clock intents. The clock app decides what to do with each
 * request (it may show its own screen, or refuse), so success means it received the request.
 */
interface ClockApp {
    fun setAlarm(request: ClockAlarmRequest): Result<Unit>

    fun setTimer(request: ClockTimerRequest): Result<Unit>

    fun showAlarms(): Result<Unit>

    fun dismissAlarm(selector: AlarmSelector): Result<Unit>

    /** Snoozes the alarm ringing now, for [minutes] or the clock app's own snooze length when null. */
    fun snoozeAlarm(minutes: Int?): Result<Unit>

    /** The next alarm clock set on the phone by any app, or null when none is set. */
    fun nextAlarm(): NextAlarm?
}
