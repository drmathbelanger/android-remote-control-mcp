package com.danielealbano.androidremotecontrolmcp.services.device

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private val REPORTING_MODES =
    mapOf(
        Sensor.REPORTING_MODE_CONTINUOUS to "continuous",
        Sensor.REPORTING_MODE_ON_CHANGE to "on_change",
        Sensor.REPORTING_MODE_ONE_SHOT to "one_shot",
        Sensor.REPORTING_MODE_SPECIAL_TRIGGER to "special_trigger",
    )

private val DELAYS =
    mapOf(
        SensorRate.NORMAL to SensorManager.SENSOR_DELAY_NORMAL,
        SensorRate.UI to SensorManager.SENSOR_DELAY_UI,
        SensorRate.GAME to SensorManager.SENSOR_DELAY_GAME,
    )

/**
 * [SensorReader] over [SensorManager]. A one-shot sensor (such as significant motion) is read with a trigger
 * listener and gives at most one sample; every other sensor with a listener at the requested rate. Events arrive on
 * the main looper and are copied at once, as Android reuses its event objects.
 */
class SensorReaderImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : SensorReader {
        private val sensorManager: SensorManager? get() = context.getSystemService(SensorManager::class.java)

        override fun listSensors(): List<SensorDescription> {
            val manager = sensorManager ?: return emptyList()
            return manager.getSensorList(Sensor.TYPE_ALL).map { describe(it, manager) }
        }

        override suspend fun read(request: SensorReadRequest): SensorReading {
            val manager = sensorManager ?: throw McpToolException.ActionFailed("This device has no sensor service")
            val sensor = find(manager, request)
            checkPermission(sensor.type)
            val batch =
                collect(manager, sensor, request)
                    ?: throw McpToolException.ActionFailed(
                        "Android refused a listener for this sensor (it may be disabled, or need a permission the " +
                            "app does not declare)",
                    )
            return SensorReading(describe(sensor, manager), batch.samples, batch.timedOut)
        }

        private suspend fun collect(
            manager: SensorManager,
            sensor: Sensor,
            request: SensorReadRequest,
        ): SampleBatch? =
            if (sensor.reportingMode == Sensor.REPORTING_MODE_ONE_SHOT) {
                collectSamples(1, request.durationMs) { onSample -> trigger(manager, sensor, onSample) }
            } else {
                collectSamples(request.maxSamples, request.durationMs) { onSample ->
                    listen(manager, sensor, request.rate, onSample)
                }
            }

        private fun find(
            manager: SensorManager,
            request: SensorReadRequest,
        ): Sensor {
            val sensors = manager.getSensorList(request.type)
            val sensor =
                if (request.name == null) {
                    manager.getDefaultSensor(request.type) ?: sensors.firstOrNull()
                } else {
                    sensors.firstOrNull { it.name == request.name }
                }
            return sensor
                ?: throw McpToolException.ActionFailed(
                    "No sensor of type ${request.type}" + (request.name?.let { " named '$it'" } ?: "") +
                        " on this device: list_sensors lists the sensors",
                )
        }

        private fun checkPermission(type: Int) {
            val permission = DevicePermissions.forSensorType(type) ?: return
            if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                throw DevicePermissions.denied(permission, context.packageName)
            }
        }

        private fun describe(
            sensor: Sensor,
            manager: SensorManager,
        ): SensorDescription =
            SensorDescription(
                type = sensor.type,
                stringType = sensor.stringType,
                name = sensor.name,
                vendor = sensor.vendor,
                version = sensor.version,
                maximumRange = sensor.maximumRange,
                resolution = sensor.resolution,
                powerMilliamps = sensor.power,
                minDelayMicros = sensor.minDelay,
                maxDelayMicros = sensor.maxDelay,
                reportingMode = REPORTING_MODES[sensor.reportingMode] ?: "unknown",
                wakeUp = sensor.isWakeUpSensor,
                isDefault = manager.getDefaultSensor(sensor.type, sensor.isWakeUpSensor) == sensor,
            )

        private fun listen(
            manager: SensorManager,
            sensor: Sensor,
            rate: SensorRate,
            onSample: (SensorSample) -> Unit,
        ): SensorRegistration? {
            val listener =
                object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        onSample(SensorSample(event.timestamp, event.accuracy, event.values.toList()))
                    }

                    override fun onAccuracyChanged(
                        sensor: Sensor?,
                        accuracy: Int,
                    ) = Unit
                }
            val delay = DELAYS.getValue(rate)
            return if (manager.registerListener(listener, sensor, delay)) {
                SensorRegistration { manager.unregisterListener(listener) }
            } else {
                null
            }
        }

        private fun trigger(
            manager: SensorManager,
            sensor: Sensor,
            onSample: (SensorSample) -> Unit,
        ): SensorRegistration? {
            val listener =
                object : TriggerEventListener() {
                    override fun onTrigger(event: TriggerEvent) {
                        onSample(SensorSample(event.timestamp, null, event.values.toList()))
                    }
                }
            return if (manager.requestTriggerSensor(listener, sensor)) {
                SensorRegistration { manager.cancelTriggerSensor(listener, sensor) }
            } else {
                null
            }
        }
    }
