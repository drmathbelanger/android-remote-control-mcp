package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.media.RingtoneManager

/** The kinds of sound a default can be set for, with Android's `RingtoneManager` types. */
enum class RingtoneType(
    val wireName: String,
    val androidType: Int,
) {
    RINGTONE("ringtone", RingtoneManager.TYPE_RINGTONE),
    NOTIFICATION("notification", RingtoneManager.TYPE_NOTIFICATION),
    ALARM("alarm", RingtoneManager.TYPE_ALARM),
    ;

    companion object {
        /** The type named [wireName], or null for any other name. */
        fun fromWireName(wireName: String): RingtoneType? = entries.firstOrNull { it.wireName == wireName }
    }
}

/** A sound: its [uri] and its [title] (null when Android could not tell it). */
data class RingtoneInfo(
    val uri: String,
    val title: String?,
)

/** The sounds Android offers as ringtones, notification sounds and alarms, and the defaults in use. */
interface RingtoneSettings {
    /** The sounds of [type] Android lists (the system sounds, and those on shared storage this app can read). */
    suspend fun list(type: RingtoneType): List<RingtoneInfo>

    /** The default sound of [type], or null when it is silent. */
    suspend fun getDefault(type: RingtoneType): RingtoneInfo?

    /**
     * Sets the default sound of [type] to the content URI [uri], or to silent for null, and returns the default read
     * back. Needs the Modify system settings access (`WRITE_SETTINGS`).
     *
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.PermissionDenied the app lacks the
     *   access, or cannot read [uri]
     * @throws com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.ActionFailed [uri] is not an audio file,
     *   or Android did not apply it
     */
    suspend fun setDefault(
        type: RingtoneType,
        uri: String?,
    ): RingtoneInfo?
}
