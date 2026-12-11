package com.danielealbano.androidremotecontrolmcp.services.display

import android.Manifest
import android.app.UiModeManager
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.provider.Settings
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private const val TAG = "MCP:DisplaySettings"

/** [DisplaySettingsController] over `Settings.System`, `Settings.Global` and [UiModeManager]. */
class DisplaySettingsControllerImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : DisplaySettingsController {
        private val resolver: ContentResolver
            get() = context.contentResolver

        override fun snapshot(): DisplaySettingsSnapshot =
            DisplaySettingsSnapshot(
                screenOffTimeoutMs = systemInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT),
                autoRotate = systemInt(resolver, Settings.System.ACCELEROMETER_ROTATION)?.let { it != 0 },
                userRotation = systemInt(resolver, Settings.System.USER_ROTATION),
                brightness = systemInt(resolver, Settings.System.SCREEN_BRIGHTNESS),
                autoBrightness =
                    systemInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE)?.let {
                        it == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                    },
                nightMode = context.getSystemService(UiModeManager::class.java).nightMode,
                darkActive =
                    (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES,
                stayOnWhilePluggedIn =
                    Settings.Global.getString(resolver, Settings.Global.STAY_ON_WHILE_PLUGGED_IN)?.toIntOrNull(),
                canWriteSettings = canWriteSystemSettings(),
                canWriteSecureSettings = canWriteSecureSettings(),
            )

        override fun packageName(): String = context.packageName

        override fun canWriteSystemSettings(): Boolean = Settings.System.canWrite(context)

        override fun canWriteSecureSettings(): Boolean =
            context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
                PackageManager.PERMISSION_GRANTED

        override fun setScreenOffTimeout(timeoutMs: Int): Boolean =
            putSystemInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, timeoutMs)

        override fun setAutoRotate(enabled: Boolean): Boolean =
            putSystemInt(resolver, Settings.System.ACCELEROMETER_ROTATION, if (enabled) 1 else 0)

        override fun setUserRotation(rotation: Int): Boolean =
            putSystemInt(resolver, Settings.System.USER_ROTATION, rotation)

        override fun setBrightness(level: Int): Boolean =
            putSystemInt(resolver, Settings.System.SCREEN_BRIGHTNESS, level)

        override fun setAutoBrightness(enabled: Boolean): Boolean =
            putSystemInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (enabled) {
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                } else {
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                },
            )

        override fun setStayOnWhilePluggedIn(mask: Int): Boolean =
            try {
                Settings.Global.putInt(resolver, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, mask)
            } catch (e: SecurityException) {
                Log.w(TAG, "Writing ${Settings.Global.STAY_ON_WHILE_PLUGGED_IN} refused", e)
                false
            }
    }

private fun systemInt(
    resolver: ContentResolver,
    key: String,
): Int? = Settings.System.getString(resolver, key)?.toIntOrNull()

private fun putSystemInt(
    resolver: ContentResolver,
    key: String,
    value: Int,
): Boolean =
    try {
        Settings.System.putInt(resolver, key, value)
    } catch (e: SecurityException) {
        Log.w(TAG, "Writing $key refused", e)
        false
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "Writing $key rejected", e)
        false
    }
