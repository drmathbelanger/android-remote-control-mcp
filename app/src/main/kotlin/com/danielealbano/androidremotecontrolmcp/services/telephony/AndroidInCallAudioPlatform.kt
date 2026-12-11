package com.danielealbano.androidremotecontrolmcp.services.telephony

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** [InCallAudioPlatform] over `AudioManager`'s communication device API (Android 12 and later). */
class AndroidInCallAudioPlatform
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : InCallAudioPlatform {
        private val audio: AudioManager get() = context.getSystemService(AudioManager::class.java)

        override suspend fun snapshot(): CallAudioSnapshot =
            withContext(ioDispatcher) {
                val manager = audio
                CallAudioSnapshot(
                    mode = manager.mode,
                    microphoneMuted = manager.isMicrophoneMute,
                    communicationDevice = manager.communicationDevice?.type,
                    availableDevices = manager.availableCommunicationDevices.map { it.type },
                )
            }

        override suspend fun requestSpeaker(on: Boolean): Boolean =
            withContext(ioDispatcher) {
                val manager = audio
                if (on) {
                    val speaker =
                        manager.availableCommunicationDevices.firstOrNull {
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                        }
                    speaker != null && manager.setCommunicationDevice(speaker)
                } else {
                    manager.clearCommunicationDevice()
                    true
                }
            }

        override suspend fun setMicrophoneMute(muted: Boolean) =
            withContext(ioDispatcher) {
                audio.isMicrophoneMute = muted
            }
    }
