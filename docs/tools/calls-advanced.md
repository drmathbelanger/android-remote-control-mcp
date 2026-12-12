# Calls (advanced)

These fourteen tools complete the [calls](calls.md) tools: they write and delete call log entries, send USSD codes, turn the speakerphone on and off and mute the microphone during a call, send DTMF tones, manage the blocked numbers and read the voicemails, through Android's public APIs as an app without the role of default dialer can. Each one checks the Android access it needs when it runs, and a missing one is refused with an error that names it and says how to grant it.

| Tool | What it does | Android access |
|---|---|---|
| `android_add_call_log_entry` | Writes a call log entry | `WRITE_CALL_LOG` |
| `android_delete_call_log_entries` | Deletes call log entries by id or by an explicit filter | `WRITE_CALL_LOG`, and the [calls](calls.md) permissions for a filter |
| `android_send_ussd` | Sends a USSD code and returns the network's answer | `CALL_PHONE` (Calls permission) |
| `android_get_call_audio_state` | Reads the call audio: mode, speakerphone, devices, microphone mute | None |
| `android_set_call_speakerphone` | Turns the speakerphone of the call on or off | None, or the call companion (see below) |
| `android_set_call_muted` | Mutes or unmutes the microphone of the call | `MODIFY_AUDIO_SETTINGS` (granted at install), or the call companion |
| `android_send_dtmf` | Sends DTMF tones on the active call | The call companion |
| `android_list_blocked_numbers`, `android_block_number`, `android_unblock_number` | The phone's blocked numbers | The `WRITE_SMS` app op (see below), or the default phone app, default SMS app or a carrier app |
| `android_list_voicemails`, `android_get_voicemail`, `android_delete_voicemail` | The phone's voicemails | Default phone app or carrier app |
| `android_get_voicemail_number` | Each SIM's voicemail number | `READ_PHONE_STATE` (Calls permission) |

## Granting the accesses

`WRITE_CALL_LOG` is a runtime permission:

```sh
adb shell pm grant <package> android.permission.WRITE_CALL_LOG
```

The **call companion** is how Android lets an app that is not the phone app send DTMF tones and route or mute a SIM call: Telecom then binds the app's call companion service (an `InCallService` that shows nothing and never acts by itself) while calls exist. Telecom binds it only once the app may manage ongoing calls, from the next call on:

```sh
adb shell appops set <package> MANAGE_ONGOING_CALLS allow
```

`companion_connected` in `android_get_call_audio_state` tells whether Telecom has bound it.

The voicemails cannot be granted: Android gives them only to the default phone app and carrier apps, and this app is neither, so these tools refuse with an error that says so on a normal phone. The blocked numbers are given to the default phone app, the default SMS app and carrier apps, and also to an app allowed to write SMS, which is how this app gets them (measured on Android 17); that app op also lets the app write the SMS database:

```sh
adb shell appops set <package> WRITE_SMS allow
```

## Safe actions

`android_delete_call_log_entries`, `android_send_ussd`, `android_set_call_speakerphone`, `android_set_call_muted`, `android_send_dtmf` and `android_delete_voicemail` require `confirm`, with the rules of the [calls actions](calls.md#safe-actions). `android_add_call_log_entry`, `android_send_ussd` and `android_send_dtmf` also require an `idempotency_key`, with the rules of the [contacts writes](contacts.md#safe-writes), so a retry with the same key never writes, sends or dials twice. A placeholder seen in this session becomes its real value in every argument.

## `android_add_call_log_entry`

| Parameter | Type | Default | Description |
|---|---|---|---|
| `number` | string | | The number of the call, not blank, at most 64 characters |
| `type` | string | | One of `incoming`, `outgoing`, `missed`, `rejected`, `blocked` and `answered_elsewhere` |
| `date` | string | now | An ISO 8601 date and time with an offset |
| `duration_seconds` | integer | `0` | From 0 to 86400 |
| `account_id` | integer | | The SIM of the call, from `android_list_phone_accounts` |
| `read` | boolean | `true` | Whether the entry is already seen |
| `idempotency_key` | string | | See safe actions above |

Returns `{"call_id": 118}`.

## `android_delete_call_log_entries`

Deletes either the entries of `call_ids`, from 1 to 1000 ids, or every entry matching a filter of `number`, `types`, `from` and `to`, which work as in `android_search_call_log`, with at least one of them: nothing is ever deleted by default, and `call_ids` with a filter is refused. A filter deletes at most 1000 entries per call, and `has_more` is `true` when more entries match, so the same call can be repeated. Voicemail entries are never deleted, since Android hides them.

```json
{ "number": "+16505550100", "types": ["missed"], "confirm": true }
```

Returns `{"deleted": 3, "has_more": false}`.

## `android_send_ussd`

Sends `code`, which starts with `*` or `#`, ends with `#` and holds only digits, `*` and `#` (2 to 64 characters), on the SIM of `account_id` or the default SIM, and waits up to 30 seconds for the answer, returned in `response` with the untrusted-content warning, since it is carrier text. The codes of supplementary services, which Android would run as call settings rather than send to the network, are refused: call forwarding (21, 61, 62, 67, 002, 004), call barring (33, 35, 330, 331, 332, 333, 351, 353), call waiting (43), caller id (30, 31, 76, 77), the network password, PIN and PUK changes (03, 04, 042, 05, 052), and the codes Android's IMS stack runs as settings (forwarding with a timer 22, barring of numbers 156 and of anonymous calls 157).

| Case | Message |
|---|---|
| The request failed | `The USSD request failed: the network did not complete it, or Android refused it (for example another request in progress, or a carrier that does not allow USSD from apps)` |
| Telephony unavailable | `The phone's telephony service is unavailable: the USSD request was not sent` |
| Another code from Android | `Android refused the USSD request (code N)` |
| No answer within 30 seconds | `No USSD answer within 30 s: the network may still have processed the request` |

These failures, and a Privacy Mode failure on the answer, are recorded under the `idempotency_key`, so a retry gets the same error and never sends the code again.

## In-call audio

`android_get_call_audio_state` returns `mode` (`in_call` during a SIM call, `in_communication` during a VoIP call, `normal`, `ringtone`, `call_screening`, `call_redirect`, `communication_redirect` or `other`), `in_call`, `speakerphone`, `communication_device` and `available_devices` (`earpiece`, `speaker`, `speaker_safe`, `wired_headset`, `wired_headphones`, `usb_headset`, `bluetooth`, `bluetooth_le`, `bluetooth_le_speaker`, `hearing_aid` or `other`), `microphone_muted` and `companion_connected`.

`android_set_call_speakerphone` takes `on` and `android_set_call_muted` takes `muted`, both booleans, with `confirm`. Both need a call in progress (Telecom binds the call companion only while a call exists), go through the call companion when Telecom has bound it and otherwise through Android's audio manager, then read the state back for up to 1 second and return it: a change that Android did not apply is an error, never a success. During a SIM call, Android usually lets only the phone app change the route of the call, so without the call companion the speakerphone change is often refused by the phone, and the request this app made is then withdrawn.

## `android_send_dtmf`

Plays `digits` on the active call, each tone for 250 ms: `0` to `9`, `*` and `#`, with `,` for a pause of 2 seconds, up to 32 characters. It needs a call in progress, refused with `No call in progress: the speakerphone, the mute and DTMF tones apply to a call` otherwise, and the call companion: without it, it is refused with the command above, since Android offers no other public way for an app that is not the phone app, and Telecom shares only the SIM calls that started after the app op was allowed. To dial digits once a call connects, `android_place_call` accepts a number with `,` pauses, such as `+16505550100,,1`. Returns `{"status": "sent"}`.

## Blocked numbers

| Tool | Parameters | Result |
|---|---|---|
| `android_list_blocked_numbers` | `limit` (1 to 200, default 50), `offset` | `blocked_numbers`, each with `blocked_id`, `number`, `e164_number` and `contact`, then `offset` and `has_more`, with the untrusted-content warning |
| `android_block_number` | `number`, a phone number: 3 to 15 digits, `+` allowed first, with spaces, dashes, dots or parentheses | `blocked_id`, `null` when the number was already blocked in another form, and `already_blocked` |
| `android_unblock_number` | `number`, a phone number with the same rule, or `blocked_id`, which removes any entry, also one that is not a phone number; exactly one of them | `unblocked`, the rows removed, 0 when nothing matched |

Another `number` is refused with `number: expected a phone number of 3 to 15 digits, + allowed first, with spaces, dashes, dots or parentheses`.

## Voicemails

| Tool | Parameters | Result |
|---|---|---|
| `android_list_voicemails` | `limit` (1 to 200, default 50), `offset` | `voicemails`, newest first, each with `voicemail_id`, `number`, `contact`, `date`, `duration_seconds`, `read`, `transcription`, `has_audio` and `mime_type`, then `offset` and `has_more` |
| `android_get_voicemail` | `voicemail_id`, and `location_id` with `path` to save the audio in a [storage location](files.md) | `voicemail` and `audio_bytes`, `null` when the audio was not saved |
| `android_delete_voicemail` | `voicemail_id`, `confirm` | `status`: `deleted` |
| `android_get_voicemail_number` | | `sims`, each with `account_id`, `sim_slot`, `number` and `alpha_tag`, the carrier's label, `null` when the carrier does not provide them |

Numbers go through Privacy Mode like the numbers of the [calls](calls.md) tools, and the transcriptions and USSD answers like the other texts read from the device.
