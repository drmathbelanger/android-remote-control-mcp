# Display and power

These seventeen tools turn the screen on and off, lock and unlock the device, read and change the display settings, record the screen and save a screenshot to a file. They are grouped under "Display & Power" in Settings, MCP Tools, where each one can be turned off.

| Tool | What it does | Access it needs |
|---|---|---|
| `android_wake_screen` | Turns the screen on (does not unlock) | none; the elevated shell only when Android ignores the app's wake lock |
| `android_sleep_screen` | Turns the screen off | the elevated shell; without it, locks the screen through accessibility instead |
| `android_lock_screen` | Locks the screen | the accessibility service |
| `android_get_screen_power_state` | Screen on, lock screen showing, device locked and secured, unlock PIN configured | none |
| `android_dismiss_keyguard` | Dismisses a lock screen that is not secured, or that Smart Lock keeps unlocked | none |
| `android_unlock_with_pin` | Types the PIN configured in the app on the lock screen and checks the device unlocked | the accessibility service and an unlock PIN configured in the app |
| `android_get_display_settings` | Screen timeout, auto-rotate and rotation, brightness, dark mode, stay-on settings | none |
| `android_set_screen_timeout` | Sets the delay before the screen turns off | `WRITE_SETTINGS`, granted once |
| `android_set_auto_rotate` | Turns auto-rotate on or off | `WRITE_SETTINGS`, granted once |
| `android_set_rotation` | Forces the rotation and turns auto-rotate off | `WRITE_SETTINGS`, granted once |
| `android_set_brightness` | Sets the brightness level and adaptive brightness | `WRITE_SETTINGS`, granted once |
| `android_set_dark_mode` | Sets the dark, light or automatic theme | the elevated shell |
| `android_set_keep_screen_on` | Keeps the screen on for a while, and/or turns on "stay awake while charging" | `WRITE_SECURE_SETTINGS`, granted once, for "stay awake while charging" |
| `android_save_screenshot` | Writes the current screenshot to a file of a storage location | the accessibility service and write access to the storage location |
| `android_start_screen_recording` | Records the screen to an MP4 file of a storage location | Android's screen capture consent, and write access to the storage location |
| `android_stop_screen_recording` | Stops the recording and returns its file, size and duration | none |
| `android_get_screen_recording_state` | The state of the current or last recording | none |

Tools marked "the elevated shell" run their command through Shizuku or root under the same rules as `android_shell_exec` with elevation: elevation must be turned on in Settings, Shell, and the command goes through the blocklist, the allowlist and the user's approval. See [Shell](shell.md).

## Granting access once over adb

```sh
# WRITE_SETTINGS: timeout, rotation, brightness
adb shell appops set <app-id> WRITE_SETTINGS allow
# WRITE_SECURE_SETTINGS: "stay awake while charging"
adb shell pm grant <app-id> android.permission.WRITE_SECURE_SETTINGS
# Screen capture consent, tried ahead of time (Android may still ask)
adb shell appops set <app-id> PROJECT_MEDIA allow
```

A missing access is reported as a permission denied error that names the command to run.

## Screen power and lock screen

`android_wake_screen`, `android_lock_screen`, `android_get_screen_power_state` and `android_unlock_with_pin` take no arguments. `android_sleep_screen` takes `lock_if_no_elevation` (boolean, default `true`): when there is no elevated shell, it locks the screen through accessibility, which turns the screen off on most devices, and says so; with `false` it fails instead. `android_dismiss_keyguard` takes `wait_ms` (500 to 15000, default 3000), how long it waits for Android's answer.

```json
{ "wait_ms": 3000 }
```

`android_dismiss_keyguard` starts a transparent activity that asks Android to dismiss the lock screen. When the lock screen is secured and no trust agent keeps the device unlocked, Android shows its PIN prompt instead and the tool fails, telling to use `android_unlock_with_pin`.

### The unlock PIN

`android_unlock_with_pin` turns the screen on, brings up the PIN pad (swiping up, then asking Android for the credential prompt when needed), types the PIN key by key with accessibility clicks, confirms it, and answers that the device is unlocked only once Android reports it unlocked. It reads the System UI PIN pad by the view ids of its keys (AOSP and Pixel), or by labels that are exactly a digit and its letters. A pattern or password lock cannot be unlocked by this tool, and the device PIN is never typed into the SIM PIN prompt.

A stored PIN that did not unlock the device (or was typed only in part) is not typed again until the device is seen unlocked or a PIN is saved again, since Android locks the device out after repeated failures; one call types at a time, and a second call made meanwhile fails at once.

The PIN never goes through a tool: no tool receives it, returns it or logs it. It is set in the app, in Settings, Unlock PIN, or over adb, and kept encrypted with a key of the Android keystore:

```sh
adb shell am broadcast -a com.danielealbano.androidremotecontrolmcp.ADB_CONFIGURE \
  -n <app-id>/com.danielealbano.androidremotecontrolmcp.services.mcp.AdbConfigReceiver \
  --es unlock_pin "123456"
# Remove it
adb shell am broadcast -a com.danielealbano.androidremotecontrolmcp.ADB_CONFIGURE \
  -n <app-id>/com.danielealbano.androidremotecontrolmcp.services.mcp.AdbConfigReceiver \
  --ez unlock_pin_clear true
```

Anyone who can use this connector can unlock the device once a PIN is configured.

## Display settings

`android_get_display_settings` returns, behind the untrusted content warning, `screen_off_timeout_ms`, `auto_rotate`, `rotation_degrees`, `brightness` (0 to 255) and `brightness_percent`, `auto_brightness`, `dark_mode` (`dark`, `light`, `auto` or `custom`) and `dark_active`, `stay_on_while_plugged_in`, `keep_screen_on_remaining_ms`, and whether this app may write the settings (`can_write_settings`, `can_write_secure_settings`).

| Tool | Arguments |
|---|---|
| `android_set_screen_timeout` | `timeout_seconds` (5 to 86400, required) |
| `android_set_auto_rotate` | `enabled` (boolean, required) |
| `android_set_rotation` | `rotation` (0, 90, 180 or 270 degrees clockwise, required); also turns auto-rotate off, and an app may still lock its own orientation |
| `android_set_brightness` | `level` (0 to 255) or `percent` (0 to 100), and/or `auto` (boolean); a level given without `auto` turns adaptive brightness off so that the level takes effect |
| `android_set_dark_mode` | `mode`: `dark`, `light` or `auto` (required), applied with `cmd uimode night` |
| `android_set_keep_screen_on` | `hold_seconds` (0 to 86400; 0 releases) and/or `while_plugged_in` (boolean); the hold keeps the screen on while it is on (it does not turn it on) for as long as the app runs |

```json
{ "level": 128 }
```

## Screenshot and screen recording

`android_save_screenshot` takes `location_id` and `path` (required), `format` (`png` or `jpeg`, default `png`) and `quality` (1 to 100, JPEG only, default 90). It writes the full-resolution screenshot, replacing an existing file, and returns its size; it does not return the image. With Privacy Mode on, the content Privacy Mode flags is masked as in `android_get_screen_state`.

```json
{ "location_id": "<location>", "path": "screenshots/screen.png" }
```

`android_start_screen_recording` takes `location_id` and `path` (required), `max_duration_seconds` (1 to 3600, default 300) and `max_dimension` (320 to 2560, default 1280: the longest side of the video). It records video only (H.264 in MP4, 30 frames per second) through Android's screen capture, which shows a consent dialog each time unless consent was granted ahead. The tool returns at once: `recording` when consent came, or `awaiting_consent` while the dialog waits for someone to approve it on the device (the touch tools can tap its start button). The screen must be on: Android captures no frame while it is off, so when the screen is off at the start the answer begins with a warning to turn it on with `android_wake_screen` and start again, since a recording that ends without any frame fails. The recording stops with `android_stop_screen_recording`, by itself after the maximum duration, or when the user stops the capture from the system. A notification shows while it records.

The three recording tools answer the recording state as JSON: `state` (`idle`, `awaiting_consent`, `recording`, `finished` or `failed`), `location_id`, `path`, `width`, `height`, `elapsed_ms` while recording, `duration_ms` and `size_bytes` once finished, and `error` when it failed. A recording that fails leaves no unplayable file behind: its file is deleted once the recording had opened it for writing, or when it was an empty file created for this recording, while a file that already had content and was never opened (consent refused or cancelled) is left as it was; when the deletion fails, `error` says where the file was left so that it can be removed with `android_delete_file`.
