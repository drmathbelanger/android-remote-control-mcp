package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.services.connectivity.BluetoothDevicesProvider
import com.danielealbano.androidremotecontrolmcp.services.connectivity.ConnectivityStateProvider
import com.danielealbano.androidremotecontrolmcp.services.connectivity.NetworkSpeedTester
import com.danielealbano.androidremotecontrolmcp.services.connectivity.ShellSecretFiles
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiScanner
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import javax.inject.Inject

/**
 * What the connectivity tools act through: the network state, the Wi-Fi scanner, the paired Bluetooth devices, the
 * speed tester, the elevated shell and the secret files it reads passwords from.
 */
class ConnectivityToolDeps
    @Inject
    constructor(
        val state: ConnectivityStateProvider,
        val wifiScanner: WifiScanner,
        val bluetooth: BluetoothDevicesProvider,
        val speedTester: NetworkSpeedTester,
        val elevated: ElevatedCommandRunner,
        val secrets: ShellSecretFiles,
    )
