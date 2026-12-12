# Accounts & health

These six tools list the accounts of the phone and read Health Connect, the health and fitness store of Android, where apps such as a step counter, a watch or a scale keep steps, sleep, heart rate and the rest. They appear in the tool list whatever the permissions, and each call that lacks an access fails with the permission or the setting to grant and how, while the Health Connect tools fail on Android 13, where Health Connect is not part of Android.

## Accounts

`android_list_accounts` returns the accounts of the phone, each with its `type`, the account type of the app that owns it, such as `com.google`, and its `name`. Since Android 8, Android returns to an app only the accounts their app makes visible to it or that the user granted it, and `GET_ACCOUNTS` no longer gives access to the others, so this list misses accounts and which ones depends on each app.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `include_hidden` | boolean | `false` | Also lists every account of every Android user of the phone, read from `dumpsys account` through the elevated shell |

With `include_hidden`, the tool runs `dumpsys account` the way `android_shell_exec` runs an elevated command, so it needs shell elevation on in Settings, Shell, with Shizuku running or root, and goes through the same approval, block list and server log. The accounts of the dump come first, each with `user_id`, `0` for the main user and another number for a work profile or another user, and `visible_to_app`, true when the app also sees an account of the same type and name, then the accounts the app sees that the dump does not list, with `user_id` `null`. `elevated_output_truncated` is true when the dump was longer than the shell's output limit per call, in which case the last users may be missing. A dump that fails returns its exit code, followed by the start of its output only while Privacy Mode is off, since the output can hold account names. You can turn `include_hidden` off in Settings, MCP Tools, and the tool then lists only the accounts Android shows the app, whatever the client sends.

```json
{ "include_hidden": true }
```

```json
{"accounts":[{"type":"com.google","name":"ann@example.com","visible_to_app":true,"user_id":0},{"type":"org.telegram.messenger","name":"Ann","visible_to_app":false,"user_id":0}],"hidden_accounts_included":true,"elevated_output_truncated":false}
```

With Privacy Mode on, an account name that is an e-mail address or a phone number as a whole is replaced as one, and any other name is treated as free text, as in `android_list_contact_accounts`.

## Health Connect

Health Connect is part of Android from Android 14 (API 34), and the tools use it through Android's own API, with no library and no Google Play services, so they work the same in both builds. Each record type has its own read permission, `android.permission.health.READ_<TYPE>`, which the user grants on the Health Connect screen of the app, opened by `android_open_health_permissions` or found in Settings, Security & privacy, Privacy controls, Health Connect, App permissions, and which can also be granted with adb:

```
adb shell pm grant <package> android.permission.health.READ_STEPS
```

Health Connect returns the records other apps wrote only while the app is in the foreground, unless the app also holds `android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND`, and by default only from 30 days before the first permission was granted, unless it also holds `android.permission.health.READ_HEALTH_DATA_HISTORY`, and both permissions exist only from SDK extension 13 of Android 14, so a phone without that system update cannot grant them. `android_get_health_connect_status` says whether both are granted, and a read without them returns fewer records, never an error.

| Type | Permission suffix | Record fields | Metrics |
|---|---|---|---|
| `steps` | `STEPS` | `count` | `steps_total` |
| `distance` | `DISTANCE` | `distance_meters` | `distance_meters_total` |
| `active_calories` | `ACTIVE_CALORIES_BURNED` | `energy_kcal` | `active_kcal_total` |
| `total_calories` | `TOTAL_CALORIES_BURNED` | `energy_kcal` | `total_kcal_total` |
| `heart_rate` | `HEART_RATE` | `samples`, each with `time` and `bpm` | `bpm_avg`, `bpm_min`, `bpm_max`, `measurements_count` |
| `resting_heart_rate` | `RESTING_HEART_RATE` | `bpm` | `bpm_avg`, `bpm_min`, `bpm_max` |
| `heart_rate_variability` | `HEART_RATE_VARIABILITY` | `rmssd_ms` | |
| `oxygen_saturation` | `OXYGEN_SATURATION` | `percent` | |
| `blood_pressure` | `BLOOD_PRESSURE` | `systolic_mmhg`, `diastolic_mmhg` | `systolic_mmhg_avg`, `_min`, `_max`, `diastolic_mmhg_avg`, `_min`, `_max` |
| `weight` | `WEIGHT` | `weight_kg` | `weight_kg_avg`, `weight_kg_min`, `weight_kg_max` |
| `height` | `HEIGHT` | `height_m` | `height_m_avg`, `height_m_min`, `height_m_max` |
| `body_fat` | `BODY_FAT` | `percent` | |
| `sleep` | `SLEEP` | `title`, `notes`, `stages`, each with `start_time`, `end_time` and `stage` | `sleep_duration_ms_total` |
| `exercise` | `EXERCISE` | `exercise_type`, `title`, `notes`, `segment_count`, `lap_count`, `has_route` | `exercise_duration_ms_total` |
| `respiratory_rate` | `RESPIRATORY_RATE` | `breaths_per_minute` | |
| `body_temperature` | `BODY_TEMPERATURE` | `celsius` | |
| `blood_glucose` | `BLOOD_GLUCOSE` | `mmol_per_l` | |
| `hydration` | `HYDRATION` | `liters` | `liters_total` |
| `floors_climbed` | `FLOORS_CLIMBED` | `floors` | `floors_total` |

A sleep `stage` is `unknown`, `awake`, `sleeping`, `awake_out_of_bed`, `light`, `deep`, `rem` or `awake_in_bed`, or `type_<value>` for a stage Android adds later, and `exercise_type` is the number of Android's `ExerciseSessionType` constant, such as `33` for running, while the route of an exercise is not read, since Health Connect hands it out only after the user approves it on the phone.

Health data is personal: Privacy Mode treats the titles and notes of sleep and exercise sessions as free text, while the measured values, such as steps or heart rate, are no Privacy Mode category and are returned as read, so turning these tools off in Settings, MCP Tools, or not granting the Health Connect permissions, is what keeps them from a client.

## `android_get_health_connect_status`

Returns `available`, `sdk_int` and `package_name`, then, when Health Connect is available, `granted_count`, `read_permissions`, with the `type`, `permission` and `granted` of each type, `background_read_granted` and `history_read_granted`, and, when it is not, a `reason`.

```json
{"available":true,"sdk_int":37,"package_name":"com.danielealbano.androidremotecontrolmcp","granted_count":1,"read_permissions":[{"type":"steps","permission":"android.permission.health.READ_STEPS","granted":true}],"background_read_granted":false,"history_read_granted":false}
```

## `android_list_health_record_types`

Lists every type of the table above with its `type`, `permission`, `granted`, `fields` and `metrics`, which is empty for the types Health Connect does not aggregate.

## `android_read_health_records`

Returns one page of the records of a type whose time falls in the period, newest first, each with its Health Connect `id`, the `source`, the package of the app that wrote it, its times, `time` for a measurement and `start_time` and `end_time` for a period such as a night of sleep, as ISO-8601 with the offset the record was written with, and its fields. The records come after the `type` and the `start_time` and `end_time` read, in the zone of the phone, which a next page repeats, and are followed by `next_page_token`, `null` on the last page.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `type` | string | | Required: a type of the table above |
| `start_time` | string | 7 days before `end_time` | ISO-8601 date-time with offset, included |
| `end_time` | string | now, to the second | ISO-8601 date-time with offset, excluded |
| `limit` | integer | `50` | Records per page, from 1 to 1000 |
| `page_token` | string | | The `next_page_token` of the previous page, with the same `type` and period |
| `ascending` | boolean | `false` | Oldest first, ignored with `page_token`, which keeps the order of the first page |

```json
{ "type": "heart_rate", "start_time": "2026-12-10T00:00:00-05:00", "limit": 2 }
```

```json
{"type":"heart_rate","start_time":"2026-12-10T00:00-05:00","end_time":"2026-12-11T10:00:07-05:00","records":[{"id":"6f1c...","source":"com.google.android.apps.fitness","start_time":"2026-12-10T08:00-05:00","end_time":"2026-12-10T08:05-05:00","samples":[{"time":"2026-12-10T08:00-05:00","bpm":62}]}],"next_page_token":"1288"}
```

For steps, distance and calories, several apps often record the same walk, so the sum of the records counts it more than once, and `android_aggregate_health_data` returns the total without that double counting.

## `android_aggregate_health_data`

Computes the metrics of a type over calendar days of the phone, from the midnight that starts the first day to the midnight that ends the last one, which Health Connect reads in the offset of each record, either one entry per day or one total for the whole period, without counting twice what several apps recorded.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `type` | string | | Required: a type whose metrics are listed above |
| `start_date` | string | 6 days before `end_date` | The first day, as `YYYY-MM-DD` |
| `end_date` | string | today | The last day, included, as `YYYY-MM-DD`, for a period of at most 366 days counting both ends |
| `group_by` | string | `day` | `day` for one entry per day, `none` for one total |

```json
{ "type": "steps", "start_date": "2026-12-09", "end_date": "2026-12-10" }
```

```json
{"type":"steps","start_date":"2026-12-09","end_date":"2026-12-10","time_zone":"America/Toronto","group_by":"day","days":[{"date":"2026-12-09","steps_total":8412},{"date":"2026-12-10","steps_total":null}]}
```

With `group_by` `none`, the metrics are in `totals` instead of `days`. A metric is `null` when Health Connect has no data for it, the durations are in milliseconds, and `time_zone` is the zone of the phone, which decides what today is. Each metric is one Health Connect call, made one after the other. Blood pressure is aggregated only from Android 15, or Android 14 with SDK extension 10, which added its aggregation types to Health Connect: on an older phone `blood_pressure` fails with an action failed error that points to `android_read_health_records`, and the other types still work.

## `android_open_health_permissions`

Opens Health Connect on the phone for the user to grant or revoke the read permissions, and says which screen opened. Health Connect keeps the screen that manages one app's permissions directly, `android.health.connect.action.MANAGE_HEALTH_PERMISSIONS`, for apps holding a system permission, so the tool first tries `android.health.connect.action.SHOW_HEALTH_PERMISSIONS`, which opens the app's permissions once it holds a health permission and the list of apps before that, and, when the phone has no such screen or refuses it, Health Connect's home screen, `android.health.connect.action.HEALTH_HOME_SETTINGS`, where the user taps App permissions, then the app. When Android refuses both, the call fails with permission denied and the path to follow in Settings. The screen must be on and unlocked for the user to see it, since Android shows it like any other screen.

## Errors

A type whose permission is not granted fails with permission denied, naming the permission and the adb command that grants it, before Health Connect is asked anything, and a permission that Health Connect refuses anyway fails the same way. Health Connect busy past its rate limit fails with an action failed error that says to retry later, a call it does not answer within 30 seconds fails with a timeout, and any other Health Connect error fails with its error code, never with Health Connect's own message, which can hold health data. On Android 13, each Health Connect tool except `android_list_health_record_types` and `android_get_health_connect_status` fails with an action failed error saying Health Connect needs Android 14.
