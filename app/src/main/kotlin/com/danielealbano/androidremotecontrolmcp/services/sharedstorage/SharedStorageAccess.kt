package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

/**
 * A mounted shared storage volume of the current user: its primary storage (`/storage/emulated/<user>`) or a
 * removable card (`/storage/<id>`).
 *
 * @property path The absolute path of the volume's root.
 * @property description The name Android gives the volume, such as "Internal shared storage" or "SD card".
 * @property primary Whether it is the primary shared storage.
 * @property removable Whether it is a removable card.
 * @property readOnly Whether the volume is mounted read-only.
 */
data class SharedStorageVolume(
    val path: String,
    val description: String,
    val primary: Boolean,
    val removable: Boolean,
    val readOnly: Boolean,
)

/** Whether the app holds All files access, and where shared storage is. */
interface SharedStorageAccess {
    /** The package name of the app, which the adb commands of the errors name. */
    val packageName: String

    /** True when All files access (`MANAGE_EXTERNAL_STORAGE`) is granted to the app. */
    fun isAllFilesAccessGranted(): Boolean

    /** The mounted shared storage volumes of the current user. */
    fun volumes(): List<SharedStorageVolume>
}

/** The app op of All files access. */
private const val APP_OP = "MANAGE_EXTERNAL_STORAGE"

/** The adb command that grants All files access to [packageName]. */
fun allFilesAccessGrantCommand(packageName: String): String = "adb shell appops set $packageName $APP_OP allow"

/** The error of a tool that needs All files access while it is not granted, naming how to grant it. */
fun allFilesAccessMissingMessage(packageName: String): String =
    "All files access is not granted. Grant it with: ${allFilesAccessGrantCommand(packageName)} " +
        "(or on the device: Settings > Apps > Special app access > All files access)."
