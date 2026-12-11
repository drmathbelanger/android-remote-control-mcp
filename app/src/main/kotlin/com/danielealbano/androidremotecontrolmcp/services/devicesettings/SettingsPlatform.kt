package com.danielealbano.androidremotecontrolmcp.services.devicesettings

/** The three namespaces of Android's settings, with the name the tools and the `settings` command use. */
enum class SettingsNamespace(
    val key: String,
) {
    SYSTEM("system"),
    SECURE("secure"),
    GLOBAL("global"),
    ;

    companion object {
        /** The namespace named [key], or null for any other name. */
        fun fromKey(key: String): SettingsNamespace? = entries.firstOrNull { it.key == key }
    }
}

/** One setting: its key and its value, null when the key holds no value. */
data class SettingEntry(
    val key: String,
    val value: String?,
)

/**
 * The calls the device settings tools make to Android's settings without elevation. Each call may throw
 * [SecurityException] (and a write [IllegalArgumentException]) when Android refuses it to this app.
 */
interface SettingsPlatform {
    /** This app's package name, as the adb commands that grant it access name it. */
    val packageName: String

    /** The value of [key] in [namespace], or null when it holds none. */
    fun getString(
        namespace: SettingsNamespace,
        key: String,
    ): String?

    /** Writes [value] to [key] in [namespace]; false when Android did not store it. */
    fun putString(
        namespace: SettingsNamespace,
        key: String,
        value: String,
    ): Boolean

    /** Every key of [namespace] with its value, read from the settings provider, or null when it returned nothing. */
    fun queryAll(namespace: SettingsNamespace): List<SettingEntry>?

    /** True when this app holds the Modify system settings access (`WRITE_SETTINGS`). */
    fun canWriteSystemSettings(): Boolean

    /** True when this app holds `WRITE_SECURE_SETTINGS`, which only adb can grant. */
    fun canWriteSecureSettings(): Boolean
}
