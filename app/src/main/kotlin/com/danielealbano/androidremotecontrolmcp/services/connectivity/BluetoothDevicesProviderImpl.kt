package com.danielealbano.androidremotecontrolmcp.services.connectivity

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** How long a profile proxy may take to bind before its profile is skipped. */
private const val PROFILE_PROXY_TIMEOUT_MS = 2_000L

/** The public profiles whose connected devices are listed. */
private val PROFILES =
    listOf(
        BluetoothProfile.HEADSET to "headset",
        BluetoothProfile.A2DP to "a2dp",
        BluetoothProfile.HEARING_AID to "hearing_aid",
        BluetoothProfile.LE_AUDIO to "le_audio",
        BluetoothProfile.HID_DEVICE to "hid_device",
    )

class BluetoothDevicesProviderImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : BluetoothDevicesProvider {
        override fun hasConnectPermission(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED

        override suspend fun pairedDevices(): List<BluetoothDeviceEntry> {
            if (!hasConnectPermission()) throw SecurityException("BLUETOOTH_CONNECT is not granted")
            val manager = context.getSystemService(BluetoothManager::class.java)
            val adapter = manager?.adapter
            val bonded = adapter?.bondedDevices.orEmpty()
            if (manager == null || adapter == null || bonded.isEmpty()) return emptyList()
            val connected = connectedByProfile(adapter)
            val gatt = manager.getConnectedDevices(BluetoothProfile.GATT).map { it.address }.toSet()
            return bonded.map { device -> entryOf(device, connected, gatt) }.sortedBy { it.name.orEmpty() }
        }

        private fun entryOf(
            device: BluetoothDevice,
            connectedByProfile: Map<String, Set<String>>,
            gatt: Set<String>,
        ): BluetoothDeviceEntry {
            val profiles = connectedByProfile.filterValues { device.address in it }.keys.toList()
            return BluetoothDeviceEntry(
                name = device.name,
                address = device.address,
                type = ConnectivityNames.deviceType(device.type),
                deviceClass = ConnectivityNames.deviceClass(device.bluetoothClass?.majorDeviceClass),
                connectedProfiles = if (device.address in gatt) profiles + "gatt" else profiles,
            )
        }

        private suspend fun connectedByProfile(adapter: BluetoothAdapter): Map<String, Set<String>> =
            coroutineScope {
                PROFILES
                    .map { (profile, name) -> async { name to connectedAddresses(adapter, profile) } }
                    .awaitAll()
                    .toMap()
            }

        // A proxy that binds after the timeout is closed as soon as it binds (its deferred is failed by then), so none
        // is leaked
        private suspend fun connectedAddresses(
            adapter: BluetoothAdapter,
            profile: Int,
        ): Set<String> {
            val bound = CompletableDeferred<BluetoothProfile>()
            val listener =
                ProfileListener { proxy ->
                    if (!bound.complete(proxy)) adapter.closeProfileProxy(profile, proxy)
                }
            val proxy =
                if (adapter.getProfileProxy(context, listener, profile)) {
                    withTimeoutOrNull(PROFILE_PROXY_TIMEOUT_MS) { bound.await() } ?: lateProxy(bound)
                } else {
                    null
                }
            if (proxy == null) return emptySet()
            return try {
                proxy.connectedDevices.map { it.address }.toSet()
            } finally {
                adapter.closeProfileProxy(profile, proxy)
            }
        }

        // The proxy bound between the timeout and now, or null once the deferred is failed for the listener to see
        private suspend fun lateProxy(bound: CompletableDeferred<BluetoothProfile>): BluetoothProfile? =
            if (bound.completeExceptionally(CancellationException("The profile proxy did not bind in time"))) {
                null
            } else {
                bound.await()
            }
    }

/** A profile service listener that hands the bound proxy to [onBound]. */
private class ProfileListener(
    private val onBound: (BluetoothProfile) -> Unit,
) : BluetoothProfile.ServiceListener {
    override fun onServiceConnected(
        profile: Int,
        proxy: BluetoothProfile,
    ) = onBound(proxy)

    override fun onServiceDisconnected(profile: Int) = Unit
}
