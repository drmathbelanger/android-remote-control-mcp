# Reminders & scheduling

These tools post notifications of the app on the phone, set reminders that post a notification later, drive the phone's clock app (alarms and timers), and schedule a call of one of the server's own tools for later, run by the phone with no client connected. Every tool can be turned off in Settings, MCP Tools, like any other.

Times are given as `at`, an ISO-8601 date-time with an offset (`2026-01-15T08:00:00-05:00`, or `Z`) or without one, read in the phone's time zone, or as `in_seconds`, a delay from now, never both. Times in the results carry the phone's offset.

## Notifications of the agent

The app posts the agent's notifications in three notification categories of its own, which Android Settings lists under the app: Agent notifications, silent (`low`), Agent notifications (`default`, with sound) and Agent notifications, urgent (`high`, with sound and a banner). They need the app's notifications to be allowed (`POST_NOTIFICATIONS`); when they are off, or the user turned off the category, the call fails with permission denied and says how to allow them.

| Tool | Parameters | What it does | Result |
|---|---|---|---|
| `android_post_notification` | `title`, `text`, `importance`, `open_uri`, `id` | Posts a notification; with `id`, replaces the agent's notification showing with that id | `{"id":3}` |
| `android_cancel_posted_notification` | `id` | Removes a notification the agent or a reminder posted | `Notification 3 removed` |
| `android_list_posted_notifications` | | The agent's notifications still showing, newest first | see below |

| Parameter | Type | Default | Description |
|---|---|---|---|
| `title` | string | | Required, 1 to 250 characters |
| `text` | string | | Up to 4000 characters, shown in full when the notification is expanded |
| `importance` | string | `default` | `low`, `default` or `high` |
| `open_uri` | string | | An absolute URI, such as `https://…`, `tel:…` or `geo:…`, opened when the notification is tapped; Android shows its chooser when several apps open it |
| `id` | integer | | 1 to 1000000: the id of a notification of the agent to replace |

A placeholder the agent holds from Privacy Mode is replaced by its value in `title`, `text` and `open_uri`, as in every tool that writes what it receives.

```json
{"notifications":[{"id":3,"title":"Meeting","text":"In 5 minutes","importance":"high","posted_at":"2026-01-15T07:55:00-05:00"}]}
```

## Reminders

A reminder is a notification posted at a set time, up to 366 days ahead. It is kept in the app's private storage, not in backups, and armed on one of Android's alarms, which wakes the phone even in Doze; the app arms its alarms again after a reboot, after an update of the app, when the exact alarm access is granted, and at each start of the server, since a force stop of the app drops them without telling it. A reminder whose time passed while the phone was off is posted as soon as the phone is back on. At most 100 reminders wait at once.

| Tool | Parameters | What it does | Result |
|---|---|---|---|
| `android_create_reminder` | `title`, `text`, `importance`, `open_uri`, `at` or `in_seconds` | Sets a reminder | `{"id":1,"trigger_at":"2026-01-15T08:00:00-05:00","exact":true}` |
| `android_list_reminders` | | The reminders still waiting, soonest first | `{"reminders":[{"id":1,"title":"Call back","text":null,"importance":"default","open_uri":null,"trigger_at":"…"}]}` |
| `android_cancel_reminder` | `id` | Cancels a reminder still waiting | `Reminder 1 cancelled` |

`exact` is `false` when Android does not let the app set exact alarms; the reminder is then posted up to some minutes late, and the result carries a `note` that says how to allow exact alarms: Android Settings, Apps, Special app access, Alarms & reminders, or `adb shell appops set <app package> SCHEDULE_EXACT_ALARM allow`.

## Clock app

These tools send Android's standard alarm clock intents to the phone's clock app, which decides what it does with each request: it may set the alarm silently, show its own screen, or refuse, so a success means the clock app received the request, and `android_get_next_alarm` shows the result. The app declares `com.android.alarm.permission.SET_ALARM`, which the clock app requires. Like every activity the server starts, the clock app's screen opens from the background only while the accessibility service is on.

| Tool | Parameters | What it does |
|---|---|---|
| `android_set_alarm` | `hour` (0 to 23), `minutes` (0 to 59), `label`, `days`, `vibrate`, `skip_ui` | Sets an alarm, once, or repeating on `days` (`monday` … `sunday`) |
| `android_set_timer` | `seconds` (1 to 86400), `label`, `skip_ui` | Starts a countdown timer |
| `android_show_alarms` | | Opens the clock app's alarm list on the screen |
| `android_dismiss_alarm` | `mode` (`next`, `all`, `time`, `label`), `hour` and `minutes` with `time`, `label` with `label` | Dismisses an alarm; the clock app may ask on screen |
| `android_snooze_alarm` | `minutes` (1 to 60) | Snoozes the alarm ringing now, for `minutes` or the clock app's own length; nothing happens when none rings |
| `android_get_next_alarm` | | The next alarm clock set on the phone, by any app |

`skip_ui` (default `true`) asks the clock app not to show its screen, which it may ignore. The call fails with an action failed error when no clock app handles the intent, or Android refuses to start it.

```json
{"next_alarm":{"trigger_at":"2026-01-15T07:00:00-05:00","trigger_at_ms":1768478400000,"in_seconds":3600,"set_by_package":"com.google.android.deskclock"}}
```

`next_alarm` is `null` when no alarm clock is set. Android reports only alarms set as alarm clocks, as the clock app sets them.

## Scheduled actions

`android_schedule_action` schedules a call of one of the server's tools, with its arguments, up to 31 days ahead; at that time the phone runs it by itself, with no client connected, through the very handler a client reaches, and the call is logged in the server log like a client's call. The action and its result are kept in the app's private storage, not in backups.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `tool` | string | | Required: the tool's name, with or without the server's prefix |
| `arguments` | object | `{}` | The tool's arguments, as its own schema gives them, up to 16000 characters of JSON |
| `at`, `in_seconds` | | | When, one of the two |

```json
{ "tool": "android_open_app", "arguments": { "package_name": "com.example.music" }, "in_seconds": 3600 }
```

```json
{"id":4,"tool":"open_app","run_at":"2026-01-15T09:00:00-05:00","exact":true}
```

An action runs at most once. At its time the app first marks it running, then checks, at that moment:

1. that it is not stale: an action that starts more than 10 minutes after its time (60 minutes with an inexact alarm), because the phone was off or the alarm delayed, is skipped;
2. that the server runs, waiting up to 2 minutes for it to start (after a reboot, for example): **a stopped server runs no tool, scheduled or not**, so the action is skipped, not kept for later;
3. that `schedule_action` and the action's tool are both still turned on in Settings, MCP Tools, and that none of its arguments is a parameter turned off there; that the tool is still registered on the running server (its permission granted); otherwise the action is skipped.

The tool then runs, for at most 5 minutes. Its result, an error included, is kept (its text, cut at 8000 characters, images left out); the app keeps every waiting action and the last 50 finished ones. When the app stops while the tool runs, the action ends `interrupted` and is never run again, since a second run could repeat what the first already did.

| Tool | Parameters | What it does |
|---|---|---|
| `android_list_scheduled_actions` | `status` | The actions kept, latest run time first: `id`, `tool`, `run_at`, `status`, `exact`, `finished_at` |
| `android_cancel_scheduled_action` | `id` | Cancels an action still `pending` |
| `android_get_scheduled_action_result` | `id` | One action with its `arguments`, its times, `is_error`, `result` and `result_truncated` |

The statuses are `pending`, `running`, `succeeded`, `failed` (the tool returned an error, threw, or did not end in time), `skipped` (`result` says why), `interrupted` and `cancelled`.

`schedule_action` refuses to schedule itself and the other scheduled action tools, a tool the running server does not have, and an elevated shell command (`android_shell_exec` or `android_shell_start` with `elevated` true): the approval of an elevated command belongs to the moment an agent asks for it, and at the scheduled time no agent is connected to answer for it. A plain shell command can be scheduled. A placeholder from Privacy Mode in the arguments is resolved by the tool when it runs, if the server still holds it.

## Exact alarms

The app declares `USE_EXACT_ALARM`, which Android 13 and later grant at install, and `SCHEDULE_EXACT_ALARM`, the access a user can grant in Android Settings, Apps, Special app access, Alarms & reminders (`adb shell appops set <app package> SCHEDULE_EXACT_ALARM allow`). Without either, reminders and scheduled actions use inexact alarms, which Android may deliver some minutes late, and the result of `android_create_reminder` and `android_schedule_action` says so.

## Security

A scheduled action runs a tool later with no client present, so anyone who can reach the server can make the phone act at a time they choose, with the same tools they could call directly; turning off `schedule_action` stops every pending action from running, and the server log records each run like any call. A notification the agent posts looks like any notification of the app, and its `open_uri` opens what it names when tapped.
