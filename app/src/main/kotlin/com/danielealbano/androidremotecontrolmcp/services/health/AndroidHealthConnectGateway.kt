package com.danielealbano.androidremotecontrolmcp.services.health

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.health.connect.HealthConnectManager
import android.os.Build
import androidx.annotation.RequiresApi
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

// HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS, kept as text so the class is not touched below Android 14
private const val ACTION_MANAGE_HEALTH_PERMISSIONS = "android.health.connect.action.MANAGE_HEALTH_PERMISSIONS"

private const val GRANTED = PackageManager.PERMISSION_GRANTED

/**
 * [HealthConnectGateway] over the framework's `HealthConnectManager`, which exists from Android 14 (API 34): below it
 * every read throws [HealthConnectFailure.NotAvailable] before any Health Connect class is used.
 */
class AndroidHealthConnectGateway
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : HealthConnectGateway {
        override val sdkInt: Int get() = Build.VERSION.SDK_INT

        override val packageName: String get() = context.packageName

        override fun isAvailable(): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                managerOrNull() != null

        override fun isGranted(permission: String): Boolean = context.checkSelfPermission(permission) == GRANTED

        override suspend fun readRecords(query: HealthReadQuery): HealthRecordPage {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) throw HealthConnectFailure.NotAvailable()
            return FrameworkHealthRecords.read(manager(), query, ZoneId.systemDefault())
        }

        override suspend fun aggregate(
            type: HealthRecordType,
            firstDay: LocalDate,
            lastDay: LocalDate,
        ): List<HealthMetricValue> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) throw HealthConnectFailure.NotAvailable()
            return FrameworkHealthMetrics.total(manager(), type, firstDay, lastDay)
        }

        override suspend fun aggregateByDay(
            type: HealthRecordType,
            firstDay: LocalDate,
            lastDay: LocalDate,
        ): List<HealthDayTotals> {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) throw HealthConnectFailure.NotAvailable()
            return FrameworkHealthMetrics.byDay(manager(), type, firstDay, lastDay)
        }

        override fun openPermissionScreen(): Boolean {
            val intent =
                Intent(ACTION_MANAGE_HEALTH_PERMISSIONS)
                    .putExtra(Intent.EXTRA_PACKAGE_NAME, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try {
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }

        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        private fun managerOrNull(): HealthConnectManager? = context.getSystemService(HealthConnectManager::class.java)

        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        private fun manager(): HealthConnectManager = managerOrNull() ?: throw HealthConnectFailure.NotAvailable()
    }
