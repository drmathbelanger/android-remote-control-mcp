package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.device.DevicePowerController
import com.danielealbano.androidremotecontrolmcp.services.device.DevicePowerControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.device.DeviceStatusProvider
import com.danielealbano.androidremotecontrolmcp.services.device.DeviceStatusProviderImpl
import com.danielealbano.androidremotecontrolmcp.services.device.LogcatReader
import com.danielealbano.androidremotecontrolmcp.services.device.LogcatReaderImpl
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReader
import com.danielealbano.androidremotecontrolmcp.services.device.SensorReaderImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DeviceStatusModule {
    @Binds
    abstract fun bindDeviceStatusProvider(impl: DeviceStatusProviderImpl): DeviceStatusProvider

    @Binds
    abstract fun bindSensorReader(impl: SensorReaderImpl): SensorReader

    @Binds
    abstract fun bindLogcatReader(impl: LogcatReaderImpl): LogcatReader

    @Binds
    @Singleton
    abstract fun bindDevicePowerController(impl: DevicePowerControllerImpl): DevicePowerController
}
