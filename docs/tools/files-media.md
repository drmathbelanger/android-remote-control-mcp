# Storage and media

These tools reach the files of shared storage by absolute path, search and manage the gallery, print a document and send media to another screen. The path tools work anywhere in shared storage, the primary storage of the user (`/storage/emulated/0`) and every mounted SD card, once All files access is granted, while the [file tools](files.md) keep working with their storage locations and need no special access.

All files access is a special access Android grants once, on the device in Settings, Apps, Special app access, All files access, or from a computer with `adb shell appops set <app-id> MANAGE_EXTERNAL_STORAGE allow`, and `android_get_all_files_access_status` returns that command with the right app id. Every path is checked before it is used: it must be absolute, it must not contain `..`, symbolic links are resolved and must stay inside a mounted volume, and the folders where apps keep their own files, `Android/data` and `Android/obb`, are refused in any case, so no path reaches the private data of this app, of another app or of the system. What moves through the connection, text read by lines, content written or appended, is held to the file size limit, 50 MB unless you change it, as described in the [configuration](../guides/configuration.md).

The path tools and the storage locations of the file tools do not always see the same files. The built-in location `builtin:downloads` lists only the files the app created in `Download` through `MediaStore`, so a file put there by a path tool, by adb or by another app does not appear in `android_list_files` or `android_read_file` of that location, nor in any tool that takes a file of that location, which then answers that the file is not found. The path tools see every file of `Download`, those of the location included, so a file of `Download` the location does not show is reached by its absolute path, such as `/storage/emulated/0/Download/report.pdf`.

## `android_get_all_files_access_status`

Says whether All files access is granted, gives the adb command and the place in Settings that grant it, and lists the mounted volumes, with no arguments.

| Field | Description |
|---|---|
| `granted` | Whether All files access is granted |
| `grant_command` | The adb command that grants it |
| `grant_on_device` | Where to grant it on the device |
| `volumes` | Each mounted volume: `path`, `description`, `primary`, `removable`, `read_only` |

```json
{"granted":true,"grant_command":"adb shell appops set com.danielealbano.androidremotecontrolmcp MANAGE_EXTERNAL_STORAGE allow","grant_on_device":"Settings > Apps > Special app access > All files access","volumes":[{"path":"/storage/emulated/0","description":"Internal shared storage","primary":true,"removable":false,"read_only":false}]}
```

## `android_list_path`

Lists a folder, folders first and then files, each group in name order, one page at a time, with the fields of `android_list_files`, where `path` is the absolute path of each entry.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `path` | string | | The absolute path of the folder |
| `offset` | integer | `0` | How many entries to skip |
| `limit` | integer | `200` | How many entries to return, 1 to 200 |

## `android_stat_path`

Describes one path: its real path once links are resolved, `name`, `is_directory`, `is_file`, `size`, `last_modified`, `mime_type`, `readable`, `writable`, `hidden`, `child_count` for a folder, and `volume_root`, the root of its volume.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `path` | string | | The absolute path |

## `android_read_path`

Reads a file in pages: with `encoding` `text` it returns numbered lines, as `android_read_file` does, held to the file size limit, and with `base64` it returns a chunk of bytes of any file, encoded in Base64, with `total_size` and `has_more`.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `path` | string | | The absolute path of the file |
| `encoding` | string | `text` | `text` or `base64` |
| `offset` | integer | `1` | With `text`, the first line, counting from 1 |
| `limit` | integer | `200` | With `text`, how many lines, 1 to 200 |
| `byte_offset` | integer | `0` | With `base64`, the first byte, counting from 0 |
| `byte_count` | integer | `262144` | With `base64`, how many bytes, 1 to 262144 |

```json
{"byte_offset":0,"byte_count":262144,"total_size":1048576,"has_more":true,"base64":"/9j/4AAQSkZJRgABAQ..."}
```

## `android_write_path`

Writes a file, creating it and any missing folder and replacing what it held, from UTF-8 text or from Base64 bytes, and returns its real path and size.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `path` | string | | The absolute path of the file |
| `content` | string | | What to write, empty for an empty file |
| `encoding` | string | `text` | `text` for UTF-8 text, `base64` for bytes |

## `android_append_path`

Adds content to the end of an existing file, the size limit applying to the file as it is after appending, and returns its new size.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `path` | string | | The absolute path of an existing file |
| `content` | string | | What to add |
| `encoding` | string | `text` | `text` or `base64` |

## `android_copy_path`

Copies a file, or a folder with everything in it, up to 10,000 entries, creating the missing folders of the destination. A folder copied onto an existing folder merges into it, symbolic links are never copied and the result counts them, and an existing destination is replaced only with `overwrite`.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `source` | string | | The absolute path of the file or folder |
| `destination` | string | | The absolute path it gets, the new name included |
| `overwrite` | boolean | `false` | Replaces an existing destination |

## `android_move_path`

Moves or renames a file or a folder, creating the missing folders of the destination, where an existing destination is replaced only with `overwrite`, a volume root cannot move, and a folder with entries cannot move to another volume, which takes a copy followed by a delete.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `source` | string | | The absolute path of the file or folder |
| `destination` | string | | The absolute path it gets |
| `overwrite` | boolean | `false` | Replaces an existing destination |

## `android_delete_path`

Deletes a file or an empty folder, or with `recursive` a folder and everything in it, up to 10,000 entries, at once and for good, since nothing goes to a trash, while a volume root is always refused.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `path` | string | | The absolute path |
| `recursive` | boolean | `false` | Deletes a folder with everything in it |

## `android_make_directory`

Creates a folder and its missing parents, and says so when the folder already exists.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `path` | string | | The absolute path of the folder |

## `android_search_paths`

Finds the files and folders below a folder whose names match a glob, where `*` matches any run of characters and `?` one character, ignoring case, breadth first and each folder in name order. Symbolic links are not followed, the private folders of apps are not entered, and a search stops after looking at 20,000 entries, which `scan_truncated` reports.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `path` | string | | The absolute path of the folder to search in |
| `name` | string | `*` | The glob on the names, such as `*.pdf` |
| `type` | string | `any` | `file`, `directory` or `any` |
| `max_depth` | integer | `8` | How many folder levels to look into, 1 meaning the folder itself, up to 32 |
| `offset` | integer | `0` | How many matches to skip |
| `limit` | integer | `100` | How many matches to return, 1 to 200 |

## `android_search_media`

Searches the gallery through `MediaStore`, newest first, and returns for each item its `id`, `media_type`, `uri`, `name`, `mime_type`, `size`, `date_taken` and `date_modified` in epoch milliseconds, `width`, `height`, `duration_ms`, `album`, `relative_path` and `volume`. It reads the kinds the app may read, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO` and `READ_MEDIA_AUDIO`, the photos and videos you picked with the limited access of Android 14, or everything with All files access, and a search of `any` kind leaves out the kinds it cannot read and lists them in `skipped_types`.

A search near a point keeps the photos and videos taken within `radius_meters` of it, reading the location from each file, which Android allows only with `ACCESS_MEDIA_LOCATION`, granted with `adb shell pm grant <app-id> android.permission.ACCESS_MEDIA_LOCATION`. It reads the location of at most 500 items per call, newest first after the other filters, and `location_scan_truncated` says when it stopped there, so narrowing the period helps, and each match carries its `location`.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `media_type` | string | `any` | `image`, `video`, `audio` or `any` |
| `name` | string | | Text the file name contains, ignoring case, with `%` and `_` matched as they are |
| `album` | string | | The exact album name, as `android_list_media_albums` returns it |
| `taken_after` | string | | An ISO-8601 date-time with offset, such as `2026-07-01T00:00:00Z` |
| `taken_before` | string | | An ISO-8601 date-time with offset |
| `min_size` | integer | | The smallest size, in bytes |
| `max_size` | integer | | The largest size, in bytes |
| `near_latitude` | number | | The latitude of the point, -90 to 90 |
| `near_longitude` | number | | The longitude of the point, -180 to 180 |
| `radius_meters` | number | | The radius around the point, above 0 and up to 1,000,000 |
| `offset` | integer | `0` | How many matches to skip |
| `limit` | integer | `50` | How many matches to return, 1 to 200 |

`near_latitude`, `near_longitude` and `radius_meters` go together, and they apply to photos and videos only.

## `android_get_media_details`

Returns one gallery item by its `id`, with the fields of `android_search_media`, its `metadata`, the EXIF tags of a photo (camera make and model, lens, exposure, aperture, ISO, focal length, flash, white balance, orientation, dimensions, date and offset) or the metadata of a video or audio file (duration, MIME type, date, bit rate, video size and rotation, frame rate, title, artist, album, genre, year), and where it was taken, as `location` with its `location_status`: `available`, `none`, or `hidden` when Android hides it because `ACCESS_MEDIA_LOCATION` is not granted, which `location_hint` then explains.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `id` | integer | | The media id, from `android_search_media` |

## `android_list_media_albums`

Lists the albums of the gallery, the folders holding images, videos or audio, in name order, each with its `name`, `bucket_id`, `relative_path`, its `count`, a count for each kind such as `image_count`, and `latest_date_taken`.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `media_type` | string | `any` | `image`, `video`, `audio` or `any` |

## `android_delete_media`

Deletes the photos and videos with the given ids, and only them, at once and for good, without the confirmation Android otherwise asks for, which needs All files access: without it the tool refuses and deletes nothing. Each id reports `deleted`, `not_found`, `not_a_photo_or_video` (an audio file), or `android_confirmation_required` when Android still refused, and `deleted` counts the deletions.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `ids` | array of integers | | The media ids, 1 to 100 |

## `android_print_file`

Opens the print screen of Android on the device for a PDF or an image, given by its path, which needs All files access, or by the `media_id` of a gallery image. Android shows that screen every time and nothing prints until someone chooses a printer and taps Print there, so the tool only opens it and cannot tell whether the document printed. A PDF is passed as it is, and an image is fitted whole on one page.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `path` | string | | The absolute path of a PDF or an image |
| `media_id` | integer | | Or the id of a gallery image |

## `android_list_media_routes`

Lists the media outputs Android offers this app through the framework `MediaRouter2`, without Google Play Services: the speaker of the phone, Bluetooth, wired and USB devices, and the TVs and speakers a route provider installed on the phone publishes, so a Cast device appears only when such a provider publishes it. Each route has its `id`, `name`, `description`, `type` (Android 14 and later), `features`, `connection_state`, `system_route`, `selected`, `volume` and `volume_max`.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `scan_ms` | integer | `3000` | How long to scan, in milliseconds, 0 to 10000 |

## `android_select_media_route`

Asks Android to move the media session of this app to a route. It never moves the playback of another app nor mirrors the screen, and Android ignores the request for the outputs of the phone itself when it needs a system permission, which the tool reports when Android does not confirm within `timeout_ms`, pointing to `android_open_cast_settings`.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `route_id` | string | | The route, from `android_list_media_routes` |
| `scan_ms` | integer | `3000` | How long to look for the route, 0 to 10000 |
| `timeout_ms` | integer | `5000` | How long to wait for the answer of Android, 1000 to 15000 |

## `android_open_cast_settings`

Opens on the device the Cast screen of Android, which mirrors the screen to a TV, or with `screen` `output_switcher` the media output switcher (Android 14 and later), where the user chooses the TV or the output, as Android asks every time.

Android shows the output switcher only for an app in the foreground, so the tool brings a brief invisible screen of the app to the front, which opens the switcher and closes at once, while the switcher stays open. When Android does not let that screen come to the front within 3 seconds, which happens when starting it from the background is blocked, for instance with the accessibility service of the app turned off, the error says so; when it came to the front and Android still refused, the error says that instead; and only on a phone older than Android 14 does the error say that the switcher needs Android 14 or later.

| Parameter | Type | Default | Description |
|---|---|---|---|
| `screen` | string | `cast` | `cast` or `output_switcher` |

## Errors

| Error | When |
|---|---|
| Invalid params | A required parameter is missing or out of range, a path is relative or contains `..` or a NUL character, `encoding`, `type`, `media_type` or `screen` is unknown, the content is not valid Base64, a date is not ISO-8601 with an offset, the location filters are incomplete or out of range, the destination of a copy or a move is inside its source, a volume root is moved or deleted, or a file is neither a PDF nor an image |
| Permission denied | All files access is not granted, a path leads outside shared storage or into `Android/data` or `Android/obb`, a volume is mounted read-only, the app may not read the asked media kind, or `ACCESS_MEDIA_LOCATION` is missing for a search near a point |
| Action failed | A path does not exist or is not of the expected kind, a destination exists without `overwrite`, a folder is not empty without `recursive`, a tree holds more than 10,000 entries, content exceeds the file size limit, a media id is not visible to the app, the device cannot print, the Cast screen or the output switcher cannot open, or a route is not found |
