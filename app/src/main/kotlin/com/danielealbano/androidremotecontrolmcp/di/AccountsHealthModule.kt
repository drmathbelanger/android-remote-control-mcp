package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.accounts.AndroidDeviceAccountsReader
import com.danielealbano.androidremotecontrolmcp.services.accounts.DeviceAccountsReader
import com.danielealbano.androidremotecontrolmcp.services.health.AndroidHealthConnectGateway
import com.danielealbano.androidremotecontrolmcp.services.health.HealthConnectGateway
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The accounts and Health Connect services behind the accounts & health tools. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AccountsHealthModule {
    @Binds
    abstract fun bindDeviceAccountsReader(impl: AndroidDeviceAccountsReader): DeviceAccountsReader

    @Binds
    abstract fun bindHealthConnectGateway(impl: AndroidHealthConnectGateway): HealthConnectGateway
}
