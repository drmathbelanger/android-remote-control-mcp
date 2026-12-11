package com.danielealbano.androidremotecontrolmcp.services.connectivity

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

private const val MICROS_PER_MILLI = 1_000L

/**
 * The permissions Android needs for scan results: NEARBY_WIFI_DEVICES (Android 13+), and ACCESS_FINE_LOCATION because
 * the manifest does not declare NEARBY_WIFI_DEVICES with `neverForLocation`.
 */
private val SCAN_PERMISSIONS =
    listOf(Manifest.permission.NEARBY_WIFI_DEVICES, Manifest.permission.ACCESS_FINE_LOCATION)

class WifiScannerImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : WifiScanner {
        override fun missingPermissions(): List<String> =
            SCAN_PERMISSIONS.filter {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }

        override suspend fun scan(
            fresh: Boolean,
            timeoutMs: Long,
        ): WifiScanOutcome {
            val manager =
                context.getSystemService(WifiManager::class.java)
                    ?: return WifiScanOutcome(emptyList(), fresh = false, scanStarted = false)
            val (started, updated) = if (fresh) requestScan(manager, timeoutMs) else (false to false)
            val nowMicros = SystemClock.elapsedRealtime() * MICROS_PER_MILLI
            val networks = manager.scanResults.map { entryOf(it, nowMicros) }.sortedByDescending { it.rssiDbm }
            return WifiScanOutcome(networks, fresh = updated, scanStarted = started)
        }

        // Returns whether Android started the scan, and whether new results arrived within the timeout
        private suspend fun requestScan(
            manager: WifiManager,
            timeoutMs: Long,
        ): Pair<Boolean, Boolean> {
            val arrived = CompletableDeferred<Boolean>()
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        receiverContext: Context,
                        intent: Intent,
                    ) {
                        arrived.complete(intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false))
                    }
                }
            val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            return try {
                // WifiManager.startScan() is deprecated since API 28 with NO replacement: Android offers no other way
                // to trigger a scan, only the passive results. Same reasoning as WifiEventListener.
                @Suppress("DEPRECATION")
                val started = manager.startScan()
                val updated = started && withTimeoutOrNull(timeoutMs) { arrived.await() } == true
                started to updated
            } finally {
                context.unregisterReceiver(receiver)
            }
        }

        // WifiSsid.toString() quotes a UTF-8 name and leaves a non-UTF-8 one in hex; a hidden network has none
        private fun ssidOf(result: ScanResult): String =
            result.wifiSsid
                ?.toString()
                ?.removeSurrounding("\"")
                .orEmpty()

        private fun entryOf(
            result: ScanResult,
            nowMicros: Long,
        ): WifiScanEntry =
            WifiScanEntry(
                ssid = ssidOf(result),
                bssid = result.BSSID.orEmpty(),
                rssiDbm = result.level,
                frequencyMhz = result.frequency,
                security = result.securityTypes.map { ConnectivityNames.securityType(it) },
                standard = ConnectivityNames.wifiStandard(result.wifiStandard),
                ageMs = ((nowMicros - result.timestamp) / MICROS_PER_MILLI).coerceAtLeast(0L),
            )
    }
