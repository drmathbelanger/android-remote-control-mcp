package com.danielealbano.androidremotecontrolmcp.services.connectivity

/** A radio or system switch that the connectivity tools read and change. */
enum class Radio {
    WIFI,
    BLUETOOTH,
    MOBILE_DATA,
    AIRPLANE_MODE,
    NFC,
    LOCATION,
}

/**
 * The network Android uses by default.
 *
 * @property transports the transports it runs on (`wifi`, `cellular`, `ethernet`, `vpn`, `bluetooth`, `usb`)
 * @property validated Android checked it reaches the internet
 * @property metered Android counts its traffic as metered
 * @property interfaceName the network interface, e.g. `wlan0`
 * @property addresses the IP addresses with their prefix length, e.g. `192.168.1.20/24`
 * @property dnsServers the DNS servers
 * @property privateDnsServer the private DNS host name, when one is set
 * @property downlinkKbps the downlink bandwidth Android estimates for the link, in kbps
 * @property uplinkKbps the uplink bandwidth Android estimates for the link, in kbps
 */
data class ActiveNetworkInfo(
    val transports: List<String>,
    val validated: Boolean,
    val metered: Boolean,
    val interfaceName: String?,
    val addresses: List<String>,
    val dnsServers: List<String>,
    val privateDnsServer: String?,
    val downlinkKbps: Int,
    val uplinkKbps: Int,
)

/**
 * The Wi-Fi connection. [ssid] and [bssid] are null when Android hides them, which it does without location access.
 *
 * @property standard the Wi-Fi standard, e.g. `11ax`
 */
data class WifiConnectionInfo(
    val ssid: String?,
    val bssid: String?,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val linkSpeedMbps: Int,
    val standard: String,
)

/**
 * The cellular side of the device.
 *
 * @property networkType the radio technology of the data connection (`lte`, `nr`…), null without READ_PHONE_STATE
 * @property simState the SIM state, e.g. `ready` or `absent`
 */
data class CellularInfo(
    val operatorName: String?,
    val simOperatorName: String?,
    val networkType: String?,
    val roaming: Boolean,
    val simState: String,
)

/**
 * The state of the network side of the device.
 *
 * @property active the default network, null when there is none
 * @property wifi the Wi-Fi connection, null when Wi-Fi is not connected
 * @property cellular the cellular side, null on a device without telephony
 * @property radios each [Radio], null when the device lacks it or Android does not tell
 */
data class NetworkSnapshot(
    val active: ActiveNetworkInfo?,
    val wifi: WifiConnectionInfo?,
    val cellular: CellularInfo?,
    val radios: Map<Radio, Boolean?>,
)

/**
 * One network seen by a Wi-Fi scan.
 *
 * @property ssid the network name, empty for a hidden network
 * @property security the security types it offers, e.g. `psk`, `sae`
 * @property ageMs how long ago Android last saw it
 */
data class WifiScanEntry(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val security: List<String>,
    val standard: String,
    val ageMs: Long,
)

/**
 * The result of a Wi-Fi scan.
 *
 * @property fresh the networks come from a scan that ended during this call
 * @property scanStarted Android accepted to start a scan (it throttles them)
 */
data class WifiScanOutcome(
    val networks: List<WifiScanEntry>,
    val fresh: Boolean,
    val scanStarted: Boolean,
)

/**
 * A paired Bluetooth device.
 *
 * @property type `classic`, `le`, `dual` or `unknown`
 * @property deviceClass the major device class, e.g. `audio_video`, `phone`
 * @property connectedProfiles the profiles it is connected on, e.g. `a2dp`, `headset`, `gatt`
 */
data class BluetoothDeviceEntry(
    val name: String?,
    val address: String,
    val type: String,
    val deviceClass: String,
    val connectedProfiles: List<String>,
) {
    val connected: Boolean get() = connectedProfiles.isNotEmpty()
}

/**
 * The limits of a speed test.
 *
 * @property maxBytes the download stops once this many bytes arrived
 * @property maxMillis the download stops after this long
 */
data class SpeedTestLimits(
    val maxBytes: Long,
    val maxMillis: Long,
)

/**
 * The result of a speed test.
 *
 * @property httpStatus the status the server answered
 * @property bytes the bytes received
 * @property firstByteMillis the time from the request to the response headers
 * @property transferMillis the time spent receiving the body
 * @property stoppedBy `complete`, `size_limit`, `time_limit`, or `http_status` when the status was not a success
 */
data class SpeedTestResult(
    val httpStatus: Int,
    val bytes: Long,
    val firstByteMillis: Long,
    val transferMillis: Long,
    val stoppedBy: String,
)
