# Connectivity

The connectivity tools read the network state of the phone, measure its download speed, and switch Wi-Fi, Bluetooth, mobile data, airplane mode, the hotspot, NFC and location. Reading goes through Android's public APIs; switching goes through the elevated shell (Shizuku or root), under the same rules as an elevated `android_shell_exec`: elevation must be enabled in the Shell settings, the command must not be blocklisted, and it runs at once when allowlisted or after you approve it on the phone. Each command shows in `android_shell_list` and in the server log, and every tool can be turned off in Settings, MCP Tools.

The shell commands were checked in the Android source code from Android 13 to 17. Most are open to the shell user that Shizuku runs as, but Android keeps a few for root, and a tool that meets that refusal fails with permission denied, naming root:

| Command | Android 13 and 14 | Android 15 and later |
|---|---|---|
| `cmd wifi set-wifi-enabled`, `list-networks`, `forget-network` | Shizuku or root | Shizuku or root |
| `cmd wifi connect-network` (`android_connect_wifi`) | root only | Shizuku or root |
| `cmd wifi start-softap`, `stop-softap` (`android_set_hotspot_enabled`) | Shizuku or root | root only |
| `cmd bluetooth_manager`, `svc data`, `cmd connectivity airplane-mode`, `svc nfc`, `cmd location` | Shizuku or root | Shizuku or root |
| `cmd nfc enable-nfc`, `disable-nfc` | absent (Android 13 and 14 have no NFC shell command) | Shizuku or root |

## Network state

`android_get_network_state` takes no parameter and returns the default network (its transports, whether Android validated it and counts it as metered, whether a VPN carries it, its IP addresses, DNS servers, private DNS host and the bandwidth Android estimates for the link), the Wi-Fi connection (name, BSSID, signal, frequency, link speed, Wi-Fi standard), the cellular side (operator, network type, roaming, SIM state) and the state of each switch. Android hides the Wi-Fi name and BSSID from an app without `ACCESS_FINE_LOCATION`, and while location is off, and the result then says which in `ssid_hidden_reason`; the network type needs `READ_PHONE_STATE`. `hotspot_enabled` is always `null`: Android gives apps no way to read the current hotspot state, as its API is for system apps and, since Android 12L, its broadcast is no longer kept for late listeners.

```json
{"active_network":{"transports":["wifi"],"validated":true,"metered":false,"vpn":false,"interface":"wlan0","ip_addresses":["192.168.1.20/24"],"dns_servers":["192.168.1.1"],"private_dns_server":null,"estimated_downlink_kbps":300000,"estimated_uplink_kbps":50000},"wifi":{"ssid":"Home","bssid":"aa:bb:cc:dd:ee:ff","rssi_dbm":-55,"frequency_mhz":5180,"link_speed_mbps":866,"standard":"11ax"},"cellular":{"operator":"Carrier","sim_operator":"Carrier","network_type":"nr","roaming":false,"sim_state":"ready"},"wifi_enabled":true,"bluetooth_enabled":true,"mobile_data_enabled":true,"airplane_mode":false,"nfc_enabled":true,"location_enabled":true,"hotspot_enabled":null}
```

## Speed test

`android_test_network_speed` downloads a URL you give and drops the body, until it ends, `max_megabytes` arrived or `max_seconds` passed, and returns the rate in megabits per second, the time to the first byte, how it stopped (`complete`, `size_limit` or `time_limit`) and Android's bandwidth estimate for the link. It never follows a redirect, so only the URL you gave is ever requested, and a redirect fails with its status. The download settings of the Storage screen apply as they do to `android_download_from_url`: plain HTTP only with Allow HTTP Downloads, and no local network address with Block Local Network Downloads.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `url` | string | required | The `http` or `https` URL of a large file |
| `max_megabytes` | integer | `10` | Stops after this many MiB, from 1 to 100 |
| `max_seconds` | integer | `10` | Stops after this many seconds, from 1 to 30 |

## Switches

`android_set_wifi_enabled`, `android_set_bluetooth_enabled`, `android_set_mobile_data_enabled`, `android_set_airplane_mode`, `android_set_nfc_enabled` and `android_set_location_enabled` take one required boolean, `enabled`. A tool does nothing when the switch is already in that state; otherwise it runs its first command, reads the exit code and the output (Android's commands often exit 0 when they fail), then reads the switch back for up to 8 seconds. When the command does not exist on the phone, fails, or leaves the switch unchanged, the next command runs the same way. When every command failed, the error says what Android did with each one: the exit code, a command it killed (for example "was killed (signal 9, exit 137)"), a command missing on this version, or a switch that did not change, followed by their output.

| Tool | Commands |
|---|---|
| `android_set_wifi_enabled` | `cmd wifi set-wifi-enabled enabled\|disabled`, then `svc wifi enable\|disable` |
| `android_set_bluetooth_enabled` | `cmd bluetooth_manager enable\|disable`, then `svc bluetooth enable\|disable` |
| `android_set_mobile_data_enabled` | `svc data enable\|disable`, then `cmd phone data enable\|disable` |
| `android_set_airplane_mode` | `cmd connectivity airplane-mode enable\|disable` |
| `android_set_nfc_enabled` | `cmd nfc enable-nfc\|disable-nfc '[persist]'`, then `svc nfc enable\|disable` |
| `android_set_location_enabled` | `cmd location set-location-enabled true\|false` |

`android_set_nfc_enabled` tries the NFC service's own command first: on a Pixel with Android 17, Android kills `svc nfc disable` (exit 137) and NFC stays on. Turning NFC off with it is kept after a reboot, as with `svc nfc` and the Settings switch.

`android_set_mobile_data_enabled` reads the switch back the way `android_get_network_state` reports it (`mobile_data_enabled`, the data switch of the SIM Android uses for data). Read the state there: Android keeps the switch per SIM when the SIM has its own setting (`mobile_data` followed by its subscription id), so the global `mobile_data` setting does not move.

`android_set_hotspot_enabled` starts a hotspot with `cmd wifi start-softap` when `enabled` is `true`, with the `ssid` (1 to 32 bytes), `security` (`wpa2` by default, `wpa3`, `wpa3_transition` or `open`), `password` (8 to 63 printable ASCII characters, unless open) and an optional preferred `band` (`2`, `5`, `6` or `any`) you give, and stops the hotspot with `cmd wifi stop-softap` when it is `false`, which also stops one started in Settings. Starting fails when a hotspot is already on (Android refuses a second one), and a password with `open` is refused. Android's command starts the hotspot without sharing the mobile internet through it, as its own help says; sharing the connection stays in Settings, Network & internet, Hotspot & tethering.

## Wi-Fi

`android_scan_wifi_networks` returns the networks around, strongest first, with their name (empty for a hidden network), BSSID, signal, frequency, security types, Wi-Fi standard and how long ago Android saw them. With `fresh` (default `true`) it asks Android for a new scan and waits up to 10 seconds; Android allows about 4 scans every 2 minutes, and when it refuses one the latest results come back with `fresh` set to `false`. It needs `NEARBY_WIFI_DEVICES` and `ACCESS_FINE_LOCATION`, and Android returns no result while location is off. `limit` (default 50, up to 200) caps the list; `count` gives the total.

`android_list_saved_wifi_networks` returns the saved networks with their `network_id`, name and security, never a password. Android pads the names into columns, so spaces at the start or end of a name are lost.

`android_connect_wifi` saves a network and connects to it, then waits up to `wait_seconds` (default 15, 0 not to wait, up to 30) until the phone is on it, and fails if it is not by then (a wrong password, out of range, or still connecting). Without `ACCESS_FINE_LOCATION`, or with location off, Android hides the network name, and the tool then says the connection is not confirmed. A password given as anything but a string is refused, and no error ever repeats it.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `ssid` | string | required | The network name, 1 to 32 bytes |
| `security` | string | `wpa2` with a password, `open` without | `open`, `owe`, `wpa2` or `wpa3` |
| `password` | string | | 8 to 63 printable ASCII characters, for `wpa2` and `wpa3` only |
| `bssid` | string | | An access point MAC address to stick to |
| `hidden` | boolean | `false` | The network does not broadcast its name |
| `metered` | boolean | `false` | Marks the network metered |
| `wait_seconds` | integer | `15` | How long to wait for the connection |

The password never enters a command line: the app writes it to a file of the folder it shares with the elevated shell, the command reads it from there, and the file is deleted as soon as the command ends, so the password is not in the shell log, in `android_shell_list`, in the approval request or in the result. A command that reads a file this way never matches an allowlist pattern with a wildcard, so each connection asks for your approval unless elevation is auto-allowed. WEP networks are not supported.

`android_forget_wifi_network` forgets a saved network, by `network_id` or by `ssid` (every saved network with that name), and Android disconnects from it if it is in use; the tool lists the saved networks in the same command to check it is gone. `android_disconnect_wifi` succeeds when Wi-Fi is not connected and otherwise fails, naming the two ways that exist: Android gives apps no way to disconnect while keeping the network (`WifiManager.disconnect()` always fails for apps targeting Android 10 or later, and `cmd wifi` has no disconnect command), so forget the network or turn Wi-Fi off.

## Bluetooth

`android_list_bluetooth_devices` returns the paired devices with their name, address, type (`classic`, `le`, `dual`), class and the profiles each is connected on (`headset`, `a2dp`, `hearing_aid`, `le_audio`, `hid_device`, `gatt`); the list is empty while Bluetooth is off, and battery levels are not available to apps. It needs `BLUETOOTH_CONNECT`.

`android_connect_bluetooth_device` and `android_disconnect_bluetooth_device` take the `address` of a paired device. They succeed when the device is already in that state; otherwise they fail without changing anything, because Android gives apps no way to do it: the profiles' `connect()` and `disconnect()` are system APIs, and `cmd bluetooth_manager` only offers `enable`, `disable`, `enableBle`, `disableBle` and `wait-for-state`. The error names the ways that exist: open Bluetooth settings with `android_send_intent` (type `activity`, action `android.settings.BLUETOOTH_SETTINGS`) and tap the device, turn the device off and on, or turn Bluetooth off.

## Permissions

| Permission | Used by | Grant it without the screen |
|---|---|---|
| `ACCESS_FINE_LOCATION` | Wi-Fi names, scans, connection check | `adb shell pm grant <package> android.permission.ACCESS_FINE_LOCATION` |
| `NEARBY_WIFI_DEVICES` | scans | `adb shell pm grant <package> android.permission.NEARBY_WIFI_DEVICES` |
| `BLUETOOTH_CONNECT` | paired devices | `adb shell pm grant <package> android.permission.BLUETOOTH_CONNECT` |
| `READ_PHONE_STATE` | cellular network type | `adb shell pm grant <package> android.permission.READ_PHONE_STATE` |

Switching radios needs no permission of the app: it needs the elevated shell. Anyone with access to the server can cut the phone off its networks with these tools, including the network the server is reached through, so turn off in Settings, MCP Tools the ones you do not need.
