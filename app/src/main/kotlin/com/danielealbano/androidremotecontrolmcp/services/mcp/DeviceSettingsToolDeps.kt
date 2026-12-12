package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.services.devicesettings.RingtoneSettings
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SystemSettingsProvider
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.TorchController
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.WallpaperSetter
import javax.inject.Inject

/** What the device settings tools act through: Android's settings, the flashlight, the wallpaper and ringtones. */
class DeviceSettingsToolDeps
    @Inject
    constructor(
        val systemSettings: SystemSettingsProvider,
        val torchController: TorchController,
        val wallpaperSetter: WallpaperSetter,
        val ringtoneSettings: RingtoneSettings,
    )
