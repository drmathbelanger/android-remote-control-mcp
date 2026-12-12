# Headless setup with adb

The app can be configured and controlled entirely from a computer with adb, without opening its screens, which suits automated setups, CI pipelines and phones nobody looks at, and the commands below take the application id of the installed build in place of `<app-id>`.

| Build | Application id |
|---|---|
| Release, both GMS and FOSS | `com.danielealbano.androidremotecontrolmcp` |
| Debug, GMS | `com.danielealbano.androidremotecontrolmcp.gms.debug` |
| Debug, FOSS | `com.danielealbano.androidremotecontrolmcp.foss.debug` |

Debug builds add their suffix to the application id while the class names stay the same, so the components of the accessibility service and the notification listener always use the package `com.danielealbano.androidremotecontrolmcp.services`, whatever the build.

## Grant the permissions

Normal permissions are granted at install and need no command, runtime permissions are granted with `pm grant`, and the special accesses, the accessibility service and the notification listener, are turned on with `settings put secure` and `cmd notification`, although the special accesses and some runtime permissions need a privileged shell, such as an emulator or a phone that allows `pm grant` and `settings put secure` from adb, so on a standard production phone you grant those in the app, under Settings, Permissions, while emulators and phones that allow it take the commands below as they are.

```bash
# Notifications (Android 13+)
adb shell pm grant <app-id> android.permission.POST_NOTIFICATIONS

# Camera and microphone
adb shell pm grant <app-id> android.permission.CAMERA
adb shell pm grant <app-id> android.permission.RECORD_AUDIO

# Location
adb shell pm grant <app-id> android.permission.ACCESS_FINE_LOCATION
adb shell pm grant <app-id> android.permission.ACCESS_COARSE_LOCATION

# Contacts (the contacts tools need both)
adb shell pm grant <app-id> android.permission.READ_CONTACTS
adb shell pm grant <app-id> android.permission.WRITE_CONTACTS

# Calls (the calls tools need all five)
adb shell pm grant <app-id> android.permission.READ_PHONE_STATE
adb shell pm grant <app-id> android.permission.CALL_PHONE
adb shell pm grant <app-id> android.permission.ANSWER_PHONE_CALLS
adb shell pm grant <app-id> android.permission.READ_CALL_LOG
adb shell pm grant <app-id> android.permission.READ_PHONE_NUMBERS

# Calendar (the calendar tools need both)
adb shell pm grant <app-id> android.permission.READ_CALENDAR
adb shell pm grant <app-id> android.permission.WRITE_CALENDAR

# Media read access (Android 13+), which shows all files in the built-in storage locations
adb shell pm grant <app-id> android.permission.READ_MEDIA_IMAGES
adb shell pm grant <app-id> android.permission.READ_MEDIA_VIDEO
adb shell pm grant <app-id> android.permission.READ_MEDIA_AUDIO

# Accessibility service, required for the screen, the actions and the screenshots
adb shell settings put secure enabled_accessibility_services \
  <app-id>/com.danielealbano.androidremotecontrolmcp.services.accessibility.McpAccessibilityService
adb shell settings put secure accessibility_enabled 1

# Notification listener, required for the notification tools
adb shell cmd notification allow_listener \
  <app-id>/com.danielealbano.androidremotecontrolmcp.services.notifications.McpNotificationListenerService
```

When `cmd notification allow_listener` is not available on the system image of the phone, the secure setting below turns the notification listener on instead, with the same component name.

```bash
adb shell settings put secure enabled_notification_listeners \
  <app-id>/com.danielealbano.androidremotecontrolmcp.services.notifications.McpNotificationListenerService
```

Shizuku access is needed only for elevated shell commands through Shizuku, and besides granting it in the app, under Settings, Shell, Grant access, or in the Shizuku app, you can grant it with `adb shell pm grant <app-id> moe.shizuku.manager.permission.API_V23` and then restart Shizuku, which reads it only when it starts. Shizuku connects only to an app process started while elevated commands were on, so after turning them on, tap Restart app in Settings, Shell, while `su` access is granted by your root manager the first time the app runs `su`.

### Everything in one script

The script below grants the runtime permissions of the original tools and turns on both special accesses, while the accesses of the device tools follow in [their own section](#the-device-tools), with `APP_ID` set to the build you installed, and the commands after it check that the grants took effect.

```bash
#!/usr/bin/env bash
set -euo pipefail

# The gms debug build; use com.danielealbano.androidremotecontrolmcp.foss.debug for the foss debug build,
# or com.danielealbano.androidremotecontrolmcp for a release build
APP_ID="com.danielealbano.androidremotecontrolmcp.gms.debug"

ACCESSIBILITY_SERVICE="$APP_ID/com.danielealbano.androidremotecontrolmcp.services.accessibility.McpAccessibilityService"
NOTIFICATION_LISTENER="$APP_ID/com.danielealbano.androidremotecontrolmcp.services.notifications.McpNotificationListenerService"

for perm in \
  android.permission.POST_NOTIFICATIONS \
  android.permission.CAMERA \
  android.permission.RECORD_AUDIO \
  android.permission.ACCESS_FINE_LOCATION \
  android.permission.ACCESS_COARSE_LOCATION \
  android.permission.READ_CONTACTS \
  android.permission.WRITE_CONTACTS \
  android.permission.READ_PHONE_STATE \
  android.permission.CALL_PHONE \
  android.permission.ANSWER_PHONE_CALLS \
  android.permission.READ_CALL_LOG \
  android.permission.READ_PHONE_NUMBERS \
  android.permission.READ_CALENDAR \
  android.permission.WRITE_CALENDAR \
  android.permission.READ_MEDIA_IMAGES \
  android.permission.READ_MEDIA_VIDEO \
  android.permission.READ_MEDIA_AUDIO; do
  adb shell pm grant "$APP_ID" "$perm"
done

adb shell settings put secure enabled_accessibility_services "$ACCESSIBILITY_SERVICE"
adb shell settings put secure accessibility_enabled 1
adb shell cmd notification allow_listener "$NOTIFICATION_LISTENER"

echo "Permissions granted for $APP_ID"
```

```bash
# Which build is installed
adb shell pm list packages | grep androidremotecontrolmcp

# The runtime permissions granted
adb shell dumpsys package <app-id> | grep -A40 "runtime permissions"

# Whether the accessibility service is connected
adb shell dumpsys accessibility | grep McpAccessibilityService
```

### The device tools

The device tools, from [storage and media](../tools/files-media.md) to [accounts and health](../tools/accounts-health.md), need more runtime permissions and special accesses, each granted once, and each tool page names those of its tools, while a tool whose access is missing fails with an error that gives the command to run. Many of them need no permission but the elevated shell, which [Shizuku access](#grant-the-permissions) and Settings, Shell, Allow elevated commands give, under the rules of the [shell tools](../tools/shell.md#elevation).

```bash
# SMS and MMS: reads, sends, and waiting for an incoming SMS
adb shell pm grant <app-id> android.permission.READ_SMS
adb shell pm grant <app-id> android.permission.SEND_SMS
adb shell pm grant <app-id> android.permission.RECEIVE_SMS

# Call log writes, paired Bluetooth devices, Wi-Fi scans, photo locations, step counter
adb shell pm grant <app-id> android.permission.WRITE_CALL_LOG
adb shell pm grant <app-id> android.permission.BLUETOOTH_CONNECT
adb shell pm grant <app-id> android.permission.NEARBY_WIFI_DEVICES
adb shell pm grant <app-id> android.permission.ACCESS_MEDIA_LOCATION
adb shell pm grant <app-id> android.permission.ACTIVITY_RECOGNITION
adb shell pm grant <app-id> android.permission.BODY_SENSORS

# Health Connect, one permission per record type, listed on the accounts and health page
adb shell pm grant <app-id> android.permission.health.READ_STEPS

# Special accesses
adb shell appops set <app-id> MANAGE_EXTERNAL_STORAGE allow   # All files access
adb shell appops set <app-id> GET_USAGE_STATS allow           # Usage access
adb shell appops set <app-id> REQUEST_INSTALL_PACKAGES allow  # Install unknown apps
adb shell appops set <app-id> WRITE_SETTINGS allow            # Modify system settings
adb shell appops set <app-id> SCHEDULE_EXACT_ALARM allow      # Alarms & reminders
adb shell appops set <app-id> MANAGE_ONGOING_CALLS allow      # The in-call tools, from the next call on
adb shell cmd notification allow_dnd <app-id>                 # Do Not Disturb access
adb shell pm grant <app-id> android.permission.WRITE_SECURE_SETTINGS
adb shell pm grant <app-id> android.permission.READ_LOGS

# Screen capture consent, tried ahead of time (Android may still ask)
adb shell appops set <app-id> PROJECT_MEDIA allow
```

The Tasker tools need Tasker installed first, then `adb shell pm grant <app-id> net.dinglisch.android.tasker.PERMISSION_RUN_TASKS` and the Allow External Access preference turned on in Tasker, under Preferences, Misc. A Health Connect permission that `pm grant` refuses is granted on Health Connect's own screen, which `android_open_health_permissions` opens on the phone, and the accesses Android keeps for the default SMS and phone apps cannot be granted at all, as [Permissions](permissions.md) explains.

## Configure the app

The broadcast below changes the settings it carries and leaves every other setting as it is, and the app does not need to be open, while only adb can send it, since the receiver, and the activity that starts the server, are protected by `android.permission.DUMP`, which the adb shell holds and ordinary apps cannot obtain, so an app on the phone cannot use them to reconfigure the server.

```bash
adb shell am broadcast \
  -a com.danielealbano.androidremotecontrolmcp.ADB_CONFIGURE \
  -n <app-id>/com.danielealbano.androidremotecontrolmcp.services.mcp.AdbConfigReceiver \
  --es bearer_token "my-secret-token" \
  --es binding_address "0.0.0.0" \
  --ei port 8080 \
  --ez auto_start_on_boot true \
  --ez hide_from_recents false \
  --ez https_enabled false \
  --es certificate_source "AUTO_GENERATED" \
  --es certificate_hostname "mcp.local" \
  --ez tunnel_enabled true \
  --es tunnel_provider "android-remote-control-mcp-tunneld" \
  --es arc_tunnel_base_address "arc-tunnel.io" \
  --ez arc_tunnel_ct_check_enabled true \
  --ez arc_tunnel_status_check_enabled true \
  --es cloudflare_tunnel_mode "TOKEN" \
  --es cloudflare_tunnel_token "your-cloudflare-tunnel-token" \
  --es cloudflare_tunnel_extra_args "--edge region1.v2.argotunnel.com:7844" \
  --es ngrok_authtoken "your-ngrok-token" \
  --es ngrok_domain "your-domain.ngrok-free.app" \
  --ei tunnel_local_port 61200 \
  --ei file_size_limit_mb 50 \
  --ez allow_http_downloads false \
  --ez allow_unverified_https_certs false \
  --ez block_local_network_downloads false \
  --ei download_timeout_seconds 60 \
  --es device_slug "pixel8" \
  --es tool_permissions '{"disabledTools":["tap"],"disabledParams":{"get_screen_state":["include_screenshot"]}}'
```

Authentication is controlled by `--ez bearer_token_enabled <bool>` and `--ez oauth_enabled <bool>` and never by the value of the token, so clearing the token with `--es bearer_token ""` while the bearer token is enabled makes every `/mcp` request fail with 401 instead of opening the server, and the server accepts requests without authentication only when both switches are false, which fits only a network you trust.

| Extra | Type | Description |
|---|---|---|
| `bearer_token` | string | The value of the static token |
| `bearer_token_enabled` | boolean | Accepts the static token, independently of its value, while the OAuth tokens are accepted as long as `oauth_enabled` is true |
| `oauth_enabled` | boolean | Turns the OAuth 2.1 server on or off |
| `public_url_override` | string | A fixed public host for the OAuth metadata and the links, where empty means detected from each request |
| `binding_address` | string | `127.0.0.1`, `0.0.0.0` or an IP address of the phone |
| `port` | int | The server port, from 1 to 65535 |
| `auto_start_on_boot` | boolean | Starts the server when the phone boots |
| `hide_from_recents` | boolean | Leaves the app out of the recent apps screen |
| `https_enabled` | boolean | Turns HTTPS on |
| `certificate_source` | string | `AUTO_GENERATED` or `CUSTOM` |
| `certificate_hostname` | string | The hostname of the generated certificate |
| `tunnel_enabled` | boolean | Turns the tunnel on |
| `tunnel_provider` | string | `android-remote-control-mcp-tunneld` for the free tunnel, `CLOUDFLARE` or `NGROK` |
| `arc_tunnel_base_address` | string | The base address of the free tunnel service, `arc-tunnel.io` by default, from which the `enroll.`, `connect.` and `d.` hosts derive |
| `arc_tunnel_ct_check_enabled` | boolean | The Certificate Transparency check of the free tunnel, on by default |
| `arc_tunnel_status_check_enabled` | boolean | The status check of the free tunnel service, on by default |
| `arc_tunnel_enroll` | boolean | `true` enrolls the free tunnel, or resumes a failed certificate issuance, with the settings of the same broadcast, while the app is visible and the server is stopped |
| `cloudflare_tunnel_mode` | string | `FREE` for a Quick Tunnel with a random address, or `TOKEN` for a named tunnel with a fixed hostname |
| `cloudflare_tunnel_token` | string | The token of the named tunnel, used in `TOKEN` mode |
| `cloudflare_tunnel_extra_args` | string | Extra arguments for cloudflared, such as `--edge region1.v2.argotunnel.com:7844` |
| `ngrok_authtoken` | string | The ngrok authentication token |
| `ngrok_domain` | string | An ngrok custom domain, optional |
| `tunnel_local_port` | int | The port Cloudflare and ngrok forward to on the phone, from 1 to 65535 |
| `file_size_limit_mb` | int | The file size limit, from 1 to 500 |
| `allow_http_downloads` | boolean | Allows plain HTTP downloads |
| `allow_unverified_https_certs` | boolean | Allows HTTPS certificates that cannot be verified for downloads |
| `block_local_network_downloads` | boolean | Refuses downloads from the phone, the local network and VPN addresses |
| `download_timeout_seconds` | int | The download timeout, from 10 to 300 |
| `device_slug` | string | The id added to the tool names |
| `tool_permissions` | string, JSON | The tools and parameters to turn off, as `{"disabledTools":["tool_name"],"disabledParams":{"tool_name":["param"]}}`, with tool names without the `android_` prefix, and it replaces the whole list, so tools it does not name are turned back on, while the parameters that can be turned off are `include_screenshot` of `get_screen_state`, `audio` of `save_camera_video`, `fresh_fix` of `get_location` and `include_hidden` of `list_accounts` |
| `storage_location_id` | string | An existing storage location, from `android_list_storage_locations` or Settings, Storage, required by the two extras below, where unknown ids are ignored |
| `storage_allow_write` | boolean | Allows writing to that location |
| `storage_allow_delete` | boolean | Allows deleting from that location |
| `shell_elevation_enabled` | boolean | Allows elevated shell commands |
| `shell_auto_allow_elevation` | boolean | Runs every elevated command without asking |
| `shell_blocklist` | string, JSON | The blocklist as a JSON array of patterns, such as `["*reboot*"]`, where `[]` empties it and invalid JSON is ignored |
| `shell_allowlist` | string, JSON | The allowlist as a JSON array of patterns, with the same rules |
| `shell_max_running_processes` | int | From 1 to 64 |
| `shell_max_finished_processes` | int | From 0 to 256 |
| `shell_background_timeout_default_minutes` | int | From 1 up to the maximum |
| `shell_background_timeout_max_minutes` | int | From 1 to 1440 and not below the default, where both can be sent in one broadcast |
| `shell_approval_timeout_seconds` | int | From 10 to 85 |
| `shell_foreground_wait_seconds` | int | From 10 to 90 |
| `shell_output_per_call_kib` | int | From 4 to 256 |
| `shell_output_buffer_kib` | int | From 64 to 16384, where the limits of one broadcast can come in any order |
| `unlock_pin` | string | The device PIN, 4 to 16 digits, that `android_unlock_with_pin` types on the lock screen, stored encrypted, where an invalid value is ignored, as the [unlock PIN](#the-unlock-pin) explains |
| `unlock_pin_clear` | boolean | `true` removes the stored PIN, and wins over `unlock_pin` in the same broadcast |

The process counts and the output kept per process are held to the 64 MiB budget of the [shell settings](configuration.md#shell), as they are in the app.

### The unlock PIN

The PIN that `android_unlock_with_pin` types is set in its own broadcast, so that it never sits in a command with other settings, and the same receiver removes it, while the app writes to logcat only that the PIN was updated or cleared, never the PIN itself.

```bash
adb shell am broadcast -a com.danielealbano.androidremotecontrolmcp.ADB_CONFIGURE \
  -n <app-id>/com.danielealbano.androidremotecontrolmcp.services.mcp.AdbConfigReceiver \
  --es unlock_pin "<pin>"
# Remove it
adb shell am broadcast -a com.danielealbano.androidremotecontrolmcp.ADB_CONFIGURE \
  -n <app-id>/com.danielealbano.androidremotecontrolmcp.services.mcp.AdbConfigReceiver \
  --ez unlock_pin_clear true
```

Anyone who can use the server can unlock the phone once a PIN is stored, and the PIN typed in the command stays in the shell history of the computer, so set it where that history is not shared, or in the app, under Settings, Unlock PIN, and `android_get_screen_power_state` tells whether one is stored.

## Start and stop the server

The server starts through a small trampoline activity, which Android 12 and later require to start a foreground service from the background, and it works even after the app was force-stopped, with `stop` in place of `start` to stop the server.

```bash
adb shell am start \
  -n <app-id>/com.danielealbano.androidremotecontrolmcp.services.mcp.AdbServiceTrampolineActivity \
  --es action start
```

## Enroll the free tunnel

Enrolling, which gets the phone its name and its certificate, runs in a short foreground service, so from a computer it goes through the same trampoline activity, with the server stopped, and the same command also resumes a certificate issuance that failed.

```bash
adb shell am start \
  -n <app-id>/com.danielealbano.androidremotecontrolmcp.services.mcp.AdbServiceTrampolineActivity \
  --es action enroll-tunnel
```

The `arc_tunnel_enroll` extra of the broadcast does the same while the app is visible, while from the background Android 12 and later refuse to start the foreground service and the app reports that the background start was refused.
