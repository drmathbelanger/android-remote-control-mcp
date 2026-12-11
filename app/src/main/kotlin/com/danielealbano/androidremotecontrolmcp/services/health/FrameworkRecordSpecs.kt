package com.danielealbano.androidremotecontrolmcp.services.health

import android.health.connect.datatypes.ActiveCaloriesBurnedRecord
import android.health.connect.datatypes.BloodGlucoseRecord
import android.health.connect.datatypes.BloodPressureRecord
import android.health.connect.datatypes.BodyFatRecord
import android.health.connect.datatypes.BodyTemperatureRecord
import android.health.connect.datatypes.DistanceRecord
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.FloorsClimbedRecord
import android.health.connect.datatypes.HeartRateRecord
import android.health.connect.datatypes.HeartRateVariabilityRmssdRecord
import android.health.connect.datatypes.HeightRecord
import android.health.connect.datatypes.HydrationRecord
import android.health.connect.datatypes.OxygenSaturationRecord
import android.health.connect.datatypes.RespiratoryRateRecord
import android.health.connect.datatypes.RestingHeartRateRecord
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.health.connect.datatypes.TotalCaloriesBurnedRecord
import android.health.connect.datatypes.WeightRecord
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.ZoneId

/** Calories (Health Connect's energy unit) in one kilocalorie. */
internal const val CALORIES_PER_KCAL = 1000.0

/** Grams (Health Connect's mass unit) in one kilogram. */
internal const val GRAMS_PER_KG = 1000.0

/** The names of `SleepSessionRecord.StageType`'s stages. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private val SLEEP_STAGES: Map<Int, String> =
    mapOf(
        SleepSessionRecord.StageType.STAGE_TYPE_UNKNOWN to "unknown",
        SleepSessionRecord.StageType.STAGE_TYPE_AWAKE to "awake",
        SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING to "sleeping",
        SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_OUT_OF_BED to "awake_out_of_bed",
        SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT to "light",
        SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_DEEP to "deep",
        SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_REM to "rem",
        SleepSessionRecord.StageType.STAGE_TYPE_AWAKE_IN_BED to "awake_in_bed",
    )

/** One value-only record content. */
private fun values(block: JsonObjectBuilder.() -> Unit): RecordContent = RecordContent(buildJsonObject(block))

/** The [RecordSpec] of each [HealthRecordType]. */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
internal object FrameworkRecordSpecs {
    fun of(type: HealthRecordType): RecordSpec<*> = SPECS.getValue(type)

    private val ACTIVITY: Map<HealthRecordType, RecordSpec<*>> =
        mapOf(
            HealthRecordType.STEPS to RecordSpec(StepsRecord::class.java) { r, _ -> values { put("count", r.count) } },
            HealthRecordType.DISTANCE to
                RecordSpec(DistanceRecord::class.java) { r, _ ->
                    values { put("distance_meters", r.distance.inMeters) }
                },
            HealthRecordType.ACTIVE_CALORIES to
                RecordSpec(ActiveCaloriesBurnedRecord::class.java) { r, _ ->
                    values { put("energy_kcal", r.energy.inCalories / CALORIES_PER_KCAL) }
                },
            HealthRecordType.TOTAL_CALORIES to
                RecordSpec(TotalCaloriesBurnedRecord::class.java) { r, _ ->
                    values { put("energy_kcal", r.energy.inCalories / CALORIES_PER_KCAL) }
                },
            HealthRecordType.FLOORS_CLIMBED to
                RecordSpec(FloorsClimbedRecord::class.java) { r, _ -> values { put("floors", r.floors) } },
            HealthRecordType.HYDRATION to
                RecordSpec(HydrationRecord::class.java) { r, _ -> values { put("liters", r.volume.inLiters) } },
            HealthRecordType.EXERCISE to RecordSpec(ExerciseSessionRecord::class.java) { r, _ -> exercise(r) },
            HealthRecordType.SLEEP to RecordSpec(SleepSessionRecord::class.java, ::sleep),
        )

    private val VITALS: Map<HealthRecordType, RecordSpec<*>> =
        mapOf(
            HealthRecordType.HEART_RATE to RecordSpec(HeartRateRecord::class.java, ::heartRate),
            HealthRecordType.RESTING_HEART_RATE to
                RecordSpec(RestingHeartRateRecord::class.java) { r, _ -> values { put("bpm", r.beatsPerMinute) } },
            HealthRecordType.HEART_RATE_VARIABILITY to
                RecordSpec(HeartRateVariabilityRmssdRecord::class.java) { r, _ ->
                    values { put("rmssd_ms", r.heartRateVariabilityMillis) }
                },
            HealthRecordType.OXYGEN_SATURATION to
                RecordSpec(OxygenSaturationRecord::class.java) { r, _ ->
                    values { put("percent", r.percentage.value) }
                },
            HealthRecordType.BLOOD_PRESSURE to
                RecordSpec(BloodPressureRecord::class.java) { r, _ ->
                    values {
                        put("systolic_mmhg", r.systolic.inMillimetersOfMercury)
                        put("diastolic_mmhg", r.diastolic.inMillimetersOfMercury)
                    }
                },
            HealthRecordType.RESPIRATORY_RATE to
                RecordSpec(RespiratoryRateRecord::class.java) { r, _ -> values { put("breaths_per_minute", r.rate) } },
            HealthRecordType.BODY_TEMPERATURE to
                RecordSpec(BodyTemperatureRecord::class.java) { r, _ ->
                    values { put("celsius", r.temperature.inCelsius) }
                },
            HealthRecordType.BLOOD_GLUCOSE to
                RecordSpec(BloodGlucoseRecord::class.java) { r, _ ->
                    values { put("mmol_per_l", r.level.inMillimolesPerLiter) }
                },
        )

    private val BODY: Map<HealthRecordType, RecordSpec<*>> =
        mapOf(
            HealthRecordType.WEIGHT to
                RecordSpec(WeightRecord::class.java) { r, _ ->
                    values { put("weight_kg", r.weight.inGrams / GRAMS_PER_KG) }
                },
            HealthRecordType.HEIGHT to
                RecordSpec(HeightRecord::class.java) { r, _ -> values { put("height_m", r.height.inMeters) } },
            HealthRecordType.BODY_FAT to
                RecordSpec(BodyFatRecord::class.java) { r, _ -> values { put("percent", r.percentage.value) } },
        )

    private val SPECS: Map<HealthRecordType, RecordSpec<*>> = ACTIVITY + VITALS + BODY

    private fun heartRate(
        record: HeartRateRecord,
        zone: ZoneId,
    ): RecordContent =
        values {
            putJsonArray("samples") {
                record.samples.forEach { sample ->
                    addJsonObject {
                        put("time", HealthTimes.format(sample.time, record.startZoneOffset, zone))
                        put("bpm", sample.beatsPerMinute)
                    }
                }
            }
        }

    private fun sleep(
        record: SleepSessionRecord,
        zone: ZoneId,
    ): RecordContent =
        RecordContent(
            buildJsonObject {
                putJsonArray("stages") {
                    record.stages.forEach { stage ->
                        addJsonObject {
                            put("start_time", HealthTimes.format(stage.startTime, record.startZoneOffset, zone))
                            put("end_time", HealthTimes.format(stage.endTime, record.endZoneOffset, zone))
                            put("stage", SLEEP_STAGES[stage.type] ?: "type_${stage.type}")
                        }
                    }
                }
            },
            mapOf("title" to record.title?.toString(), "notes" to record.notes?.toString()),
        )

    private fun exercise(record: ExerciseSessionRecord): RecordContent =
        RecordContent(
            buildJsonObject {
                put("exercise_type", record.exerciseType)
                put("segment_count", record.segments.size)
                put("lap_count", record.laps.size)
                put("has_route", record.hasRoute())
            },
            mapOf("title" to record.title?.toString(), "notes" to record.notes?.toString()),
        )
}
