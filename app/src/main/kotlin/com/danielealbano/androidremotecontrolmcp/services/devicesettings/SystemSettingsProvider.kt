package com.danielealbano.androidremotecontrolmcp.services.devicesettings

/** How a setting was read or written: through Android's settings API, or through the elevated `settings` command. */
enum class SettingSource(
    val wireName: String,
) {
    API("api"),
    ELEVATED_SHELL("elevated_shell"),
}

/** A setting read: its [value] (null when the key holds none) and where it came from. */
data class SettingRead(
    val value: String?,
    val source: SettingSource,
)

/**
 * A namespace listed, sorted by key. [complete] is true only for a full elevated listing: a listing through the
 * settings provider may miss the keys Android hides from apps, and an elevated one is cut at the Shell output limit.
 */
data class SettingsListing(
    val entries: List<SettingEntry>,
    val source: SettingSource,
    val complete: Boolean,
)

/** A setting written; [previous] is the value before the write, or null when it could not be read. */
data class SettingWrite(
    val previous: SettingRead?,
    val source: SettingSource,
)

/** A setting deleted: [deletedRows] as the `settings` command reported it (null when not reported). */
data class SettingDeletion(
    val deletedRows: Int?,
    val output: String,
)

/**
 * Android's settings (`system`, `secure`, `global`) as the device settings tools read and write them: through
 * Android's settings API first, and through the elevated `settings` command when Android refuses the API to this app.
 * Every elevated call throws what the elevated command runner throws, its message saying first why the API was not
 * enough.
 */
interface SystemSettingsProvider {
    /** Reads [key] of [namespace]; a key Android hides from apps is read through the elevated shell. */
    suspend fun get(
        namespace: SettingsNamespace,
        key: String,
    ): SettingRead

    /** Lists [namespace] from the settings provider, or through the elevated shell when [elevated] or refused. */
    suspend fun list(
        namespace: SettingsNamespace,
        elevated: Boolean,
    ): SettingsListing

    /** Writes [value] to [key] of [namespace], through the elevated shell when the app lacks the access. */
    suspend fun put(
        namespace: SettingsNamespace,
        key: String,
        value: String,
    ): SettingWrite

    /** Deletes [key] of [namespace] through the elevated shell (Android has no public API for it). */
    suspend fun delete(
        namespace: SettingsNamespace,
        key: String,
    ): SettingDeletion
}
