package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.connectivity.BluetoothDevicesProvider
import com.danielealbano.androidremotecontrolmcp.services.connectivity.BluetoothDevicesProviderImpl
import com.danielealbano.androidremotecontrolmcp.services.connectivity.ConnectivityStateProvider
import com.danielealbano.androidremotecontrolmcp.services.connectivity.ConnectivityStateProviderImpl
import com.danielealbano.androidremotecontrolmcp.services.connectivity.NetworkSpeedTester
import com.danielealbano.androidremotecontrolmcp.services.connectivity.NetworkSpeedTesterImpl
import com.danielealbano.androidremotecontrolmcp.services.connectivity.ShellSecretFiles
import com.danielealbano.androidremotecontrolmcp.services.connectivity.ShellSecretFilesImpl
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiScanner
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiScannerImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The services behind the connectivity tools. */
@Module
@InstallIn(SingletonComponent::class)
abstract class ConnectivityModule {
    @Binds
    abstract fun bindConnectivityStateProvider(impl: ConnectivityStateProviderImpl): ConnectivityStateProvider

    @Binds
    abstract fun bindWifiScanner(impl: WifiScannerImpl): WifiScanner

    @Binds
    abstract fun bindBluetoothDevicesProvider(impl: BluetoothDevicesProviderImpl): BluetoothDevicesProvider

    @Binds
    abstract fun bindNetworkSpeedTester(impl: NetworkSpeedTesterImpl): NetworkSpeedTester

    @Binds
    abstract fun bindShellSecretFiles(impl: ShellSecretFilesImpl): ShellSecretFiles
}
