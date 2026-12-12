package com.danielealbano.androidremotecontrolmcp.services.audio

import android.app.NotificationManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** [AudioController] on [AudioManager] and [NotificationManager]. */
class AudioControllerImpl
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : AudioController {
        private val audioManager: AudioManager get() = context.getSystemService(AudioManager::class.java)

        private val notificationManager: NotificationManager
            get() = context.getSystemService(NotificationManager::class.java)

        override fun state(): AudioState {
            val audio = audioManager
            return AudioState(
                streams = AudioStream.entries.map { streamVolume(it) },
                ringerMode = RingerMode.fromValue(audio.ringerMode),
                dnd = dndState(),
                musicActive = audio.isMusicActive,
                audioMode = AUDIO_MODE_NAMES[audio.mode] ?: UNKNOWN,
                volumeFixed = audio.isVolumeFixed,
                outputs =
                    audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map {
                        AudioOutput(outputTypeName(it.type), it.productName?.toString())
                    },
            )
        }

        override fun streamVolume(stream: AudioStream): StreamVolume {
            val audio = audioManager
            val type = stream.streamType
            return StreamVolume(
                stream = stream,
                current = audio.getStreamVolume(type),
                min = audio.getStreamMinVolume(type),
                max = audio.getStreamMaxVolume(type),
                muted = audio.isStreamMute(type),
            )
        }

        override fun setVolume(
            stream: AudioStream,
            index: Int,
            showUi: Boolean,
        ): StreamVolume {
            requireAdjustable()
            dndGuarded { audioManager.setStreamVolume(stream.streamType, index, uiFlags(showUi)) }
            return streamVolume(stream)
        }

        override fun adjustVolume(
            stream: AudioStream,
            direction: VolumeDirection,
            steps: Int,
            showUi: Boolean,
        ): StreamVolume {
            requireAdjustable()
            val stepped = direction == VolumeDirection.RAISE || direction == VolumeDirection.LOWER
            val times = if (stepped) steps else 1
            dndGuarded {
                repeat(times) {
                    audioManager.adjustStreamVolume(stream.streamType, direction.adjustment, uiFlags(showUi))
                }
            }
            return streamVolume(stream)
        }

        override fun setRingerMode(mode: RingerMode): RingerMode? {
            dndGuarded { audioManager.ringerMode = mode.value }
            return RingerMode.fromValue(audioManager.ringerMode)
        }

        override fun dndState(): DndState {
            val notifications = notificationManager
            return DndState(
                mode = DndMode.fromFilter(notifications.currentInterruptionFilter),
                accessGranted = notifications.isNotificationPolicyAccessGranted,
            )
        }

        override fun setDnd(mode: DndMode): DndState {
            if (!notificationManager.isNotificationPolicyAccessGranted) {
                throw McpToolException.PermissionDenied(dndAccessMessage(context.packageName))
            }
            dndGuarded { notificationManager.setInterruptionFilter(mode.filter) }
            return dndState()
        }

        private fun requireAdjustable() {
            if (audioManager.isVolumeFixed) {
                throw McpToolException.ActionFailed("This device has a fixed volume: Android lets no app change it")
            }
        }

        /** Runs [block], turning Android's refusal to touch Do Not Disturb into a PermissionDenied naming the fix. */
        private inline fun dndGuarded(block: () -> Unit) {
            try {
                block()
            } catch (e: SecurityException) {
                throw McpToolException.PermissionDenied(dndAccessMessage(context.packageName), e)
            }
        }

        private companion object {
            const val UNKNOWN = "unknown"

            val AUDIO_MODE_NAMES =
                mapOf(
                    AudioManager.MODE_NORMAL to "normal",
                    AudioManager.MODE_RINGTONE to "ringtone",
                    AudioManager.MODE_IN_CALL to "in_call",
                    AudioManager.MODE_IN_COMMUNICATION to "in_communication",
                    AudioManager.MODE_CALL_SCREENING to "call_screening",
                    AudioManager.MODE_CALL_REDIRECT to "call_redirect",
                    AudioManager.MODE_COMMUNICATION_REDIRECT to "communication_redirect",
                )

            val OUTPUT_TYPE_NAMES =
                mapOf(
                    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE to "builtin_earpiece",
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to "builtin_speaker",
                    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE to "builtin_speaker_safe",
                    AudioDeviceInfo.TYPE_WIRED_HEADSET to "wired_headset",
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES to "wired_headphones",
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to "bluetooth_a2dp",
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO to "bluetooth_sco",
                    AudioDeviceInfo.TYPE_BLE_HEADSET to "ble_headset",
                    AudioDeviceInfo.TYPE_BLE_SPEAKER to "ble_speaker",
                    AudioDeviceInfo.TYPE_BLE_BROADCAST to "ble_broadcast",
                    AudioDeviceInfo.TYPE_HEARING_AID to "hearing_aid",
                    AudioDeviceInfo.TYPE_USB_DEVICE to "usb_device",
                    AudioDeviceInfo.TYPE_USB_HEADSET to "usb_headset",
                    AudioDeviceInfo.TYPE_USB_ACCESSORY to "usb_accessory",
                    AudioDeviceInfo.TYPE_HDMI to "hdmi",
                    AudioDeviceInfo.TYPE_HDMI_ARC to "hdmi_arc",
                    AudioDeviceInfo.TYPE_HDMI_EARC to "hdmi_earc",
                    AudioDeviceInfo.TYPE_LINE_ANALOG to "line_analog",
                    AudioDeviceInfo.TYPE_LINE_DIGITAL to "line_digital",
                    AudioDeviceInfo.TYPE_DOCK to "dock",
                    AudioDeviceInfo.TYPE_REMOTE_SUBMIX to "remote_submix",
                    AudioDeviceInfo.TYPE_TELEPHONY to "telephony",
                )

            fun outputTypeName(type: Int): String = OUTPUT_TYPE_NAMES[type] ?: "type_$type"

            fun uiFlags(showUi: Boolean): Int = if (showUi) AudioManager.FLAG_SHOW_UI else 0

            fun dndAccessMessage(packageName: String): String =
                "Do Not Disturb access is not granted to this app: grant it with " +
                    "'adb shell cmd notification allow_dnd $packageName' or in Android Settings, " +
                    "Notifications, Do Not Disturb access"
        }
    }
