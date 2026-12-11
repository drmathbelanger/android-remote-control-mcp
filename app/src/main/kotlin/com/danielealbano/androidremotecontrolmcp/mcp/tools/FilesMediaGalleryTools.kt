package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.media.ACCESS_MEDIA_LOCATION
import com.danielealbano.androidremotecontrolmcp.services.media.DEFAULT_MEDIA_PAGE
import com.danielealbano.androidremotecontrolmcp.services.media.GeoCircle
import com.danielealbano.androidremotecontrolmcp.services.media.MAX_LOCATION_SCAN
import com.danielealbano.androidremotecontrolmcp.services.media.MediaDeleteOutcome
import com.danielealbano.androidremotecontrolmcp.services.media.MediaItem
import com.danielealbano.androidremotecontrolmcp.services.media.MediaKind
import com.danielealbano.androidremotecontrolmcp.services.media.MediaLibrary
import com.danielealbano.androidremotecontrolmcp.services.media.MediaLocation
import com.danielealbano.androidremotecontrolmcp.services.media.MediaLocationStatus
import com.danielealbano.androidremotecontrolmcp.services.media.MediaQuery
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedStorageAccess
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.allFilesAccessMissingMessage
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

private const val PARAM_MEDIA_TYPE = "media_type"
private const val MEDIA_TYPE_ANY = "any"
private const val MAX_MEDIA_PAGE = 200
private const val MAX_LATITUDE = 90.0
private const val MAX_LONGITUDE = 180.0
private const val MAX_RADIUS_METERS = 1_000_000.0
private val MEDIA_TYPES = MediaKind.entries.map { it.jsonValue } + MEDIA_TYPE_ANY

/** The `pm grant` command that gives [permission] to [packageName]. */
internal fun grantCommand(
    packageName: String,
    permission: String,
): String = "adb shell pm grant $packageName $permission"

/** The kinds the `media_type` argument names: one kind, or all of them for `any`. */
internal fun mediaKindsOf(arguments: JsonObject?): Set<MediaKind> {
    val name = McpToolUtils.optionalString(arguments, PARAM_MEDIA_TYPE, MEDIA_TYPE_ANY)
    val kind = MediaKind.entries.firstOrNull { it.jsonValue == name }
    return when {
        name == MEDIA_TYPE_ANY -> MediaKind.entries.toSet()
        kind != null -> setOf(kind)
        else -> throw McpToolException.InvalidParams("Parameter '$PARAM_MEDIA_TYPE' must be one of $MEDIA_TYPES")
    }
}

/**
 * The kinds of [requested] the app may read. The unreadable kinds are left out (a search for `any` reports them as
 * skipped); none readable at all is an error naming the permissions to grant.
 */
internal fun readableKindsOrThrow(
    library: MediaLibrary,
    requested: Set<MediaKind>,
    packageName: String,
): Set<MediaKind> {
    val readable = requested intersect library.readableKinds()
    if (readable.isEmpty()) {
        val missing = requested - readable
        val grants = missing.joinToString("; ") { grantCommand(packageName, it.readPermission) }
        throw McpToolException.PermissionDenied(
            "The app may not read ${missing.joinToString { it.jsonValue }} media. Grant it with: $grants " +
                "(or grant All files access)",
        )
    }
    return readable
}

/** The epoch milliseconds of the optional ISO-8601 date-time parameter [name], or null. */
private fun optionalInstantMs(
    arguments: JsonObject?,
    name: String,
): Long? =
    optionalStringOrNull(arguments, name)?.let { text ->
        try {
            OffsetDateTime.parse(text).toInstant().toEpochMilli()
        } catch (e: DateTimeParseException) {
            throw McpToolException.InvalidParams(
                "Parameter '$name' must be an ISO-8601 date-time with offset, e.g. 2026-07-01T00:00:00Z",
                e,
            )
        }
    }

/** The circle of `near_latitude`, `near_longitude` and `radius_meters`, all three or none. */
private fun geoCircleOf(arguments: JsonObject?): GeoCircle? {
    val latitude = optionalDoubleOrNull(arguments, "near_latitude")
    val longitude = optionalDoubleOrNull(arguments, "near_longitude")
    val radius = optionalDoubleOrNull(arguments, "radius_meters")
    if (latitude == null && longitude == null && radius == null) return null
    if (latitude == null || longitude == null || radius == null) {
        throw McpToolException.InvalidParams("near_latitude, near_longitude and radius_meters go together")
    }
    val error =
        when {
            latitude !in -MAX_LATITUDE..MAX_LATITUDE -> "near_latitude must be between -90 and 90"
            longitude !in -MAX_LONGITUDE..MAX_LONGITUDE -> "near_longitude must be between -180 and 180"
            radius <= 0.0 || radius > MAX_RADIUS_METERS -> "radius_meters must be above 0 and at most 1000000"
            else -> null
        }
    if (error != null) throw McpToolException.InvalidParams(error)
    return GeoCircle(latitude, longitude, radius)
}

private fun locationJson(location: MediaLocation?): JsonObject? =
    location?.let {
        buildJsonObject {
            put("latitude", it.latitude)
            put("longitude", it.longitude)
        }
    }

/** The JSON of a gallery item. */
internal fun mediaItemJson(item: MediaItem): JsonObject =
    buildJsonObject {
        put("id", item.id)
        put(PARAM_MEDIA_TYPE, item.kind.jsonValue)
        put("uri", item.uri)
        put("name", item.displayName)
        put("mime_type", item.mimeType)
        put("size", item.sizeBytes)
        put("date_taken", item.dateTakenMs)
        put("date_modified", item.dateModifiedMs)
        put("width", item.width)
        put("height", item.height)
        put("duration_ms", item.durationMs)
        put("album", item.album)
        put("relative_path", item.relativePath)
        put("volume", item.volume)
        locationJson(item.location)?.let { put("location", it) }
    }

private fun mediaTypeOnlySchema(): ToolSchema =
    ToolSchema(
        properties = buildJsonObject { enumProperty(PARAM_MEDIA_TYPE, MEDIA_TYPES, "Kind of items", MEDIA_TYPE_ANY) },
        required = emptyList(),
    )

private fun searchMediaSchema(): ToolSchema {
    val properties =
        buildJsonObject {
            enumProperty(PARAM_MEDIA_TYPE, MEDIA_TYPES, "Kind of items", MEDIA_TYPE_ANY)
            schemaProperty("name", "string", "Text the file name contains, ignoring case")
            schemaProperty("album", "string", "Exact album name, as list_media_albums returns it")
            schemaProperty("taken_after", "string", "ISO-8601 date-time with offset, e.g. 2026-07-01T00:00:00Z")
            schemaProperty("taken_before", "string", "ISO-8601 date-time with offset")
            schemaProperty("min_size", "integer", "Minimum size in bytes")
            schemaProperty("max_size", "integer", "Maximum size in bytes")
            schemaProperty("near_latitude", "number", "Taken near this latitude (photos, videos)")
            schemaProperty("near_longitude", "number", "Taken near this longitude")
            schemaProperty("radius_meters", "number", "Radius around the point, in meters")
            schemaProperty("offset", "integer", "Matches to skip", JsonPrimitive(0))
            schemaProperty(
                "limit",
                "integer",
                "Matches to return (max $MAX_MEDIA_PAGE)",
                JsonPrimitive(DEFAULT_MEDIA_PAGE),
            )
        }
    return ToolSchema(properties = properties, required = emptyList())
}

// ─────────────────────────────────────────────────────────────────────────────
// search_media
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `search_media`: searches the gallery by period, place, name, album, type and size. */
class SearchMediaHandler(
    private val library: MediaLibrary,
    private val packageName: String,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val requested = mediaKindsOf(arguments)
        val near = geoCircleOf(arguments)
        if (near != null && requested == setOf(MediaKind.AUDIO)) {
            throw McpToolException.InvalidParams("The near_* filters apply to photos and videos, not audio")
        }
        if (near != null && !library.canReadLocation()) {
            throw McpToolException.PermissionDenied(
                "Android hides where photos were taken without $ACCESS_MEDIA_LOCATION. Grant it with: " +
                    grantCommand(packageName, ACCESS_MEDIA_LOCATION),
            )
        }
        val kinds = readableKindsOrThrow(library, requested, packageName)
        val result = library.search(queryOf(arguments, kinds, near))
        val json =
            buildJsonObject {
                putJsonArray("items") { result.items.forEach { add(mediaItemJson(it)) } }
                put("has_more", result.hasMore)
                if (near != null) put("location_scan_truncated", result.locationScanTruncated)
                (requested - kinds).takeIf { it.isNotEmpty() }?.let { skipped ->
                    putJsonArray("skipped_types") { skipped.forEach { add(it.jsonValue) } }
                }
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    private fun queryOf(
        arguments: JsonObject?,
        kinds: Set<MediaKind>,
        near: GeoCircle?,
    ): MediaQuery =
        MediaQuery(
            kinds = kinds,
            nameContains = optionalStringOrNull(arguments, "name")?.takeIf { it.isNotEmpty() },
            album = optionalStringOrNull(arguments, "album"),
            takenAfterMs = optionalInstantMs(arguments, "taken_after"),
            takenBeforeMs = optionalInstantMs(arguments, "taken_before"),
            minSizeBytes = optionalLongOrNull(arguments, "min_size"),
            maxSizeBytes = optionalLongOrNull(arguments, "max_size"),
            near = near,
            offset = intInRange(arguments, "offset", 0, 0..Int.MAX_VALUE),
            limit = intInRange(arguments, "limit", DEFAULT_MEDIA_PAGE, 1..MAX_MEDIA_PAGE),
        )

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Searches the gallery (images, videos, audio) newest first by period taken, name, album, type and " +
                    "size; near_latitude/near_longitude/radius_meters keep photos and videos taken nearby (needs " +
                    "ACCESS_MEDIA_LOCATION; reads at most $MAX_LOCATION_SCAN files per call). Ids feed the other " +
                    "media tools.",
            inputSchema = searchMediaSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "search_media"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// get_media_details
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `get_media_details`: one gallery item with its EXIF or metadata and its location. */
class GetMediaDetailsHandler(
    private val library: MediaLibrary,
    private val packageName: String,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val id = McpToolUtils.requireLong(arguments, "id")
        if (id <= 0L) throw McpToolException.InvalidParams("Parameter 'id' must be a positive integer")
        readableKindsOrThrow(library, MediaKind.entries.toSet(), packageName)
        val details =
            library.details(id)
                ?: throw McpToolException.ActionFailed(
                    "No media with id $id visible to the app: it does not exist, or the app may not read its type",
                )
        val json =
            buildJsonObject {
                mediaItemJson(details.item).forEach { (key, value) -> put(key, value) }
                locationJson(details.location)?.let { put("location", it) }
                put("location_status", details.locationStatus.jsonValue)
                if (details.locationStatus == MediaLocationStatus.HIDDEN) {
                    put("location_hint", "Grant $ACCESS_MEDIA_LOCATION to see it: ${grantAccessMediaLocation()}")
                }
                putJsonObject("metadata") { details.metadata.forEach { (key, value) -> put(key, value) } }
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    private fun grantAccessMediaLocation(): String = grantCommand(packageName, ACCESS_MEDIA_LOCATION)

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Details of one gallery item by id (from search_media): date, size, dimensions, album, the EXIF " +
                    "of a photo (camera, exposure...) or the metadata of a video/audio file, and where it was " +
                    "taken (location_status says when Android hides it).",
            inputSchema =
                ToolSchema(
                    properties = buildJsonObject { schemaProperty("id", "integer", "The media id") },
                    required = listOf("id"),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "get_media_details"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// list_media_albums
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `list_media_albums`: the albums (folders) of the gallery and how many items they hold. */
class ListMediaAlbumsHandler(
    private val library: MediaLibrary,
    private val packageName: String,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val requested = mediaKindsOf(arguments)
        val kinds = readableKindsOrThrow(library, requested, packageName)
        val albums = library.albums(kinds)
        val json =
            buildJsonObject {
                putJsonArray("albums") {
                    albums.forEach { album ->
                        add(
                            buildJsonObject {
                                put("name", album.name)
                                put("bucket_id", album.bucketId)
                                put("relative_path", album.relativePath)
                                put("count", album.counts.values.sum())
                                kinds.forEach { put("${it.jsonValue}_count", album.counts[it] ?: 0) }
                                put("latest_date_taken", album.latestTakenMs)
                            },
                        )
                    }
                }
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Lists the gallery albums (the folders holding images, videos or audio) with their item counts, " +
                    "in name order. The album name feeds search_media.",
            inputSchema = mediaTypeOnlySchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "list_media_albums"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// delete_media
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `delete_media`: deletes the photos and videos whose ids it is given, and nothing else. Without
 * All files access Android would ask the user to confirm on the phone, so the tool refuses and says how to grant it.
 */
class DeleteMediaHandler(
    private val library: MediaLibrary,
    private val storageAccess: SharedStorageAccess,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val ids = requirePositiveIds(arguments, PARAM_IDS, MAX_DELETE_IDS)
        if (!storageAccess.isAllFilesAccessGranted()) {
            throw McpToolException.PermissionDenied(
                "Without All files access Android asks the user to confirm every deletion on the phone, which " +
                    "this tool does not do. " + allFilesAccessMissingMessage(storageAccess.packageName),
            )
        }
        val outcomes = linkedMapOf<Long, MediaDeleteOutcome>()
        for (id in ids) outcomes[id] = library.delete(id)
        val json =
            buildJsonObject {
                putJsonArray("results") {
                    outcomes.forEach { (id, outcome) ->
                        addJsonObject {
                            put("id", id)
                            put("result", outcome.jsonValue)
                        }
                    }
                }
                put("deleted", outcomes.values.count { it == MediaDeleteOutcome.DELETED })
            }
        return McpToolUtils.textResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Deletes the photos and videos with the given ids (from search_media), at once and for good, " +
                    "without Android's confirmation; needs All files access. Each id reports deleted, not_found, " +
                    "not_a_photo_or_video or android_confirmation_required.",
            inputSchema =
                ToolSchema(
                    properties =
                        buildJsonObject {
                            putJsonObject(PARAM_IDS) {
                                put("type", "array")
                                putJsonObject("items") { put("type", "integer") }
                                put("description", "The media ids to delete, 1 to $MAX_DELETE_IDS")
                            }
                        },
                    required = listOf(PARAM_IDS),
                ),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "delete_media"
        private const val PARAM_IDS = "ids"
        private const val MAX_DELETE_IDS = 100
    }
}
