package com.danielealbano.androidremotecontrolmcp.services.appadmin

/** A permission an app requests, and whether it is granted. */
data class AppPermissionState(
    val name: String,
    val granted: Boolean,
)

/** The storage an app uses, from `StorageStatsManager`. */
data class AppSizes(
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
)

/** What `PackageManager` says about an installed app. Times are epoch milliseconds. */
data class AppDetails(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val versionCode: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val installer: String?,
    val state: AppState,
    val targetSdk: Int,
    val minSdk: Int,
    val permissions: List<AppPermissionState>,
    /** Null when usage access is not granted to this app (other apps' sizes need it). */
    val sizes: AppSizes?,
)

/** The state flags of an installed app. */
data class AppState(
    val enabledSetting: String,
    val enabled: Boolean,
    val system: Boolean,
    val suspended: Boolean,
    val stopped: Boolean,
    val uid: Int,
)

/** The time spent in one app over a period, from `UsageStatsManager`. Times are epoch milliseconds. */
data class AppUsage(
    val packageName: String,
    val foregroundMs: Long,
    val visibleMs: Long,
    val lastUsed: Long,
)

/** Reads installed apps, their usage and the default apps, through public APIs only. */
interface AppPackageInfo {
    /** This app's own package. */
    val ownPackageName: String

    /** The Android user this app runs as, for the `--user` of elevated commands. */
    val userId: Int

    /** The details of [packageName], or null when it is not installed. */
    suspend fun details(packageName: String): AppDetails?

    /** The label of [packageName], or null when it is not installed. */
    fun label(packageName: String): String?

    /** Whether the user gave this app usage access (`GET_USAGE_STATS` app op). */
    fun hasUsageAccess(): Boolean

    /** The apps used between [beginMs] and [endMs]; empty without usage access. */
    suspend fun usage(
        beginMs: Long,
        endMs: Long,
    ): List<AppUsage>

    /**
     * The holders of the roles readable without elevation, keyed by short role name (browser, dialer, sms, home);
     * null when no app holds the role.
     */
    fun publicDefaultApps(): Map<String, String?>
}
