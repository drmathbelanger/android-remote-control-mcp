# App administration

These tools install, remove and manage other apps: their data, state, permissions, app ops, usage time, default apps and shortcuts. They work by package id, such as `com.example.app`, which `android_list_apps` returns. Most of them run one elevated command, through Shizuku or root, under the same rules as `android_shell_exec` with `elevated: true`: elevated commands must be allowed in the app's Shell settings, the command can be refused by the blocklist, and unless it is auto-allowed or allowlisted the user approves it on the phone. An elevated command that cannot run returns permission denied with the reason, and one that fails returns an action failed error with the start of its output.

Uninstalling this app, clearing its data, force-stopping, disabling, hiding or suspending it, and revoking one of its permissions are refused: each would stop the MCP server and cut remote access to the phone.

## `android_install_app`

Installs or updates an app from an APK, downloaded from `url` with the settings of `android_download_from_url` (HTTP and local network switches, timeout and file size limit), or read from an authorized storage location. With `method: "elevated"` the APK is written to the shell scratch folder, copied by the elevated shell to `/data/local/tmp`, installed with `pm install -r` and the copy deleted, whatever the outcome. With `method: "system_dialog"` no elevation is used: Android shows its install confirmation on the screen, someone must accept it on the phone, and the app needs the "Install unknown apps" access (`adb shell appops set <app package> REQUEST_INSTALL_PACKAGES allow`). Split APKs (`.apks`, `.xapk`) are not supported. Updating this app itself restarts the MCP server, so the call does not return.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `url` | string | | HTTP(S) URL of the APK |
| `location_id` | string | | The authorized storage location holding the APK |
| `path` | string | | Relative path of the APK in that location |
| `method` | string | `elevated` | `elevated` or `system_dialog` |
| `timeout_seconds` | integer | `120` | With `system_dialog`: seconds to wait for the confirmation, 10 to 600 |

```json
{ "url": "https://example.com/app.apk" }
```

```json
{"installed":"com.example.app","version_name":"1.2.3","version_code":42,"size_bytes":1234567,"method":"elevated"}
```

Give either `url`, or both `location_id` and `path`. A file Android cannot parse as an APK, a download over the size limit and a failed install return action failed errors; a confirmation nobody accepts in time returns a timeout error and the install is abandoned.

## `android_uninstall_app`

Uninstalls an app for all users. `keep_data` keeps its data and cache for a later reinstall (`pm uninstall -k`, elevated only). System apps cannot be uninstalled: disable them with `android_set_app_enabled`. With `method: "system_dialog"` Android asks for confirmation on the screen.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `package_id` | string | | The package id of the app |
| `keep_data` | boolean | `false` | Keep the app's data and cache |
| `method` | string | `elevated` | `elevated` or `system_dialog` |
| `timeout_seconds` | integer | `120` | With `system_dialog`: seconds to wait for the confirmation, 10 to 600 |

## `android_get_app_details`

Returns an installed app's version, install and update times, installer, enabled setting, state flags (enabled, system, suspended, stopped), uid, SDK levels, granted and denied permissions, and its app, data and cache sizes. Sizes need usage access for this app (`adb shell appops set <app package> GET_USAGE_STATS allow`); without it `sizes_unavailable` says so. No elevation.

```json
{ "package_id": "com.example.app" }
```

## `android_clear_app_data` and `android_clear_app_cache`

`android_clear_app_data` deletes all data of an app, as "Clear storage" in Android settings (`pm clear`), and stops it; it cannot be undone. `android_clear_app_cache` deletes only its cache (`pm clear --cache-only`). Both take `package_id` and are elevated. Android clears another app's cache only for a caller holding `INTERNAL_DELETE_CACHE_FILES`, which the adb shell does not hold: it ignores the request without ever answering, so with Shizuku running as the adb shell `android_clear_app_cache` stops waiting after 12 seconds and returns a timeout error that says what to do instead (the app's App info screen, Storage, Clear cache, or `android_clear_app_data`). It works when elevated commands run as root.

## `android_set_app_enabled`

Enables (`pm enable`) or disables (`pm disable-user`) an app for the current user; a disabled app cannot run and its icon disappears. Takes `package_id` and `enabled` (boolean, required). Elevated.

## `android_set_app_hidden` and `android_set_app_suspended`

`android_set_app_hidden` hides (`pm hide`) or unhides an app: a hidden app behaves as if uninstalled and keeps its data. Android lets only a caller holding `MANAGE_USERS` do this, which the adb shell does not hold, so it works with Shizuku running as root or with su, and is refused with Shizuku running as the adb shell. `android_set_app_suspended` suspends (`pm suspend`) or unsuspends an app, which works with Shizuku as the adb shell: a suspended app's icon is greyed out, it cannot be opened and its notifications are hidden. They take `package_id` and `hidden` or `suspended` (boolean, required). Elevated.

## `android_force_stop_app`

Force-stops an app, foreground or background, as "Force stop" in Android settings (`am force-stop`): its processes, services and alarms stop until it is opened again. Takes `package_id`. Elevated.

## `android_grant_app_permission` and `android_revoke_app_permission`

Grant (`pm grant`) or revoke (`pm revoke`) a runtime permission an app requests, or a development permission such as `android.permission.WRITE_SECURE_SETTINGS`; Android stops an app when one of its runtime permissions is revoked. Granting works for this app too. They take `package_id` and `permission`. Elevated.

```json
{ "package_id": "com.example.app", "permission": "android.permission.CAMERA" }
```

## `android_get_app_ops` and `android_set_app_op`

`android_get_app_ops` returns the app ops of an app as `appops get` prints them, optionally for one `op`. `android_set_app_op` sets the mode of one: `allow`, `ignore`, `deny`, `default` or `foreground`. An op is its name (`RUN_IN_BACKGROUND`), its public name (`android:run_in_background`) or its number. Elevated.

```json
{ "package_id": "com.example.app", "op": "RUN_IN_BACKGROUND", "mode": "ignore" }
```

## `android_get_app_usage_stats`

Returns the time spent in each app over a period, most used first: foreground and visible time in milliseconds and last use. Android aggregates usage by day, so the period is rounded. Needs usage access for this app (`adb shell appops set <app package> GET_USAGE_STATS allow`, or Special app access, Usage access); without it the call returns permission denied. No elevation.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `since` | string | 24 hours before `until` | Start, ISO-8601 date-time with offset |
| `until` | string | now | End, ISO-8601 date-time with offset |
| `package_id` | string | | Only this app |
| `limit` | integer | `50` | Maximum apps returned, 1 to 500 |

## `android_get_default_apps` and `android_set_default_app`

`android_get_default_apps` without `role` returns the browser, dialer, SMS and home apps, read without elevation. With `role` it returns the holders of that role; a role other than those four is read with an elevated `cmd role get-role-holders`. `android_set_default_app` makes an app the holder of a role with an elevated `cmd role add-role-holder`, replacing the previous holder of a role only one app can hold, and checks the result for the four public roles. A role is a short name (`browser`, `dialer`, `sms`, `home`, `assistant`, `call_screening`, `call_redirection`, `emergency`, `notes`) or a full role name such as `android.app.role.BROWSER`.

```json
{ "role": "browser", "package_id": "org.mozilla.firefox" }
```

## `android_list_app_shortcuts` and `android_launch_app_shortcut`

`android_list_app_shortcuts` lists an app's shortcuts (dynamic, pinned, declared and cached). Android lets only the default home app read them through its launcher API: when this app is the home app they are returned as JSON, otherwise they come from an elevated `cmd shortcut get-shortcuts`, as Android prints them. `android_launch_app_shortcut` starts one by `shortcut_id`; Android allows it only to the default home app and no shell command starts a shortcut, so otherwise it fails and says so.
