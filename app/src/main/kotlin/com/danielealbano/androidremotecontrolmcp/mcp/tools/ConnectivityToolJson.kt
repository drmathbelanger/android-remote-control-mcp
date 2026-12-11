package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.connectivity.ActiveNetworkInfo
import com.danielealbano.androidremotecontrolmcp.services.connectivity.BluetoothDeviceEntry
import com.danielealbano.androidremotecontrolmcp.services.connectivity.CellularInfo
import com.danielealbano.androidremotecontrolmcp.services.connectivity.NetworkSnapshot
import com.danielealbano.androidremotecontrolmcp.services.connectivity.Radio
import com.danielealbano.androidremotecontrolmcp.services.connectivity.SpeedTestResult
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiConnectionInfo
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiScanEntry
import com.danielealbano.androidremotecontrolmcp.services.connectivity.WifiScanOutcome
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.round

private const val BITS_PER_BYTE = 8.0
private const val BITS_PER_MEGABIT = 1_000_000.0
private const val MILLIS_PER_SECOND = 1_000.0
private const val HUNDRED = 100.0

/** A saved Wi-Fi network, as `cmd wifi list-networks` prints it. */
internal data class SavedWifiNetwork(
    val networkId: Int,
    val ssid: String,
    val security: String,
)

/** The JSON results of the connectivity tools. */
internal object ConnectivityToolJson {
    private val RADIO_KEYS =
        mapOf(
            Radio.WIFI to "wifi_enabled",
            Radio.BLUETOOTH to "bluetooth_enabled",
            Radio.MOBILE_DATA to "mobile_data_enabled",
            Radio.AIRPLANE_MODE to "airplane_mode",
            Radio.NFC to "nfc_enabled",
            Radio.LOCATION to "location_enabled",
        )

    fun networkState(
        snapshot: NetworkSnapshot,
        hasFineLocation: Boolean,
    ): JsonObject =
        buildJsonObject {
            put("active_network", snapshot.active?.let(::activeNetwork) ?: JsonNull)
            put("wifi", snapshot.wifi?.let { wifi(it, hiddenReason(hasFineLocation, snapshot)) } ?: JsonNull)
            put("cellular", snapshot.cellular?.let(::cellular) ?: JsonNull)
            RADIO_KEYS.forEach { (radio, key) -> put(key, snapshot.radios[radio]) }
            put("hotspot_enabled", JsonNull)
        }

    private fun activeNetwork(active: ActiveNetworkInfo): JsonObject =
        buildJsonObject {
            put("transports", strings(active.transports))
            put("validated", active.validated)
            put("metered", active.metered)
            put("vpn", "vpn" in active.transports)
            put("interface", active.interfaceName)
            put("ip_addresses", strings(active.addresses))
            put("dns_servers", strings(active.dnsServers))
            put("private_dns_server", active.privateDnsServer)
            put("estimated_downlink_kbps", active.downlinkKbps)
            put("estimated_uplink_kbps", active.uplinkKbps)
        }

    private fun wifi(
        wifi: WifiConnectionInfo,
        hiddenReason: String?,
    ): JsonObject =
        buildJsonObject {
            put("ssid", wifi.ssid)
            put("bssid", wifi.bssid)
            if (wifi.ssid == null && hiddenReason != null) put("ssid_hidden_reason", hiddenReason)
            put("rssi_dbm", wifi.rssiDbm)
            put("frequency_mhz", wifi.frequencyMhz)
            put("link_speed_mbps", wifi.linkSpeedMbps)
            put("standard", wifi.standard)
        }

    private fun cellular(cellular: CellularInfo): JsonObject =
        buildJsonObject {
            put("operator", cellular.operatorName)
            put("sim_operator", cellular.simOperatorName)
            put("network_type", cellular.networkType)
            put("roaming", cellular.roaming)
            put("sim_state", cellular.simState)
        }

    fun scan(
        outcome: WifiScanOutcome,
        limit: Int,
        locationEnabled: Boolean?,
    ): JsonObject =
        buildJsonObject {
            put("fresh", outcome.fresh)
            put("scan_started", outcome.scanStarted)
            put("location_enabled", locationEnabled)
            put("count", outcome.networks.size)
            putJsonArray("networks") { outcome.networks.take(limit).forEach { add(scanEntry(it)) } }
        }

    private fun scanEntry(entry: WifiScanEntry): JsonObject =
        buildJsonObject {
            put("ssid", entry.ssid)
            put("bssid", entry.bssid)
            put("rssi_dbm", entry.rssiDbm)
            put("frequency_mhz", entry.frequencyMhz)
            put("security", strings(entry.security))
            put("standard", entry.standard)
            put("age_ms", entry.ageMs)
        }

    fun savedNetworks(networks: List<SavedWifiNetwork>): JsonObject =
        buildJsonObject {
            putJsonArray("networks") {
                networks.forEach { network ->
                    add(
                        buildJsonObject {
                            put("network_id", network.networkId)
                            put("ssid", network.ssid)
                            put("security", network.security)
                        },
                    )
                }
            }
        }

    fun bluetoothDevices(
        enabled: Boolean?,
        devices: List<BluetoothDeviceEntry>,
    ): JsonObject =
        buildJsonObject {
            put("bluetooth_enabled", enabled)
            putJsonArray("devices") { devices.forEach { add(bluetoothDevice(it)) } }
        }

    private fun bluetoothDevice(device: BluetoothDeviceEntry): JsonObject =
        buildJsonObject {
            put("name", device.name)
            put("address", device.address)
            put("type", device.type)
            put("device_class", device.deviceClass)
            put("connected", device.connected)
            put("connected_profiles", strings(device.connectedProfiles))
        }

    fun speedTest(
        url: String,
        result: SpeedTestResult,
        active: ActiveNetworkInfo?,
    ): JsonObject =
        buildJsonObject {
            put("url", url)
            put("http_status", result.httpStatus)
            put("bytes", result.bytes)
            put("time_to_first_byte_ms", result.firstByteMillis)
            put("transfer_ms", result.transferMillis)
            put("download_mbps", megabitsPerSecond(result.bytes, result.transferMillis))
            put("stopped_by", result.stoppedBy)
            putJsonObject("estimated_link") {
                put("transports", strings(active?.transports.orEmpty()))
                put("downlink_kbps", active?.downlinkKbps)
                put("uplink_kbps", active?.uplinkKbps)
            }
        }
}

/** The rate of [bytes] in [millis], in megabits per second rounded to 2 decimals; null when no time passed. */
internal fun megabitsPerSecond(
    bytes: Long,
    millis: Long,
): Double? {
    if (millis <= 0L) return null
    val mbps = bytes * BITS_PER_BYTE / BITS_PER_MEGABIT / (millis / MILLIS_PER_SECOND)
    return round(mbps * HUNDRED) / HUNDRED
}

private fun strings(values: List<String>): JsonArray = JsonArray(values.map { JsonPrimitive(it) })

/** Why Android hides the network name, when the app can tell. */
private fun hiddenReason(
    hasFineLocation: Boolean,
    snapshot: NetworkSnapshot,
): String? =
    when {
        !hasFineLocation -> "ACCESS_FINE_LOCATION is not granted"
        snapshot.radios[Radio.LOCATION] == false -> "location is off"
        else -> null
    }
