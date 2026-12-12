# SMS & MMS

These twelve tools read the conversations, SMS and MMS stored on the phone, send SMS and MMS from its SIMs and wait for an incoming SMS, through Android's telephony provider, `SmsManager` and the `SMS_RECEIVED` broadcast, as an app that is not the default SMS app can. The app never becomes the default SMS app, so the default app of the phone keeps receiving, storing and showing every message, and the tools that change stored messages are refused with the name of that app.

Each tool checks its own permission when it is called and is refused with the name of the missing permission and the adb command that grants it: the reads need `READ_SMS`, the sends `SEND_SMS`, `android_wait_for_sms` needs `RECEIVE_SMS`, and with `READ_PHONE_STATE` the sends check the SIM they are asked to use and `android_get_sms_app_status` lists the SIMs. With `READ_CONTACTS`, every number comes with the contact it belongs to.

## Conversations, boxes and numbers

A conversation is a `thread_id`, as Android groups the SMS and MMS exchanged with the same people, and a `box` is where a message is: `inbox`, `sent`, `draft`, `outbox`, `failed`, or `queued` for an SMS waiting to be sent, while a code Android adds later comes back as `unknown`.

A `number` filter matches the conversations whose participants have that number, in any format, local or international, with spaces or dashes: two numbers match when their last digits agree, up to ten, as soon as both have seven digits or more, a shorter number such as a short code matches only the same digits, and a sender without digits, such as a bank's name, matches the same name in any case. The number becomes the ids of those conversations, and the other filters become fixed conditions on numbers, box codes and dates, while the `text` of `android_search_sms` is bound as an argument, so no input text is ever written into the query.

A `contact` is the `contact_id` and `display_name` of the contact with that number, or `null` when none matches or the Contacts permission is not granted.

## Reading

| Tool | Parameters | Result |
|---|---|---|
| `android_list_sms_threads` | `limit` 1 to 100 (default 20), `offset` | `threads`, each with `thread_id`, `date` of its last message, `message_count`, `unread_count` (unread SMS and MMS), `snippet` (its last message), `participants` (`number` and `contact`) and `has_attachment`, then `offset` and `has_more` |
| `android_search_sms` | see below | `messages`, `offset` and `has_more` |
| `android_get_sms` | `sms_id` | one SMS, with the fields of `android_search_sms` |
| `android_search_mms` | the filters of `android_search_sms` but `text`, `box` without `queued`, `limit` 1 to 50 (default 20) | `messages`, `offset` and `has_more` |
| `android_get_mms` | `mms_id`, `location_id`, `directory` | one MMS, with the fields of `android_search_mms`, see below |
| `android_get_sms_app_status` | | see below |

### `android_search_sms`

| Parameter | Type | Default | Description |
|---|---|---|---|
| `number` | string | | The conversations with this number, in any format, not blank |
| `text` | string | | Messages containing this text, not empty, ignoring case for ASCII letters |
| `box` | string | | One of `inbox`, `sent`, `draft`, `outbox`, `failed` and `queued` |
| `from` | string | | An ISO 8601 date and time with an offset, included |
| `to` | string | | An ISO 8601 date and time with an offset, excluded, after `from` |
| `unread_only` | boolean | `false` | Only the unread messages |
| `thread_id` | integer | | Only this conversation |
| `limit` | integer | `50` | Messages per page, from 1 to 200 |
| `offset` | integer | `0` | Messages to skip |

Each SMS has `sms_id`, `thread_id`, `box`, `number`, the other party, `contact`, `date`, when the phone received or stored it, `date_sent`, when the sender's phone sent it, or `null`, `read`, `status`, the delivery report (`none`, `complete`, `pending`, `failed` or `unknown`), `subscription_id`, the SIM, or `null`, and `body`, newest first, with dates in ISO 8601 and UTC.

```json
{"messages":[{"sms_id":812,"thread_id":31,"box":"inbox","number":"+16505550100","contact":{"contact_id":42,"display_name":"Ann Lee"},"date":"2026-12-11T14:02:10Z","date_sent":"2026-12-11T14:02:08Z","read":false,"status":"none","subscription_id":1,"body":"Your code is 4242"}],"offset":0,"has_more":false}
```

### MMS

Only the downloaded MMS are listed, the ones sent from the phone and the ones received in full, since a received MMS that is not downloaded yet has no content. Each has `mms_id`, `thread_id`, `box`, `date`, `date_sent`, `read`, `subscription_id`, `from`, its sender with `number` and `contact`, or `null` for the phone's own messages, `to`, its recipients, To, Cc and Bcc, `subject`, `text`, the text of its text parts, and `parts`, each with `part_id`, `content_type` and `name`, without the layout part (SMIL).

With `location_id`, a storage location, `android_get_mms` copies every part that is not text into it, under `directory` (default: its root), as `mms_<mms_id>_<part_id>` followed by the extension of the part's name, and each of those parts gets `saved_path`, its path in the location, and `size_bytes`. The original name is not used in the file name, so it does not reach the storage location.

### `android_get_sms_app_status`

Returns `default_sms_package`, the package of the default SMS app, or `null`, `is_default`, which is `false` since this app never takes that role, `role_available`, whether the phone has an SMS role, `permissions`, each of `READ_SMS`, `SEND_SMS`, `RECEIVE_SMS`, `READ_PHONE_STATE` and `READ_CONTACTS` with whether it is granted, `can`, what the tools can do now (`read`, `send`, `wait_for_sms`, `list_sims`, `contact_names` and `mark_read_and_delete`), and `sims`, each with `subscription_id`, the `account_id` of the sends, `sim_slot`, counting from 0, `display_name`, `carrier_name` and `default_for_sms`, or `null` without `READ_PHONE_STATE`.

## Safe sends

`android_send_sms` and `android_send_mms` require `confirm`, and `false` or a missing `confirm` refuses the call with `confirm: must be true, set ONLY after the user explicitly asked for this`, so an agent sets it to `true` only when you asked to send that message to those people. They also require an `idempotency_key` of 1 to 200 characters, with the rules of the [contacts writes](contacts.md#safe-writes): a retry with the same key gets the recorded result and never sends again. As in the contacts and calls tools, a placeholder seen in this session becomes its real value in every argument, and the result shows each number as it was given, so a placeholder stays one.

Each number of `to`, from 1 to 10, is a phone number of 3 to 15 digits with an optional leading `+`, spaces, dots, dashes and parentheses, so codes with `*` or `#`, letters and anything else are refused, and the same number twice is refused. A call sends one message to the numbers it names, and nothing else.

The SIM is `account_id`, a `subscription_id` of `android_get_sms_app_status` (the `account_id` of the calls tools), checked against the active SIMs when `READ_PHONE_STATE` is granted, and without it the default SMS SIM, or the only active SIM; with several SIMs and no default for SMS, the call is refused and asks for `account_id`.

## `android_send_sms`

| Parameter | Type | Default | Description |
|---|---|---|---|
| `to` | array of strings | | 1 to 10 numbers |
| `text` | string | | The message, 1 to 5000 characters, not blank |
| `account_id` | integer | | The SIM to send from |
| `timeout_seconds` | integer | `60` | How long to wait for Android's result, 1 to 120 |
| `idempotency_key` | string | | See safe sends above |
| `confirm` | boolean | | See safe sends above |

A long text is split into the parts the SIM sends, and Android reports the result of each part. The result has `subscription_id` and `results`, one per number, in order, with `number`, `status` and `parts`: `sent` once Android reported every part sent, `failed` with `error` and `error_code` at the first part it did not send (`generic_failure`, `radio_off`, `null_pdu`, `no_service`, `limit_exceeded`, `fdn_check_failure`, `short_code_not_allowed`, `short_code_never_allowed`, `radio_not_available`, `network_reject`, or `error_<code>` for another code of `SmsManager`), or `refused` without a code when Android did not take the message, and `timeout` when Android had not answered within `timeout_seconds`, which happens when the phone asks you to confirm a premium short code. "Sent" means handed to the network, not delivered.

```json
{"subscription_id":1,"results":[{"number":"+1 650 555 0100","status":"sent","parts":1}]}
```

Android stores the sent SMS in the conversation, since this app is not the default SMS app.

## `android_send_mms`

| Parameter | Type | Default | Description |
|---|---|---|---|
| `to` | array of strings | | 1 to 10 numbers, one group message |
| `subject` | string | | At most 200 characters, not blank |
| `text` | string | | At most 5000 characters, not blank |
| `attachments` | array of objects | | Up to 10 files, each a `location_id` and a `path` in it |
| `account_id` | integer | | The SIM to send from |
| `timeout_seconds` | integer | `120` | How long to wait for Android's result, 1 to 300 |
| `idempotency_key` | string | | See safe sends above |
| `confirm` | boolean | | See safe sends above |

An MMS needs a text or an attachment, and each attachment is an image, a video, an audio file or a vCard of at most 5 MiB, read from a storage location. The app writes the message itself, as the SDK has no public way to compose one: a multipart message with a generated layout (SMIL), each attachment, then the text in UTF-8, every recipient as a phone number, the sender left to the carrier and no delivery or read report asked for. A message over the carrier's size limit is refused before anything is sent. MMS travel over mobile data, so they fail with `no_data_network` or `data_disabled` when mobile data is off. The result has the form of `android_send_sms`, with the same status for every number, and the errors are `unspecified`, `invalid_apn`, `unable_connect_mms`, `http_failure`, `io_error`, `retry`, `configuration_error`, `no_data_network`, `invalid_subscription_id`, `inactive_subscription` and `data_disabled`.

## `android_wait_for_sms`

| Parameter | Type | Default | Description |
|---|---|---|---|
| `from` | string | | The sender, a number in any format or a name |
| `pattern` | string | | A regular expression, 1 to 500 characters, found in the text |
| `timeout_seconds` | integer | `60` | How long to wait, 1 to 300 |

Waits for the next SMS that arrives during the call and matches both filters, and returns `received`, then, when it is `true`, `message` with `number`, `contact`, `body` (all its parts), `date`, when it was sent, and `subscription_id`. When nothing matches in time, the result is `{"received":false}`, not an error. The app listens only for the call and only to the system's broadcast, so another app cannot fake an SMS, and the default SMS app stores the message as usual.

## Marking read and deleting

`android_mark_sms_read` takes `sms_id`, `android_delete_sms` takes `sms_id` and `android_delete_mms` takes `mms_id`, the two deletes with `confirm`, which has to be `true` as described in safe sends above. Android lets only the default SMS app change the stored messages and silently drops the changes of any other app, so these tools are refused with `Android lets only the default SMS app (now <package>) mark messages read or delete them, and this app is not it: do it in that app`, and they act only on a phone where this app is the default SMS app, which it cannot become by itself.

## Errors

The error messages never contain a phone number, a text or the cause reported by Android.

| Case | Message |
|---|---|
| Permission missing | `<permission> is not granted: allow it in Android Settings, Apps, Android Remote Control MCP, Permissions, or run adb shell pm grant <app-id> android.permission.<permission>` |
| Invalid argument | `<path>: <rule>`, such as `to[1]: duplicate number` or `pattern: not a valid regular expression` |
| Unknown id | `No message has this id` |
| Unknown SIM | `account_id is not an active SIM: see android_get_sms_app_status` |
| No SIM | `No active SIM can send messages` |
| SIM to choose | `Several SIMs are active and none is the default for SMS: pass account_id (see android_get_sms_app_status)` |
| MMS too large | `The MMS is <size> bytes, over the carrier limit of <limit> bytes: send smaller or fewer attachments` |
| Not the default SMS app | see marking read and deleting above |
| Provider | `The SMS provider could not be read` |
| Refused by Android | `Android refused the SMS action` |

## Privacy Mode

With Privacy Mode on, every `number` is handled as a phone number and the `display_name` of a contact by its source, as in the [calls tools](calls.md#privacy-mode), the `body`, `snippet`, `text` and `subject` of a message and the `name` of an MMS part as free text, and the SIM fields, ids, boxes, dates and statuses are returned unchanged; the result of a send shows the numbers as they were given. With Privacy Mode off, nothing is processed.

## Security

The read tools return the messages of the phone, one-time codes included, and the numbers and names of the people in them, with the untrusted content warning, so unless every client of the server should read them, turn the tools off in Settings, MCP Tools or do not grant `READ_SMS` and `RECEIVE_SMS`. The sends can reach any number, premium short codes included, which the phone asks you to confirm, so they need `confirm: true` and an `idempotency_key`, and the switches of each tool can turn them off.
