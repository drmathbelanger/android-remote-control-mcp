# Device status and diagnostics

These thirteen tools read the state of the phone (hardware and Android build, battery, storage, memory, temperature), list and read its sensors and its step counter, read the system log and the internal state of the system services, and restart or turn off the phone. The status tools use public Android APIs and need no permission; `read_logcat` uses `READ_LOGS` or the elevated shell, `dumpsys`, `list_dumpsys_services`, the thermal zones of `get_thermal_status`, `reboot_device` and `shutdown_device` use the elevated shell only, through Shizuku or root, with the rules of the [shell tools](shell.md#elevation): elevation on in Settings, Shell, the blocklist, then auto-allow, the allowlist or an approval on the phone, and every elevated command in the server log and in `android_shell_list`. Every result that carries text from the phone starts with the untrusted-content warning.

## Status

| Tool | Parameters | Result |
|---|---|---|
| `android_get_device_info` | | `manufacturer`, `brand`, `model`, `device`, `product`, `hardware`, `soc_manufacturer`, `soc_model`, `supported_abis`, `android_version`, `sdk_int`, `security_patch`, `build_id`, `build_display`, `build_fingerprint`, `build_type`, `elapsed_since_boot_ms` (deep sleep included), `awake_since_boot_ms`, `boot_time_epoch_ms`, `locales`, `time_zone`, `time_zone_offset_minutes` and `screen` (`width_px`, `height_px` in physical pixels, `density_dpi`, `refresh_rate_hz`, `rotation_degrees`) |
| `android_get_battery_status` | | `level_percent`, `status` (`charging`, `discharging`, `not_charging`, `full`, `unknown`), `plugged` (`ac`, `usb`, `wireless`, `dock` joined with `+`, or `unplugged`), `health`, `temperature_celsius`, `voltage_mv`, `technology`, `battery_low`, `cycle_count` (Android 14+), `current_now_ua` and `current_average_ua` (microamps, with the sign the phone gives them), `charge_counter_uah`, `energy_counter_nwh`, `charge_time_remaining_ms`, `power_save_mode`, `device_idle_mode` and `ignoring_battery_optimizations` |
| `android_get_storage_status` | | `volumes`, internal storage first, each with `description`, `uuid`, `path`, `state`, `primary`, `removable`, `emulated`, `total_bytes`, `free_bytes` and, for internal storage, `allocatable_bytes`, the space apps could get once caches are cleared |
| `android_get_memory_status` | | `total_bytes`, `available_bytes`, `low_memory_threshold_bytes`, `low_memory` and `advertised_bytes` (Android 14+) |
| `android_get_thermal_status` | `include_zones` (boolean, default `false`) | `status` (`none`, `light`, `moderate`, `severe`, `critical`, `emergency`, `shutdown`), `headroom` (1.0 is where throttling starts), `battery_temperature_celsius`, and with `include_zones` a `zones` object with the `exit_code`, `truncated` and `output` of the elevated `dumpsys thermalservice`, which lists the temperature of each zone |

A value the phone does not report is `null`: many phones give no average current, energy counter or charge time, and a volume that is not mounted has no size. Storage is measured by `StorageStatsManager` for the volumes Android tracks by UUID and by `statfs` for the others.

## Sensors

`android_list_sensors` returns `count` and `sensors`, each with `type` (the number `android_read_sensor` takes, such as 1 for the accelerometer, 5 for light, 8 for proximity), `string_type`, `name`, `vendor`, `version`, `maximum_range`, `resolution`, `power_ma`, `min_delay_us`, `max_delay_us`, `reporting_mode` (`continuous`, `on_change`, `one_shot`, `special_trigger`), `wake_up` and `is_default`.

`android_read_sensor` registers a listener for the time of the call only and removes it before it returns, also when the call fails or is cancelled.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `type` | integer | | The sensor type, 1 or more |
| `name` | string | | The exact name of one of several sensors of that type; without it, Android's default sensor of the type |
| `samples` | integer | `1` | Events to collect, 1 to 200 |
| `duration_ms` | integer | `2000` | Longest time to listen, 1 to 30000 milliseconds |
| `rate` | string | `game` | `normal` (about 5 per second), `ui` (about 15), `game` (about 50) |

The call ends when `samples` events arrived or `duration_ms` passed, whichever comes first, and returns the `sensor`, the `samples`, each with `timestamp_ns` (nanoseconds since boot), `accuracy` (`null` for a trigger event) and `values` as Android gives them, and `timed_out`. An on-change sensor, such as light or proximity, reports when its value changes and, on most phones, once when the listener starts; a one-shot sensor, such as significant motion, is read with a trigger listener and gives at most one event. The step sensors need `ACTIVITY_RECOGNITION` and the heart rate sensor `BODY_SENSORS`, refused with the `adb shell pm grant` command that grants them.

`android_get_step_count` returns `steps_since_boot`, what the step counter counted since the phone last started, and `timestamp_ns`, and needs `ACTIVITY_RECOGNITION`, granted once with `adb shell pm grant <app package> android.permission.ACTIVITY_RECOGNITION`. It fails when the phone has no step counter, or when the counter reports nothing within 5 seconds.

## `android_read_logcat`

| Parameter | Type | Default | Description |
|---|---|---|---|
| `priority` | string | `info` | Lowest priority shown: `verbose`, `debug`, `info`, `warn`, `error`, `fatal` |
| `tag` | string | | Only this tag, 1 to 128 letters, digits and `_ . - $ /` |
| `package_name` | string | | Only the logs of this installed app (logcat `--uid`) |
| `since` | string | | Only the lines from this ISO-8601 date-time with offset, such as `2026-12-11T09:30:00-05:00` |
| `lines` | integer | `200` | Newest lines returned, 1 to 5000, counted after the priority, tag and app filters |
| `buffer` | string | `default` | `default` (main, system and crash), `main`, `system`, `crash`, `events`, `radio`, `all` |
| `elevated` | boolean | | `true`: through the elevated shell; `false`: as the app with `READ_LOGS`; absent: `READ_LOGS` when the app holds it, the elevated shell otherwise |

The result has `source` (`read_logs` or `elevated`), `scope`, `line_count`, `dropped_lines`, `truncated`, `log` (logcat's threadtime format) and, through the elevated shell, `exit_code`. The answer holds at most 48 KiB, and through the elevated shell also less than the Shell's output per call setting, and the oldest lines are dropped first; `since`, `tag`, `priority` and `package_name` narrow it. Every value goes to logcat as one argument, validated first, and never through a shell as the app; through the elevated shell each one is quoted.

`READ_LOGS` is granted once with `adb shell pm grant <app package> android.permission.READ_LOGS`. Since Android 13 it no longer shows other apps' logs by itself: the system asks the user each time while the app is on screen, and declines without asking while it is in the background, which is how a remote client finds it, so the app then reads its own logs only (`scope` is `app_only_in_background`). The elevated shell reads every app's logs (`scope` is `all`). Logs are outside Privacy Mode, like the shell tools.

## `android_dumpsys` and `android_list_dumpsys_services`

`android_list_dumpsys_services` runs `dumpsys -l` and returns `count`, `truncated` and `services`, the names `android_dumpsys` accepts.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `service` | string | | The service, such as `battery`, `activity` or `android.hardware.power.IPower/default` |
| `args` | array of strings | | At most 32 arguments for the service, each 1 to 200 letters, digits and `_ . , : = @ / + % -` |
| `offset` | integer | `0` | Bytes of output to skip: the `next_offset` of a previous call |

The result has `service`, `exit_code`, `offset`, `truncated`, `next_offset` (when truncated) and `output`, at most the Shell's output per call setting, 64 KiB by default. A call with `offset` runs dumpsys again and skips that many bytes (`| tail -c +<offset + 1>`), so the state may have changed between two parts. Some services change the phone's state with some arguments, such as `battery set level` or `deviceidle force-idle`, and an allowlist entry such as `dumpsys *` lets them run without an approval. The output is outside Privacy Mode.

## `android_reboot_device` and `android_shutdown_device`

Both require `confirm: true`, set only after the user explicitly asked for this, and refuse anything else without doing anything. They run `sleep 2; svc power reboot` or `sleep 2; svc power shutdown` through the elevated shell and answer before the phone goes down: a refusal that comes at once (elevation off, a blocklist match, no Shizuku or root) is the tool's error, and otherwise the answer says the action happens 2 seconds after the approval, which comes at once when auto-allow or the allowlist covers the command. The server stops with the phone; after a restart it comes back only if it starts at boot, and after a shutdown it stays down until someone turns the phone on.

The allowlist entry that lets them run without an approval is the whole command, `sleep 2; svc power reboot` or `sleep 2; svc power shutdown`. A blocklist pattern matching the bare command, such as `svc power *`, refuses them too. An approval given less than 2 seconds before the Shell's foreground wait runs out lets the command be stopped before the power action; a refusal or a timeout after the answer is in the server log, and the command, when it started, in `android_shell_list`.

## Errors

| Error | When |
|---|---|
| Invalid params | An argument of the wrong type or outside its range, a tag, service or argument with other characters, an app that is not installed, `confirm` not `true` |
| Permission denied | `ACTIVITY_RECOGNITION`, `BODY_SENSORS` or `READ_LOGS` missing (with the `adb shell pm grant` command), or the elevated shell refusing: elevation off, blocklist, denied or unanswered approval, no Shizuku or root |
| Action failed | No sensor of that type or name, Android refusing the listener, no step counter or no step count in time, logcat not ending within 15 seconds, `dumpsys -l` failing, a power command that ended at once |
| Timeout | An elevated command that did not end within the Shell's foreground wait |
