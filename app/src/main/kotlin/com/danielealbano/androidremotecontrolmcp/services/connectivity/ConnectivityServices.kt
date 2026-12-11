package com.danielealbano.androidremotecontrolmcp.services.connectivity

import java.io.File

/** Reads the network state and the radios through the public Android APIs. */
interface ConnectivityStateProvider {
    /** This app's package name, for the adb commands an error names. */
    val packageName: String

    /** The whole network state; the Wi-Fi part may wait up to a second for Android to report the connection. */
    suspend fun snapshot(): NetworkSnapshot

    /** The default network, null when there is none. */
    fun activeNetwork(): ActiveNetworkInfo?

    /** Whether the device has [radio]. Airplane mode and location are always there. */
    fun isSupported(radio: Radio): Boolean

    /** The state of [radio], null when the device lacks it or Android does not tell. */
    fun radioState(radio: Radio): Boolean?

    /** The current Wi-Fi connection, null when Wi-Fi is not connected. */
    suspend fun wifiConnection(): WifiConnectionInfo?

    /** Whether ACCESS_FINE_LOCATION is granted, without which Android hides network names. */
    fun hasFineLocation(): Boolean
}

/** Scans for Wi-Fi networks with the public [android.net.wifi.WifiManager] API. */
interface WifiScanner {
    /** The runtime permissions the scan results need that are not granted, empty when all are. */
    fun missingPermissions(): List<String>

    /**
     * The networks around. With [fresh], asks Android for a scan first and waits up to [timeoutMs] for it; Android
     * throttles scans, and the cached results are returned then.
     *
     * @throws SecurityException a needed permission was revoked meanwhile
     */
    suspend fun scan(
        fresh: Boolean,
        timeoutMs: Long,
    ): WifiScanOutcome
}

/** Reads the paired Bluetooth devices with the public Bluetooth APIs. */
interface BluetoothDevicesProvider {
    /** Whether BLUETOOTH_CONNECT is granted. */
    fun hasConnectPermission(): Boolean

    /**
     * The paired devices, each with the profiles it is connected on; empty while Bluetooth is off.
     *
     * @throws SecurityException BLUETOOTH_CONNECT is not granted
     */
    suspend fun pairedDevices(): List<BluetoothDeviceEntry>
}

/** Measures the download speed of one URL. */
interface NetworkSpeedTester {
    /**
     * Downloads [url] within [limits], following no redirect, under the download settings of the app (HTTP allowed,
     * unverified certificates, local network block).
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed the URL is invalid or not
     *   allowed, or no response came
     */
    suspend fun measure(
        url: String,
        limits: SpeedTestLimits,
    ): SpeedTestResult
}

/**
 * Hands a secret to an elevated command without writing it in the command line, which the server log and the shell
 * process list keep: the secret goes to a file of the folder the app shares with the elevated shell, and the command
 * reads it (the secret is then only in the arguments of the running command, visible to the shell user and root).
 */
interface ShellSecretFiles {
    /**
     * Writes [secret] to a new file the elevated shell can read.
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed the shared folder is not
     *   available or the file could not be written
     */
    fun write(secret: String): File

    /** Deletes [file]; a file already gone is fine. */
    fun delete(file: File)
}
