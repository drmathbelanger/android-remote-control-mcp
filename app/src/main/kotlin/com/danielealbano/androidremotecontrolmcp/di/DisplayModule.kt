package com.danielealbano.androidremotecontrolmcp.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.danielealbano.androidremotecontrolmcp.data.repository.KeystoreUnlockPinCipher
import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinCipher
import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStore
import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStoreImpl
import com.danielealbano.androidremotecontrolmcp.services.display.AccessibilityLockScreenPad
import com.danielealbano.androidremotecontrolmcp.services.display.DisplaySettingsController
import com.danielealbano.androidremotecontrolmcp.services.display.DisplaySettingsControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.display.DocumentRecordingFileRemover
import com.danielealbano.androidremotecontrolmcp.services.display.KeyguardController
import com.danielealbano.androidremotecontrolmcp.services.display.KeyguardControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.display.LockScreenPad
import com.danielealbano.androidremotecontrolmcp.services.display.PinUnlocker
import com.danielealbano.androidremotecontrolmcp.services.display.PinUnlockerImpl
import com.danielealbano.androidremotecontrolmcp.services.display.RecordingFileRemover
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenPowerController
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenPowerControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingController
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenRecordingControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenshotFileWriter
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenshotFileWriterImpl
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenshotPrivacyMasker
import com.danielealbano.androidremotecontrolmcp.services.display.ScreenshotPrivacyMaskerImpl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

/** Qualifier for the dedicated Preferences DataStore holding the encrypted unlock PIN. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UnlockPinDataStore

/** The dedicated Preferences DataStore of the encrypted unlock PIN, apart from the settings (and their export). */
private val Context.unlockPinDataStore: DataStore<Preferences> by preferencesDataStore(name = "unlock_pin")

/** Bindings of the display and power tools' services. */
@Module
@InstallIn(SingletonComponent::class)
abstract class DisplayModule {
    @Binds
    @Singleton
    abstract fun bindScreenPowerController(impl: ScreenPowerControllerImpl): ScreenPowerController

    @Binds
    abstract fun bindDisplaySettingsController(impl: DisplaySettingsControllerImpl): DisplaySettingsController

    @Binds
    abstract fun bindKeyguardController(impl: KeyguardControllerImpl): KeyguardController

    @Binds
    abstract fun bindLockScreenPad(impl: AccessibilityLockScreenPad): LockScreenPad

    @Binds
    @Singleton
    abstract fun bindPinUnlocker(impl: PinUnlockerImpl): PinUnlocker

    @Binds
    abstract fun bindUnlockPinCipher(impl: KeystoreUnlockPinCipher): UnlockPinCipher

    @Binds
    @Singleton
    abstract fun bindUnlockPinStore(impl: UnlockPinStoreImpl): UnlockPinStore

    @Binds
    abstract fun bindScreenshotFileWriter(impl: ScreenshotFileWriterImpl): ScreenshotFileWriter

    @Binds
    abstract fun bindScreenshotPrivacyMasker(impl: ScreenshotPrivacyMaskerImpl): ScreenshotPrivacyMasker

    @Binds
    abstract fun bindScreenRecordingController(impl: ScreenRecordingControllerImpl): ScreenRecordingController

    @Binds
    abstract fun bindRecordingFileRemover(impl: DocumentRecordingFileRemover): RecordingFileRemover
}

/** Provides the dedicated DataStore of the encrypted unlock PIN. */
@Module
@InstallIn(SingletonComponent::class)
object DisplayDataModule {
    @Provides
    @Singleton
    @UnlockPinDataStore
    fun provideUnlockPinDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = context.unlockPinDataStore
}
