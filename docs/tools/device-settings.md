# Device settings

These ten tools read and write Android's own settings, turn the flashlight on and off, change the wallpaper and choose the default ringtone, notification sound and alarm. Everything they return that comes from the phone (setting values, command output, sound titles) carries the untrusted content warning; `android_set_flashlight` and `android_set_wallpaper` return a short confirmation without it.

| Tool | What it does | Access it needs |
|---|---|---|
| `android_get_setting` | Reads one setting | None; a key Android hides from apps is read through the elevated shell |
| `android_list_settings` | Lists one namespace, with a key filter and pages | None; through the elevated shell when Android refuses the list, or when asked |
| `android_put_setting` | Writes one setting and returns the value it replaced | `system`: Modify system settings (`WRITE_SETTINGS`); `secure` and `global`: `WRITE_SECURE_SETTINGS`; otherwise the elevated shell |
| `android_delete_setting` | Deletes one setting | The elevated shell |
| `android_set_flashlight` | Turns the flashlight on (optionally at a brightness level) or off | None |
| `android_get_flashlight_state` | Lists the flash units, their state and their brightness range | None |
| `android_set_wallpaper` | Sets the home screen, lock screen or both wallpapers from an image file or URL | None (`SET_WALLPAPER` is granted at install) |
| `android_list_ringtones` | Lists the sounds offered as ringtones, notification sounds or alarms | None |
| `android_get_default_ringtone` | Returns the default ringtone, notification sound or alarm | None |
| `android_set_default_ringtone` | Sets the default ringtone, notification sound or alarm, or silence | Modify system settings (`WRITE_SETTINGS`) |

"The elevated shell" is the one the [shell tools](shell.md) use with `elevated: true`: Shizuku or root, with elevation turned on in Settings, Shell, under the same blocklist, allowlist, approval and Server Log entries. Each elevated command runs `settings get`, `settings list`, `settings put` or `settings delete`, with the key and the value quoted so that no value can add a command, and the approval request names the setting.

## Granting the accesses once

The two write accesses are granted once from a computer, and stay until the app is uninstalled. The commands name the release build; a debug build is `com.danielealbano.androidremotecontrolmcp.gms.debug` or `com.danielealbano.androidremotecontrolmcp.foss.debug`, and the error messages always name the package of the build that runs.

| Access | Command |
|---|---|
| Modify system settings (`WRITE_SETTINGS`) | `adb shell appops set com.danielealbano.androidremotecontrolmcp WRITE_SETTINGS allow`, or Android Settings, Apps, Special app access, Modify system settings |
| `WRITE_SECURE_SETTINGS` | `adb shell pm grant com.danielealbano.androidremotecontrolmcp android.permission.WRITE_SECURE_SETTINGS` |

When an access is missing and the elevated shell cannot stand in for it, the call fails with permission denied, and the message names the command above together with the reason the elevated shell did not run.

## Settings

`namespace` is `system`, `secure` or `global`, and `key` is a settings key made of letters, digits and `_ . : -`, not starting with `-`, `.` or `:`, at most 255 characters (`screen_off_timeout`, `default_input_method`, `adb_enabled`).

`android_get_setting` takes `namespace` and `key`.

```json
{ "namespace": "system", "key": "screen_off_timeout" }
```

```json
{"namespace":"system","key":"screen_off_timeout","value":"30000","source":"api"}
```

`value` is `null` when the key holds no value (the elevated `settings get` prints `null` for that, so a value that is the text `null` reads as `null` too), and `source` says how it was read: `api`, or `elevated_shell` for a key Android hides from apps (from Android 12, the keys marked hidden in Android's code can only be read by the system).

`android_list_settings` lists one namespace sorted by key.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `namespace` | string | required | `system`, `secure` or `global` |
| `filter` | string | `""` | Only the keys containing this text, in any case |
| `offset` | integer | `0` | Matching keys to skip |
| `limit` | integer | `100` | Keys to return, 1 to 500 |
| `elevated` | boolean | `false` | Reads through the elevated shell (`settings list`), which shows every key |

```json
{"namespace":"secure","source":"api","complete":false,"note":"Android hides some keys from apps; use elevated: true to list every key","total":199,"offset":0,"has_more":true,"settings":[{"key":"accessibility_enabled","value":"1"}]}
```

A value longer than 300 characters is cut and marked `"value_truncated":true`; `android_get_setting` reads it whole. The list comes from Android's settings provider, which leaves out the keys Android hides from apps (on a Pixel 10 with Android 17, 199 of the 250 `secure` keys came back), so such a list is never `complete` and its `note` points to `elevated: true`. With `elevated: true`, or when the provider refuses or returns nothing, the list comes from the elevated shell and is `complete`, unless the command's output was longer than the Shell output limit, which its `note` then says.

`android_put_setting` takes `namespace`, `key` and `value` (text, at most 16,384 characters).

```json
{ "namespace": "system", "key": "screen_off_timeout", "value": "60000" }
```

```json
{"namespace":"system","key":"screen_off_timeout","value":"60000","previous_value_known":true,"previous_value":"30000","source":"api"}
```

It writes through Android's settings API when the app holds the access, and otherwise, or when Android refuses the key (apps may only write the public `system` keys), through the elevated shell. `previous_value` is the value before the write, to put back with another call; it is left out, with `previous_value_known` `false`, when Android hides the key from apps. A wrong value can break the phone or this app: writing `secure` `enabled_accessibility_services` without this app's service in it turns off the accessibility service every screen tool relies on.

`android_delete_setting` takes `namespace` and `key`, and always runs through the elevated shell, as Android has no public way for an app to delete a setting.

```json
{"namespace":"global","key":"my_test_key","deleted":true,"output":"Deleted 1 rows"}
```

`deleted` is `false` when the key did not exist, and `null` when the command printed something else, which `output` shows.

The elevated calls fail with permission denied when elevation is off, the command is blocked or the approval is refused, with an action failed error when the command cannot start or exits with an error, and with a timeout when it does not end within the Shell foreground wait.

## Flashlight

`android_set_flashlight` turns the torch of a camera flash on or off through Android's camera manager; no permission is needed.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `enabled` | boolean | required | `true` to turn on, `false` to turn off |
| `strength_level` | integer | none | Brightness from 1 to the torch's `max_strength_level`, only when turning on |
| `camera_id` | string | turning on: the first back flash; turning off: every flash | The camera whose flash to use |

```json
{ "enabled": true, "strength_level": 3 }
```

```text
Flashlight turned on (camera 0, strength 3 of 5)
```

A `strength_level` is refused on a torch whose brightness cannot be set (`max_strength_level` 1), out of range, or when turning off. The flash units come from the cameras' characteristics, never from the torch callback, and the tool remembers the last ones Android listed, so a moment when Android lists none (its camera service restarting) does not make the torch unreachable. Turning off is never refused for want of a listed flash: without `camera_id` it turns off every flash unit (every camera Android lists when it lists no flash unit), with `camera_id` it asks Android for that camera whatever the list says, and it fails only when Android refuses every camera it was asked for; the answer names each camera turned off (`Flashlight turned off (camera 0; camera 1)`). Turning on fails with an action failed error when Android lists no flash unit, or when it refuses the change because an app is using the camera or the camera is disabled. Android also turns the torch off by itself when an app opens the camera.

`android_get_flashlight_state` takes no arguments.

```json
{"torches":[{"camera_id":"0","lens_facing":"back","state":"on","strength_level":3,"max_strength_level":5,"default_strength_level":3}]}
```

`state` is `on`, `off`, `unavailable` (the camera is in use or disabled) or `unknown` (Android did not report it within one second), and `strength_level` is `null` on a torch with fixed brightness. The state is read from Android's torch callback, registered for the call only; the list is empty on a phone without flash.

## Wallpaper

`android_set_wallpaper` sets the wallpaper from an image, given either as a file in a storage location or as an HTTP(S) URL.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `url` | string | none | The HTTP(S) URL of the image |
| `location_id`, `path` | string | none | The image file, as for the [file tools](files.md) |
| `target` | string | `both` | `home`, `lock` or `both` |

```json
{ "url": "https://example.com/beach.jpg", "target": "home" }
```

```text
Wallpaper set on the home screen from a 1080x2400 image (523000 bytes)
```

Exactly one source is given: `url`, or `location_id` with `path`. A URL is downloaded the way `android_download_from_url` downloads, under the same settings (HTTP only when Allow HTTP Downloads is on, unverified certificates, Block Local Network Downloads, the download timeout) and the same file size limit, into a temporary file deleted afterwards; a file is read under the file size limit. The image must be one Android can decode (JPEG, PNG, WebP, HEIF...), checked before the wallpaper changes. The call fails with permission denied when a device policy forbids changing the wallpaper, and with an action failed error for a refused or failed download, an image Android cannot decode, or a phone without wallpapers.

## Ringtones

`type` is `ringtone`, `notification` or `alarm`.

`android_list_ringtones` takes `type` and an optional `name_query`, which keeps the titles containing it, in any case.

```json
{"type":"alarm","count":2,"ringtones":[{"title":"Bell","uri":"content://media/internal/audio/media/13?title=Bell&canonical=1"}]}
```

It lists what Android's ringtone manager offers: the phone's own sounds, and the sounds on shared storage when the app holds the Music and audio permission (`READ_MEDIA_AUDIO`).

`android_get_default_ringtone` takes `type`.

```json
{"type":"ringtone","silent":false,"uri":"content://media/internal/audio/media/34?title=Chime&canonical=1","title":"Chime"}
```

`android_set_default_ringtone` takes `type` and `uri`, a `content://` URI from `android_list_ringtones`, or `silent` for no sound, and returns the default read back, in the same form.

```json
{ "type": "notification", "uri": "silent" }
```

It needs Modify system settings, and fails with permission denied without it, naming the command that grants it. It fails with an action failed error when the URI is not an audio file the app can read, or when Android does not apply it (Android ignores a sound it cannot read without saying so, which the tool detects by reading the default back).
