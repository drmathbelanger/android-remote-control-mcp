# Keys, input methods and automation

These nine tools press any Android key, manage the keyboards (input methods) and start automations: a Tasker task or the phone's voice assistant. Settings, MCP Tools lists them in two categories, Keys & input methods (the first six) and Automation (the last three). Tools that need the elevated shell run their command through the same rules as `android_shell_exec` with `elevated: true` (Settings, Shell, Allow elevated commands, then Shizuku or root, the blocklist, the allowlist or an approval on the phone, and the server log), see [the shell tool reference](shell.md).

## `android_press_key_code`

Presses any Android key by its `KEYCODE_*` name or its number: volume, power, camera, media keys, the D-pad, letters and the rest of the keys Android knows (`android_list_key_codes` lists them). A media key, one that Android delivers to the playing app (play, pause, play/pause, stop, next, previous, rewind, fast forward, record, headset hook), goes there through Android's audio service without elevation; every other key, and a long press of any key, runs `input keyevent [--longpress] <code>...` in the elevated shell, with only the key's number in the command line. It returns `Pressed <KEYCODE_NAME>` with how it was sent, followed by the command's output, marked untrusted, when the command printed anything.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `key` | string | | The key name, `KEYCODE_VOLUME_UP` or `VOLUME_UP`, in any case |
| `key_code` | integer | | The key number instead of `key`, such as `24` |
| `long_press` | boolean | `false` | Holds the key (elevated shell) |
| `repeat` | integer | `1` | The number of presses, 1 to 20, sent in one command |

Exactly one of `key` and `key_code` is given. On some phones (a Pixel on Android 17, for one) the first presses of a burst of volume keys only open the volume panel without changing the volume, so `repeat` can change it by fewer steps than asked while the panel is hidden.

```json
{ "key": "KEYCODE_MEDIA_PLAY_PAUSE" }
```

```json
{ "key": "VOLUME_DOWN", "repeat": 3 }
```

```json
{ "key_code": 26, "long_press": true }
```

The call fails with invalid params when both or neither of `key` and `key_code` are given, `key` is not a plain name or `key_code` not an integer, the key is unknown on this phone, or `repeat` is outside 1 to 20; with the elevated shell's own errors (elevation off, refused, no Shizuku or root) for a key that needs it; and with an error result that carries the exit code and the output when `input keyevent` fails.

## `android_list_key_codes`

Lists the key names `android_press_key_code` accepts on this phone with their numbers, and `media_keys`, the ones pressed without elevation.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `filter` | string | | Only the names containing this text, in any case, at most 64 characters |

```json
{ "filter": "VOLUME" }
```

```json
{ "count": 3, "keys": { "KEYCODE_VOLUME_UP": 24, "KEYCODE_VOLUME_DOWN": 25, "KEYCODE_VOLUME_MUTE": 164 }, "media_keys": [] }
```

## `android_list_input_methods`

Lists the installed keyboards: `id` (the one the other tools take), `package_name`, `label`, `enabled`, `current` and `system`, and the `current` keyboard's id. The labels come from the keyboards' apps, so the result is marked untrusted.

## `android_set_input_method`

Switches the keyboard to an enabled input method, through the accessibility service's soft keyboard controller (Android 11 and later, no elevation), else with `ime set <id>` in the elevated shell, and then checks the keyboard in use. It does nothing for the current keyboard.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `id` | string | | The input method id from `android_list_input_methods`, such as `com.example.ime/.ImeService` |

```json
{ "id": "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME" }
```

The call fails with invalid params when `id` is not a `package/class` id or no installed keyboard has it, with an action failed error when the keyboard is not enabled (`android_set_input_method_enabled` enables it), and with an error result carrying the command's output when `ime set` did not switch the keyboard.

## `android_set_input_method_enabled`

Enables or disables an installed keyboard with `ime enable <id>` or `ime disable <id>` in the elevated shell, then checks the enabled keyboards. It does nothing when the keyboard is already in that state.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `id` | string | | The input method id from `android_list_input_methods` |
| `enabled` | boolean | | `true` to enable, `false` to disable |

```json
{ "id": "com.example.ime/.ImeService", "enabled": true }
```

## `android_show_input_method_picker`

Opens Android's keyboard picker on the phone, where a keyboard is chosen by touch. Android shows the picker only to the window the input method service has as focused, so the app opens a transparent screen of its own, waits until that screen has the focus, asks for the picker from there (up to three times while the screen keeps the focus), and closes the screen when the picker closes. It answers that the picker is open only once the accessibility service sees the picker's window appear: up to Android 16 a new window of the system (package `android`), on Android 17 a new window of System UI (`com.android.systemui`, window title `IME Switcher Menu`) that takes the focus. Otherwise it fails and says why: the accessibility service is off (it lets the app open its screen from the background and see the picker), Android did not start the screen, the screen never got the focus (the phone must be on and unlocked, with no other window holding the focus), or Android ignored the request and no picker window appeared within 6 seconds.

## `android_run_tasker_task`

Asks Tasker to run one of the user's tasks by name, through Tasker's public interface (the `net.dinglisch.android.tasker.ACTION_TASK` broadcast to the installed Tasker package). Tasker runs the task on its own and ignores a name it does not have, so the tool returns once Tasker has the request.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `task` | string | | The task name, as in Tasker, at most 4000 characters |
| `parameters` | array of strings | | Values the task reads as `%par1`, `%par2`..., at most 10 |
| `variables` | object | | Local variables, lower-case name (`[a-z][a-z0-9_]*`) to string value, at most 20 |

```json
{ "task": "Lights", "parameters": ["on", "50"], "variables": { "room": "kitchen" } }
```

It needs Tasker (`net.dinglisch.android.taskerm`, or the direct-purchase `net.dinglisch.android.tasker`), turned on, with its preference Misc, Allow External Access on, and this app granted Tasker's permission `net.dinglisch.android.tasker.PERMISSION_RUN_TASKS` (Android Settings, Apps, Android Remote Control MCP, Permissions, or `adb shell pm grant <app id> net.dinglisch.android.tasker.PERMISSION_RUN_TASKS`). Each missing piece fails the call with an error that names it and says how to fix it.

## `android_list_tasker_tasks`

Lists the user's named Tasker tasks, `name` and `project`, from Tasker's content provider. Task names come from Tasker, so the result is marked untrusted. It needs Tasker installed and its permission granted, as above; when Tasker gives no list, the error points to Allow External Access.

## `android_start_voice_assistant`

Starts the phone's voice assistant, as its assistant button would. The action is resolved first: when several apps handle it and none is the default for it, Android would only show its app chooser, so the tool starts the phone's default assistant app (Android Settings, Apps, Default apps, Digital assistant app) when that app handles the action, and otherwise starts nothing and fails with the candidate apps, instead of announcing an assistant that did not start. It returns `Voice assistant started (<mode>): <package>`.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `mode` | string | `assist` | `assist` (Android's assist action, the default assistant app) or `voice_command` (the voice command screen) |

```json
{ "mode": "voice_command" }
```

It fails with an action failed error when no app handles the action, when Android would only show its app chooser, or when Android does not start the app.
