package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.devicesettings.AndroidSettingsPlatform
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.RingtoneSettings
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.RingtoneSettingsImpl
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SettingsPlatform
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SystemSettingsProvider
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.SystemSettingsProviderImpl
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.TorchController
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.TorchControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.WallpaperSetter
import com.danielealbano.androidremotecontrolmcp.services.devicesettings.WallpaperSetterImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** The services behind the device settings tools (Android settings, flashlight, wallpaper, ringtones). */
@Module
@InstallIn(SingletonComponent::class)
abstract class DeviceSettingsModule {
    @Binds
    abstract fun bindSettingsPlatform(impl: AndroidSettingsPlatform): SettingsPlatform

    @Binds
    abstract fun bindSystemSettingsProvider(impl: SystemSettingsProviderImpl): SystemSettingsProvider

    /** One instance, so the flash units it last listed stay known while Android lists none for a moment. */
    @Binds
    @Singleton
    abstract fun bindTorchController(impl: TorchControllerImpl): TorchController

    @Binds
    abstract fun bindWallpaperSetter(impl: WallpaperSetterImpl): WallpaperSetter

    @Binds
    abstract fun bindRingtoneSettings(impl: RingtoneSettingsImpl): RingtoneSettings
}
