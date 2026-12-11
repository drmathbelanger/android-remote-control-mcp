package com.danielealbano.androidremotecontrolmcp.services.connectivity

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.telephony.TelephonyManager

/** The names the connectivity tools give to Android's integer constants. */
internal object ConnectivityNames {
    private const val UNKNOWN = "unknown"

    private val NETWORK_TYPES =
        mapOf(
            TelephonyManager.NETWORK_TYPE_GPRS to "gprs",
            TelephonyManager.NETWORK_TYPE_EDGE to "edge",
            TelephonyManager.NETWORK_TYPE_UMTS to "umts",
            TelephonyManager.NETWORK_TYPE_HSDPA to "hsdpa",
            TelephonyManager.NETWORK_TYPE_HSUPA to "hsupa",
            TelephonyManager.NETWORK_TYPE_HSPA to "hspa",
            TelephonyManager.NETWORK_TYPE_LTE to "lte",
            TelephonyManager.NETWORK_TYPE_HSPAP to "hspap",
            TelephonyManager.NETWORK_TYPE_GSM to "gsm",
            TelephonyManager.NETWORK_TYPE_TD_SCDMA to "td_scdma",
            TelephonyManager.NETWORK_TYPE_IWLAN to "iwlan",
            TelephonyManager.NETWORK_TYPE_NR to "nr",
        )

    private val SIM_STATES =
        mapOf(
            TelephonyManager.SIM_STATE_ABSENT to "absent",
            TelephonyManager.SIM_STATE_PIN_REQUIRED to "pin_required",
            TelephonyManager.SIM_STATE_PUK_REQUIRED to "puk_required",
            TelephonyManager.SIM_STATE_NETWORK_LOCKED to "network_locked",
            TelephonyManager.SIM_STATE_READY to "ready",
            TelephonyManager.SIM_STATE_NOT_READY to "not_ready",
            TelephonyManager.SIM_STATE_PERM_DISABLED to "disabled",
            TelephonyManager.SIM_STATE_CARD_IO_ERROR to "card_error",
            TelephonyManager.SIM_STATE_CARD_RESTRICTED to "card_restricted",
        )

    private val WIFI_STANDARDS =
        mapOf(
            ScanResult.WIFI_STANDARD_LEGACY to "legacy",
            ScanResult.WIFI_STANDARD_11N to "11n",
            ScanResult.WIFI_STANDARD_11AC to "11ac",
            ScanResult.WIFI_STANDARD_11AX to "11ax",
            ScanResult.WIFI_STANDARD_11AD to "11ad",
            ScanResult.WIFI_STANDARD_11BE to "11be",
        )

    private val SECURITY_TYPES =
        mapOf(
            WifiInfo.SECURITY_TYPE_OPEN to "open",
            WifiInfo.SECURITY_TYPE_WEP to "wep",
            WifiInfo.SECURITY_TYPE_PSK to "psk",
            WifiInfo.SECURITY_TYPE_EAP to "eap",
            WifiInfo.SECURITY_TYPE_SAE to "sae",
            WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT to "eap_wpa3_enterprise_192",
            WifiInfo.SECURITY_TYPE_OWE to "owe",
            WifiInfo.SECURITY_TYPE_WAPI_PSK to "wapi_psk",
            WifiInfo.SECURITY_TYPE_WAPI_CERT to "wapi_cert",
            WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE to "eap_wpa3_enterprise",
            WifiInfo.SECURITY_TYPE_PASSPOINT_R1_R2 to "passpoint_r1_r2",
            WifiInfo.SECURITY_TYPE_PASSPOINT_R3 to "passpoint_r3",
            WifiInfo.SECURITY_TYPE_DPP to "dpp",
        )

    private val DEVICE_TYPES =
        mapOf(
            BluetoothDevice.DEVICE_TYPE_CLASSIC to "classic",
            BluetoothDevice.DEVICE_TYPE_LE to "le",
            BluetoothDevice.DEVICE_TYPE_DUAL to "dual",
        )

    private val DEVICE_CLASSES =
        mapOf(
            BluetoothClass.Device.Major.AUDIO_VIDEO to "audio_video",
            BluetoothClass.Device.Major.COMPUTER to "computer",
            BluetoothClass.Device.Major.HEALTH to "health",
            BluetoothClass.Device.Major.IMAGING to "imaging",
            BluetoothClass.Device.Major.MISC to "misc",
            BluetoothClass.Device.Major.NETWORKING to "networking",
            BluetoothClass.Device.Major.PERIPHERAL to "peripheral",
            BluetoothClass.Device.Major.PHONE to "phone",
            BluetoothClass.Device.Major.TOY to "toy",
            BluetoothClass.Device.Major.UNCATEGORIZED to "uncategorized",
            BluetoothClass.Device.Major.WEARABLE to "wearable",
        )

    fun networkType(type: Int): String = NETWORK_TYPES[type] ?: UNKNOWN

    fun simState(state: Int): String = SIM_STATES[state] ?: UNKNOWN

    fun wifiStandard(standard: Int): String = WIFI_STANDARDS[standard] ?: UNKNOWN

    fun securityType(type: Int): String = SECURITY_TYPES[type] ?: UNKNOWN

    fun deviceType(type: Int): String = DEVICE_TYPES[type] ?: UNKNOWN

    fun deviceClass(majorClass: Int?): String = majorClass?.let { DEVICE_CLASSES[it] } ?: UNKNOWN
}
