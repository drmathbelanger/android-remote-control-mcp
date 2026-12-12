# Audio and media

These nineteen tools read and change the phone's volumes, ringer mode and Do Not Disturb, control the media players, play sounds, speak text aloud, record the microphone and make the phone vibrate. The sound, the speech, the recording and the vibration they start keep going between two calls, one of each at a time, and the app releases all of them when the MCP server stops.

| Tool | What it does |
|---|---|
| `android_get_audio_state` | Every stream's volume, the ringer mode, Do Not Disturb, whether music plays, the audio mode and the output devices |
| `android_set_volume` | Sets a stream's volume to a level or a percent |
| `android_adjust_volume` | Raises or lowers a stream by steps, or mutes, unmutes or toggles its mute |
| `android_set_ringer_mode` | Normal, vibrate or silent |
| `android_get_do_not_disturb` | The Do Not Disturb mode, and whether the app may change it |
| `android_set_do_not_disturb` | Off, priority, alarms or total silence |
| `android_list_media_sessions` | The active media players and what they play |
| `android_media_control` | Play, pause, next, previous, stop, fast forward, rewind or seek on a player |
| `android_play_audio` | Plays a sound from a URL or a storage location file |
| `android_stop_audio` | Stops that sound |
| `android_get_audio_playback_state` | The state of that sound |
| `android_speak_text` | Speaks a text with the text-to-speech engine |
| `android_stop_speaking` | Stops the speech |
| `android_list_tts_voices` | The voices of the text-to-speech engine |
| `android_start_audio_recording` | Records the microphone into a storage location file |
| `android_stop_audio_recording` | Stops the recording and closes its file |
| `android_get_audio_recording_state` | The running recording, else the last one |
| `android_vibrate` | One vibration, or a pattern |
| `android_cancel_vibration` | Stops the vibration |

## Volume, ringer mode and Do Not Disturb

The streams are `music` (media), `ring`, `notification`, `alarm`, `voice_call`, `system`, `dtmf` and `accessibility`. A level is an index between the stream's `min` and `max`, which `android_get_audio_state` returns with each stream's current level, its percent and whether it is muted; its result carries the untrusted content warning, because the output devices report their own names, which go through Privacy Mode when it is on.

| Tool | Parameter | Type | Default | Description |
|---|---|---|---|---|
| `android_set_volume` | `stream` | string | required | The stream |
| | `level` | integer | | The index to set, within the stream's range |
| | `percent` | integer | | The percent of the range to set, 0 to 100, instead of `level` |
| | `show_ui` | boolean | `false` | Shows Android's volume panel |
| `android_adjust_volume` | `stream` | string | required | The stream |
| | `direction` | string | required | `raise`, `lower`, `mute`, `unmute` or `toggle_mute` |
| | `steps` | integer | `1` | How many steps `raise` and `lower` take, 1 to 50 |
| | `show_ui` | boolean | `false` | Shows Android's volume panel |
| `android_set_ringer_mode` | `mode` | string | required | `normal`, `vibrate` or `silent` |
| `android_set_do_not_disturb` | `mode` | string | required | `off`, `priority` (only priority interruptions), `alarms` (only alarms) or `total_silence` |

```json
{ "stream": "music", "percent": 40 }
```

```json
{"stream":"music","volume":6,"min":0,"max":15,"percent":40,"muted":false,"requested":6,"also_changed":[]}
```

Each change returns what Android applied, which can differ from the request: `android_set_ringer_mode` reports `silent` when a phone without vibrator is asked for `vibrate`. Android ties some streams to others, and which ones depends on the phone: on a Pixel the `accessibility` stream follows `music`, so setting one moves the other. `android_set_volume` and `android_adjust_volume` read every stream again after the change and list in `also_changed` the other streams whose level or mute moved, each with its new volume and its `previous` level, so that an agent restoring volumes sets them in the right order. Changing Do Not Disturb, silencing the ringer, and muting the ring or notification stream need the Do Not Disturb access, which the user gives in Android Settings, Notifications, Do Not Disturb access, or with `adb shell cmd notification allow_dnd <app-id>`; without it the call fails with permission denied naming that command. A device with a fixed volume refuses every volume change with an action failed error.

## Media players

`android_list_media_sessions` lists the players that have an active media session, highest priority first, with their app, state (`playing`, `paused`, `buffering`, …), title, artist, album, duration, position and the actions they support. Android lists media sessions only to an enabled notification listener, so it needs the notification access the notification tools use, and it fails with permission denied without it. Its result carries the untrusted content warning, and with Privacy Mode on the titles, artists, albums and app names go through it.

`android_media_control` takes an `action` (`play`, `pause`, `play_pause`, `next`, `previous`, `stop`, `fast_forward`, `rewind` or `seek_to`), an optional `package_name` from that list, and `position_ms` for `seek_to` only. Without a `package_name` it picks the player playing, else the first session; when no session is reachable it sends the matching media key to Android instead, which reaches the app that last played, and says so. `seek_to` needs a session whose player supports seeking.

```json
{ "action": "seek_to", "package_name": "com.example.player", "position_ms": 90000 }
```

## Playing sounds

`android_play_audio` plays one sound at a time and returns once it plays, within 30 seconds; a new call replaces the sound playing.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `url` | string | | An HTTP or HTTPS URL of a sound or stream |
| `location_id`, `path` | string | | A file of a storage location, instead of `url` |
| `loop` | boolean | `false` | Repeats the sound until `android_stop_audio` |
| `volume` | number | `1` | The player's volume, 0 to 1, on top of the stream's volume |
| `usage` | string | `media` | `media`, `alarm`, `notification` or `assistant`, which picks the stream whose volume applies |

A URL follows the download settings: plain HTTP needs Allow HTTP Downloads, and with Block local network downloads on, a URL whose host resolves to a local network address is refused. Android's player fetches the URL itself: it refuses redirects to another host or protocol, it looks the host up again on its own (so the local network check holds for the address seen at the call), and the setting that accepts unverified HTTPS certificates does not apply. A storage file is read whole, within the file size limit of the settings, and played from memory. `android_get_audio_playback_state` returns `idle`, `preparing`, `playing`, `completed`, `stopped` or `error` with the source, the position and the duration, and `android_stop_audio` stops the sound.

## Speaking

`android_speak_text` speaks with the phone's text-to-speech engine, which the app starts on first use and keeps ready until the server stops.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `text` | string | required | The text, 1 to 4,000 characters; placeholders of Privacy Mode are resolved |
| `language` | string | the engine's | A BCP 47 tag, such as `fr-CA` |
| `voice` | string | the engine's | A voice name from `android_list_tts_voices` |
| `rate`, `pitch` | number | `1` | 0.1 to 4, where 1 is normal |
| `queue` | string | `flush` | `flush` replaces the speech in progress, `add` speaks after it |
| `wait_until_done` | boolean | `false` | Returns when the speech ends, after 120 seconds at most |

It returns an `utterance_id` and `finished`, true only when the call waited for the end. It fails with an action failed error when no engine is installed or enabled, or when the engine has no voice for the language or the voice asked. `android_list_tts_voices` returns the engine, its default voice and its voices, with their locale, quality and latency (from 100, very low, to 500, very high), whether they need the network and whether they are installed; `language` filters them by locale prefix and `limit` caps them (100 by default, at most 1,000). Its result carries the untrusted content warning.

## Recording the microphone

`android_start_audio_recording` records the microphone alone into a file of a storage location that allows writing, in a foreground service of type microphone, which Android requires to record while the app is not on screen; the phone shows its notification and Android's microphone indicator while it runs.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `location_id`, `path` | string | required | The file to write, created or overwritten (even when Android then refuses the microphone) |
| `format` | string | `m4a` | `m4a` (AAC, 44.1 kHz), `ogg` (Opus, 48 kHz) or `3gp` (AMR narrowband) |
| `source` | string | `mic` | `mic`, `voice_recognition`, `camcorder` or `unprocessed` |
| `max_duration_seconds` | integer | `300` | 1 to 3,600 |

The recording stops at `android_stop_audio_recording`, at its maximum duration, at the file size limit of the settings, or when the server stops; `android_get_audio_recording_state` then returns why (`requested`, `max_duration`, `max_file_size`, `server_stopped`, `service_stopped` or `error`) with the file size. One recording runs at a time.

It needs the microphone permission, `RECORD_AUDIO`, granted with `adb shell pm grant <app-id> android.permission.RECORD_AUDIO`. Since Android 14 a recording must start while the app may come to the foreground: the app starts its service directly, and when Android refuses, it opens itself for a moment to start it, which Android allows from the background when the app's accessibility service is enabled. When both fail the call fails with permission denied saying so. When Android lets the recording run but feeds it silence, because another app holds the microphone or the app is not allowed to use it at that moment, the result says `"silenced": true` with a warning.

## Vibration

`android_vibrate` takes either `duration_ms` (1 to 10,000) with an optional `amplitude` (1 to 255), or a `pattern` of alternating wait and vibrate durations in milliseconds, starting with a wait, up to 64 steps and 60 seconds in all, with optional `amplitudes` (0 to 255 per step, 0 being off) and `repeat`, the index to loop from until `android_cancel_vibration` (-1, the default, plays it once). `usage` is `alarm` (the default, which vibrates in silent mode too), `notification`, `ringtone`, `touch` or `media`. A vibrator without amplitude control ignores the strengths, and the result says so; a device without vibrator fails with an action failed error.

```json
{ "pattern": [0, 300, 200, 300], "amplitudes": [0, 255, 0, 128], "repeat": -1 }
```

Anyone who can reach these tools can play sounds, speak and record the room around the phone, so they belong on a server with authentication on; each one can be turned off in Settings, MCP Tools.
