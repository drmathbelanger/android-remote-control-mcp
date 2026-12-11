package com.danielealbano.androidremotecontrolmcp.services.connectivity

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

private const val TAG = "MCP:ConnectivityState"

/** How long [ConnectivityStateProviderImpl.wifiConnection] waits for Android to report the Wi-Fi network. */
private const val WIFI_REPORT_TIMEOUT_MS = 1_000L

/** The BSSID Android reports when it hides the real one. */
private const val HIDDEN_BSSID = "02:00:00:00:00:00"

private val TRANSPORTS =
    listOf(
        NetworkCapabilities.TRANSPORT_WIFI to "wifi",
        NetworkCapabilities.TRANSPORT_CELLULAR to "cellular",
        NetworkCapabilities.TRANSPORT_ETHERNET to "ethernet",
        NetworkCapabilities.TRANSPORT_VPN to "vpn",
        NetworkCapabilities.TRANSPORT_BLUETOOTH to "bluetooth",
        NetworkCapabilities.TRANSPORT_USB to "usb",
    )

private val RADIO_FEATURES =
    mapOf(
        Radio.WIFI to PackageManager.FEATURE_WIFI,
        Radio.BLUETOOTH to PackageManager.FEATURE_BLUETOOTH,
        Radio.MOBILE_DATA to PackageManager.FEATURE_TELEPHONY_DATA,
        Radio.NFC to PackageManager.FEATURE_NFC,
    )

class ConnectivityStateProviderImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : ConnectivityStateProvider {
        override val packageName: String get() = context.packageName

        private val connectivity: ConnectivityManager?
            get() = context.getSystemService(ConnectivityManager::class.java)

        private val telephony: TelephonyManager?
            get() = context.getSystemService(TelephonyManager::class.java)

        override suspend fun snapshot(): NetworkSnapshot =
            NetworkSnapshot(
                active = activeNetwork(),
                wifi = wifiConnection(),
                cellular = cellular(),
                radios = Radio.entries.associateWith { radioState(it) },
            )

        override fun isSupported(radio: Radio): Boolean {
            val feature = RADIO_FEATURES[radio] ?: return true
            return context.packageManager.hasSystemFeature(feature)
        }

        override fun radioState(radio: Radio): Boolean? =
            try {
                if (isSupported(radio)) readRadio(radio) else null
            } catch (e: SecurityException) {
                Log.w(TAG, "The state of $radio cannot be read", e)
                null
            }

        private fun readRadio(radio: Radio): Boolean? =
            when (radio) {
                Radio.WIFI -> context.getSystemService(WifiManager::class.java)?.isWifiEnabled
                Radio.BLUETOOTH -> context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled
                Radio.MOBILE_DATA -> telephony?.isDataEnabled
                Radio.AIRPLANE_MODE -> isAirplaneModeOn()
                Radio.NFC -> NfcAdapter.getDefaultAdapter(context)?.isEnabled
                Radio.LOCATION -> context.getSystemService(LocationManager::class.java)?.isLocationEnabled
            }

        private fun isAirplaneModeOn(): Boolean {
            val setting = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0)
            return setting == 1
        }

        override fun hasFineLocation(): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        // A callback with FLAG_INCLUDE_LOCATION_INFO is the only non-deprecated way to get the SSID: the WifiInfo of
        // getNetworkCapabilities() always has it hidden. Android reports a connected Wi-Fi network right after the
        // registration, so the wait ends at once when there is one, and after the timeout when there is none.
        override suspend fun wifiConnection(): WifiConnectionInfo? {
            val manager = connectivity
            if (manager == null || radioState(Radio.WIFI) != true) return null
            val reported = CompletableDeferred<WifiInfo>()
            val callback = WifiInfoCallback { reported.complete(it) }
            val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            manager.registerNetworkCallback(request, callback)
            return try {
                withTimeoutOrNull(WIFI_REPORT_TIMEOUT_MS) { reported.await() }?.let(::wifiInfoOf)
            } finally {
                manager.unregisterNetworkCallback(callback)
            }
        }

        private fun wifiInfoOf(info: WifiInfo): WifiConnectionInfo =
            WifiConnectionInfo(
                ssid = info.ssid?.takeIf { it != WifiManager.UNKNOWN_SSID }?.removeSurrounding("\""),
                bssid = info.bssid?.takeIf { it != HIDDEN_BSSID },
                rssiDbm = info.rssi,
                frequencyMhz = info.frequency,
                linkSpeedMbps = info.linkSpeed,
                standard = ConnectivityNames.wifiStandard(info.wifiStandard),
            )

        override fun activeNetwork(): ActiveNetworkInfo? {
            val manager = connectivity ?: return null
            val network = manager.activeNetwork
            val caps = network?.let { manager.getNetworkCapabilities(it) }
            return if (network == null || caps == null) {
                null
            } else {
                NetworkInfoReaders.activeNetwork(caps, manager.getLinkProperties(network))
            }
        }

        private fun cellular(): CellularInfo? {
            val manager = telephony
            val hasTelephony = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
            return if (manager == null || !hasTelephony) null else NetworkInfoReaders.cellular(manager)
        }
    }

/** Turns what the Android managers report into the connectivity models. */
private object NetworkInfoReaders {
    fun activeNetwork(
        caps: NetworkCapabilities,
        link: LinkProperties?,
    ): ActiveNetworkInfo =
        ActiveNetworkInfo(
            transports = TRANSPORTS.filter { caps.hasTransport(it.first) }.map { it.second },
            validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            interfaceName = link?.interfaceName,
            addresses = link?.linkAddresses.orEmpty().map { it.toString() },
            dnsServers = link?.dnsServers.orEmpty().mapNotNull { it.hostAddress },
            privateDnsServer = link?.privateDnsServerName,
            downlinkKbps = caps.linkDownstreamBandwidthKbps,
            uplinkKbps = caps.linkUpstreamBandwidthKbps,
        )

    fun cellular(manager: TelephonyManager): CellularInfo =
        CellularInfo(
            operatorName = manager.networkOperatorName?.takeIf { it.isNotEmpty() },
            simOperatorName = manager.simOperatorName?.takeIf { it.isNotEmpty() },
            networkType = dataNetworkType(manager),
            roaming = manager.isNetworkRoaming,
            simState = ConnectivityNames.simState(manager.simState),
        )

    private fun dataNetworkType(manager: TelephonyManager): String? =
        try {
            ConnectivityNames.networkType(manager.dataNetworkType)
        } catch (e: SecurityException) {
            Log.d(TAG, "The data network type needs READ_PHONE_STATE", e)
            null
        }
}

/** The network callback of [ConnectivityStateProviderImpl.wifiConnection], asking Android for the location fields. */
private class WifiInfoCallback(
    private val onWifiInfo: (WifiInfo) -> Unit,
) : ConnectivityManager.NetworkCallback(ConnectivityManager.NetworkCallback.FLAG_INCLUDE_LOCATION_INFO) {
    override fun onCapabilitiesChanged(
        network: Network,
        networkCapabilities: NetworkCapabilities,
    ) {
        (networkCapabilities.transportInfo as? WifiInfo)?.let(onWifiInfo)
    }
}
