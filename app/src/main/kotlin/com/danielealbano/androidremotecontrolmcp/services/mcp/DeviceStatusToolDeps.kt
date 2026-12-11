package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.services.device.DevicePowerController
import com.danielealbano.androidremotecontrolmcp.services.device.DeviceStatusProvider
import com.danielealbano.androidremotecontrolmcp.services.device.LogcatReader
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReader
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import javax.inject.Inject

/**
 * What the device status and diagnostics tools act through: the phone's state, its sensors, logcat, the power
 * actions, the elevated shell (dumpsys, logcat's elevated route, thermal zones) and the settings (its output limit).
 */
class DeviceStatusToolDeps
    @Inject
    constructor(
        val status: DeviceStatusProvider,
        val sensors: SensorReader,
        val logcat: LogcatReader,
        val power: DevicePowerController,
        val elevated: ElevatedCommandRunner,
        val settings: SettingsRepository,
    )
