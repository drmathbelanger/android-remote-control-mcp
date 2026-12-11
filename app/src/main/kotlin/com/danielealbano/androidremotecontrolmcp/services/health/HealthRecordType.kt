package com.danielealbano.androidremotecontrolmcp.services.health

private const val HEALTH_PERMISSION_PREFIX = "android.permission.health.READ_"

/**
 * The Health Connect record types the health tools read: the tools' name of each ([key]), the suffix of its read
 * permission (`android.permission.health.READ_<suffix>`), the fields a record returns and the metrics
 * `aggregate_health_data` computes, empty for a type Health Connect does not aggregate on Android 14.
 */
enum class HealthRecordType(
    val key: String,
    private val permissionSuffix: String,
    val fields: List<String>,
    val metrics: List<String> = emptyList(),
) {
    STEPS("steps", "STEPS", listOf("count"), listOf("steps_total")),
    DISTANCE("distance", "DISTANCE", listOf("distance_meters"), listOf("distance_meters_total")),
    ACTIVE_CALORIES("active_calories", "ACTIVE_CALORIES_BURNED", listOf("energy_kcal"), listOf("active_kcal_total")),
    TOTAL_CALORIES("total_calories", "TOTAL_CALORIES_BURNED", listOf("energy_kcal"), listOf("total_kcal_total")),
    HEART_RATE(
        "heart_rate",
        "HEART_RATE",
        listOf("samples"),
        listOf("bpm_avg", "bpm_min", "bpm_max", "measurements_count"),
    ),
    RESTING_HEART_RATE(
        "resting_heart_rate",
        "RESTING_HEART_RATE",
        listOf("bpm"),
        listOf("bpm_avg", "bpm_min", "bpm_max"),
    ),
    HEART_RATE_VARIABILITY("heart_rate_variability", "HEART_RATE_VARIABILITY", listOf("rmssd_ms")),
    OXYGEN_SATURATION("oxygen_saturation", "OXYGEN_SATURATION", listOf("percent")),
    BLOOD_PRESSURE(
        "blood_pressure",
        "BLOOD_PRESSURE",
        listOf("systolic_mmhg", "diastolic_mmhg"),
        listOf(
            "systolic_mmhg_avg",
            "systolic_mmhg_min",
            "systolic_mmhg_max",
            "diastolic_mmhg_avg",
            "diastolic_mmhg_min",
            "diastolic_mmhg_max",
        ),
    ),
    WEIGHT("weight", "WEIGHT", listOf("weight_kg"), listOf("weight_kg_avg", "weight_kg_min", "weight_kg_max")),
    HEIGHT("height", "HEIGHT", listOf("height_m"), listOf("height_m_avg", "height_m_min", "height_m_max")),
    BODY_FAT("body_fat", "BODY_FAT", listOf("percent")),
    SLEEP("sleep", "SLEEP", listOf("title", "notes", "stages"), listOf("sleep_duration_ms_total")),
    EXERCISE(
        "exercise",
        "EXERCISE",
        listOf("exercise_type", "title", "notes", "segment_count", "lap_count", "has_route"),
        listOf("exercise_duration_ms_total"),
    ),
    RESPIRATORY_RATE("respiratory_rate", "RESPIRATORY_RATE", listOf("breaths_per_minute")),
    BODY_TEMPERATURE("body_temperature", "BODY_TEMPERATURE", listOf("celsius")),
    BLOOD_GLUCOSE("blood_glucose", "BLOOD_GLUCOSE", listOf("mmol_per_l")),
    HYDRATION("hydration", "HYDRATION", listOf("liters"), listOf("liters_total")),
    FLOORS_CLIMBED("floors_climbed", "FLOORS_CLIMBED", listOf("floors"), listOf("floors_total")),
    ;

    /** The runtime permission Health Connect requires to read this type. */
    val permission: String get() = "$HEALTH_PERMISSION_PREFIX$permissionSuffix"

    companion object {
        /** Reads records older than 30 days before the first grant (from SDK extension 13 of Android 14). */
        const val HISTORY_PERMISSION = "android.permission.health.READ_HEALTH_DATA_HISTORY"

        /** Reads other apps' records while this app is not in the foreground (from SDK extension 13 of Android 14). */
        const val BACKGROUND_PERMISSION = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"

        /** The type named [key], or null. */
        fun fromKey(key: String): HealthRecordType? = entries.firstOrNull { it.key == key }
    }
}
