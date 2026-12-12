# Permissions

The server and the tools use the permissions below, where normal permissions are granted at install, while runtime permissions and special accesses need you to grant them, in Settings, Permissions or with [adb](headless-setup.md#grant-the-permissions), and every runtime permission is optional, since the app works without it and only the tools that depend on it stay off until it is granted.

| Permission | Type | Used for |
|---|---|---|
| Accessibility Service | Special access | Reading the screen, every action and the screenshots, which the app cannot work without |
| Notification Listener | Special access | Reading and acting on notifications with the notification tools |
| All files access (`MANAGE_EXTERNAL_STORAGE`) | Special access | The path tools of [storage and media](../tools/files-media.md), deleting photos and videos without Android's confirmation, and printing a file by its path |
| Usage access (`PACKAGE_USAGE_STATS`) | Special access | The usage time of `android_get_app_usage_stats` and the sizes of `android_get_app_details` |
| Install unknown apps (`REQUEST_INSTALL_PACKAGES`) | Special access | Installing an APK through Android's install dialog with `android_install_app` |
| Modify system settings (`WRITE_SETTINGS`) | Special access | The screen timeout, rotation and brightness of the [display tools](../tools/display.md), and the system settings and default sounds of the [device settings tools](../tools/device-settings.md) |
| Do Not Disturb access | Special access | Changing Do Not Disturb, silencing the ringer and muting the ring and notification volumes with the [audio tools](../tools/audio.md) |
| Alarms & reminders (`SCHEDULE_EXACT_ALARM`) | Special access | Exact times for the reminders and the scheduled actions of the [reminders tools](../tools/reminders.md), which `USE_EXACT_ALARM` also gives |
| Ongoing calls (`MANAGE_ONGOING_CALLS`) | Special access, adb only | The keypad tones, speakerphone, mute and call audio state of the [calls (advanced) tools](../tools/calls-advanced.md), through the app's call companion service, from the next call on |
| `WRITE_SECURE_SETTINGS` | Development, adb only | "Stay awake while charging" with `android_set_keep_screen_on`, and the secure and global settings written by `android_put_setting` and `android_delete_setting` |
| `READ_LOGS` | Development, adb only | `android_read_logcat` without the elevated shell |
| `INTERNET` | Normal | The HTTP and HTTPS server and the tunnels |
| `ACCESS_NETWORK_STATE` | Normal | Knowing whether the phone is connected |
| `FOREGROUND_SERVICE` | Normal | Running the server as a foreground service |
| `FOREGROUND_SERVICE_SPECIAL_USE` | Normal | The foreground service type of the server |
| `FOREGROUND_SERVICE_DATA_SYNC` | Normal | The foreground service type of the enrollment of the free tunnel |
| `RECEIVE_BOOT_COMPLETED` | Normal | Starting the server when the phone boots |
| `QUERY_ALL_PACKAGES` | Normal | Listing the installed apps for the app tools |
| `KILL_BACKGROUND_PROCESSES` | Normal | Stopping apps in the background with the app tools |
| `com.android.alarm.permission.SET_ALARM` | Normal | Setting alarms and timers in the clock app with the intent tools |
| `WAKE_LOCK` | Normal | Turning the screen on and keeping it on with the display tools |
| `TURN_SCREEN_ON` | Normal | Turning the screen on without the elevated shell, on Android 14 and later |
| `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Normal | The foreground service type of the screen recording |
| `FOREGROUND_SERVICE_MICROPHONE` | Normal | The foreground service type of the audio recording |
| `MODIFY_AUDIO_SETTINGS` | Normal | The volumes, the speakerphone and muting the call microphone, with the audio and calls (advanced) tools |
| `ACCESS_NOTIFICATION_POLICY` | Normal | Asking for the Do Not Disturb access |
| `VIBRATE` | Normal | `android_vibrate` |
| `SET_WALLPAPER` | Normal | `android_set_wallpaper` |
| `REQUEST_DELETE_PACKAGES` | Normal | Uninstalling an app through Android's confirmation with `android_uninstall_app` |
| `USE_EXACT_ALARM` | Normal | Exact times for the reminders and the scheduled actions, on Android 13 and later |
| `POST_NOTIFICATIONS` | Runtime | On Android 13 and later, the notifications of the foreground services, the OAuth approvals, the approvals of elevated shell commands, which are refused at once without it, and the alerts about app updates, Certificate Transparency and the status of the free tunnel |
| `CAMERA` | Runtime | The camera tools |
| `RECORD_AUDIO` | Runtime | The sound of the videos of the camera tools, and the audio recording tools |
| `ACCESS_FINE_LOCATION` | Runtime | The location tool |
| `ACCESS_COARSE_LOCATION` | Runtime | Approximate location |
| `READ_CONTACTS` | Runtime | The contacts tools, together with `WRITE_CONTACTS` |
| `WRITE_CONTACTS` | Runtime | The contacts tools, together with `READ_CONTACTS` |
| `READ_PHONE_STATE` | Runtime | The calls tools, together with the other four calls permissions |
| `CALL_PHONE` | Runtime | Placing calls with the calls tools |
| `ANSWER_PHONE_CALLS` | Runtime | Answering, rejecting and ending calls with the calls tools |
| `READ_CALL_LOG` | Runtime | The call log and the number of the caller, for the calls tools |
| `READ_PHONE_NUMBERS` | Runtime | The numbers of the SIMs themselves, for the calls tools |
| `READ_CALENDAR` | Runtime | The calendar tools, together with `WRITE_CALENDAR` |
| `WRITE_CALENDAR` | Runtime | The calendar tools, together with `READ_CALENDAR` |
| `READ_MEDIA_IMAGES` | Runtime | All the images in the built-in storage locations, on Android 13 and later |
| `READ_MEDIA_VIDEO` | Runtime | All the videos in the built-in storage locations, on Android 13 and later |
| `READ_MEDIA_AUDIO` | Runtime | All the audio in the built-in storage locations, on Android 13 and later |
| `READ_MEDIA_VISUAL_USER_SELECTED` | Runtime | The photos and videos you pick when Android 14 asks for limited access, in the built-in storage locations |
| `READ_SMS` | Runtime, restricted | Reading the conversations, SMS and MMS with the [SMS tools](../tools/sms.md) |
| `SEND_SMS` | Runtime, restricted | Sending SMS and MMS with the SMS tools |
| `RECEIVE_SMS` | Runtime, restricted | Waiting for an incoming SMS with `android_wait_for_sms` |
| `WRITE_CALL_LOG` | Runtime | Adding and deleting call log entries with the calls (advanced) tools |
| `BLUETOOTH_CONNECT` | Runtime | The paired Bluetooth devices of the [connectivity tools](../tools/connectivity.md) |
| `NEARBY_WIFI_DEVICES` | Runtime | The Wi-Fi scans of `android_scan_wifi_networks`, together with `ACCESS_FINE_LOCATION` |
| `ACCESS_MEDIA_LOCATION` | Runtime | The location of photos and videos, for searching the gallery near a point and in `android_get_media_details` |
| `ACTIVITY_RECOGNITION` | Runtime | The step counter of `android_get_step_count` and the step sensors of `android_read_sensor` |
| `BODY_SENSORS` | Runtime | The heart rate sensor of `android_read_sensor` |
| `android.permission.health.READ_<TYPE>` | Runtime, Health Connect | One per record type, plus `READ_HEALTH_DATA_IN_BACKGROUND` and `READ_HEALTH_DATA_HISTORY`, for the [Health Connect tools](../tools/accounts-health.md), granted on Health Connect's own screen, which `android_open_health_permissions` opens |
| `net.dinglisch.android.tasker.PERMISSION_RUN_TASKS` | Tasker's | Running and listing Tasker tasks with the [automation tools](../tools/keys-automation.md), once Tasker is installed and its Allow External Access preference is on |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Normal, GMS build only | Asking Android with a single dialog to leave the app out of battery optimization, so the server keeps running in the background, while the FOSS build opens the battery settings instead |
| `moe.shizuku.manager.permission.API_V23` | Runtime, Shizuku | Elevated shell commands through Shizuku, granted in Settings, Shell, Grant access or in the Shizuku app |

Some accesses cannot be granted at all, since Android keeps them for the apps that hold a role: only the default SMS app marks messages read and deletes them, only the default phone app and carrier apps reach the voicemails, and the blocked numbers belong to those apps and the default SMS app, although Android may also accept the `WRITE_SMS` app op the [calls (advanced)](../tools/calls-advanced.md) page shows, so those tools refuse and say why. The screen recording asks for Android's capture consent each time, and many device tools, which each tool page marks, need no permission but the elevated shell, so they run through Shizuku or `su` under the rules of the [shell tools](../tools/shell.md#elevation). [Headless setup](headless-setup.md#the-device-tools) gives the adb command of every access above.

Nothing is granted silently, since every sensitive permission needs an action of yours, while `su` access for elevated commands comes from your root manager, and storage locations beyond the built-in ones are added in Settings, Storage through the system file picker, which grants the app access to the folder you pick and nothing else.
