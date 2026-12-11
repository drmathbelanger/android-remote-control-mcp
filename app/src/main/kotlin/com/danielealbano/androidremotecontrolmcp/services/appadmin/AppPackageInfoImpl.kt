package com.danielealbano.androidremotecontrolmcp.services.appadmin

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.core.content.pm.PackageInfoCompat
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/** The uids of one Android user span this range (AOSP `UserHandle.PER_USER_RANGE`). */
private const val PER_USER_RANGE = 100_000

/** The package of Android's app chooser, which resolves an intent that has no default app. */
private const val CHOOSER_PACKAGE = "android"
private const val BROWSER_PROBE_URL = "https://example.com"

/** [AppPackageInfo] over `PackageManager`, `StorageStatsManager`, `UsageStatsManager` and the role APIs. */
class AppPackageInfoImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : AppPackageInfo {
        private val packageManager: PackageManager get() = context.packageManager

        override val ownPackageName: String get() = context.packageName

        override val userId: Int get() = Process.myUid() / PER_USER_RANGE

        override suspend fun details(packageName: String): AppDetails? =
            withContext(ioDispatcher) {
                packageInfo(packageName)?.let { info -> info.applicationInfo?.let { app -> toDetails(info, app) } }
            }

        override fun label(packageName: String): String? =
            packageInfo(packageName)?.applicationInfo?.let { packageManager.getApplicationLabel(it).toString() }

        override fun hasUsageAccess(): Boolean {
            val appOps = context.getSystemService(AppOpsManager::class.java)
            val mode =
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            val permission = context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS)
            return if (mode == AppOpsManager.MODE_DEFAULT) {
                permission == PackageManager.PERMISSION_GRANTED
            } else {
                mode == AppOpsManager.MODE_ALLOWED
            }
        }

        override suspend fun usage(
            beginMs: Long,
            endMs: Long,
        ): List<AppUsage> =
            withContext(ioDispatcher) {
                val usageStats = context.getSystemService(UsageStatsManager::class.java)
                usageStats.queryAndAggregateUsageStats(beginMs, endMs).values.map { stats ->
                    AppUsage(stats.packageName, stats.totalTimeInForeground, stats.totalTimeVisible, stats.lastTimeUsed)
                }
            }

        override fun publicDefaultApps(): Map<String, String?> {
            val browser = Intent(Intent.ACTION_VIEW, Uri.parse(BROWSER_PROBE_URL))
            val home = Intent(Intent.ACTION_MAIN)
            return mapOf(
                "browser" to resolvedPackage(browser.addCategory(Intent.CATEGORY_BROWSABLE)),
                "dialer" to context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage,
                "sms" to Telephony.Sms.getDefaultSmsPackage(context),
                "home" to resolvedPackage(home.addCategory(Intent.CATEGORY_HOME)),
            )
        }

        private fun toDetails(
            info: PackageInfo,
            app: ApplicationInfo,
        ): AppDetails =
            AppDetails(
                packageName = info.packageName,
                label = packageManager.getApplicationLabel(app).toString(),
                versionName = info.versionName,
                versionCode = PackageInfoCompat.getLongVersionCode(info),
                firstInstallTime = info.firstInstallTime,
                lastUpdateTime = info.lastUpdateTime,
                installer = installer(info.packageName),
                state = app.appState(packageManager.getApplicationEnabledSetting(info.packageName)),
                targetSdk = app.targetSdkVersion,
                minSdk = app.minSdkVersion,
                permissions = info.permissionStates(),
                sizes = sizes(app),
            )

        private fun packageInfo(packageName: String): PackageInfo? =
            try {
                val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                packageManager.getPackageInfo(packageName, flags)
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }

        private fun installer(packageName: String): String? =
            try {
                packageManager.getInstallSourceInfo(packageName).installingPackageName
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }

        private fun sizes(app: ApplicationInfo): AppSizes? =
            try {
                val stats =
                    context
                        .getSystemService(StorageStatsManager::class.java)
                        .queryStatsForPackage(app.storageUuid, app.packageName, Process.myUserHandle())
                AppSizes(stats.appBytes, stats.dataBytes, stats.cacheBytes)
            } catch (_: SecurityException) {
                null
            } catch (_: IOException) {
                null
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }

        private fun resolvedPackage(intent: Intent): String? {
            val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            val packageName = packageManager.resolveActivity(intent, flags)?.activityInfo?.packageName
            return packageName?.takeUnless { it == CHOOSER_PACKAGE }
        }
    }
