package com.danielealbano.androidremotecontrolmcp.services.appadmin

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager

private val ENABLED_SETTING_NAMES =
    mapOf(
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT to "default",
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED to "enabled",
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED to "disabled",
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER to "disabled_user",
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED to "disabled_until_used",
    )

/** The app's enabled setting as a name (`default`, `enabled`, `disabled`, `disabled_user`, `disabled_until_used`). */
internal fun enabledSettingName(setting: Int): String = ENABLED_SETTING_NAMES[setting] ?: "unknown"

/** Each requested permission with whether it is granted. */
internal fun PackageInfo.permissionStates(): List<AppPermissionState> {
    val names = requestedPermissions.orEmpty()
    val flags = requestedPermissionsFlags ?: IntArray(names.size)
    return names.mapIndexed { index, name ->
        AppPermissionState(name, (flags[index] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0)
    }
}

/** The state flags of the app, with its enabled setting [enabledSetting] already read. */
internal fun ApplicationInfo.appState(enabledSetting: Int): AppState =
    AppState(
        enabledSetting = enabledSettingName(enabledSetting),
        enabled = enabled,
        system = (flags and ApplicationInfo.FLAG_SYSTEM) != 0,
        suspended = (flags and ApplicationInfo.FLAG_SUSPENDED) != 0,
        stopped = (flags and ApplicationInfo.FLAG_STOPPED) != 0,
        uid = uid,
    )
