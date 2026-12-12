package com.danielealbano.androidremotecontrolmcp.services.media

/** The kinds of gallery items, with the `MediaStore` media type and the permission that reads them. */
enum class MediaKind(
    val jsonValue: String,
    val mediaStoreType: Int,
    val readPermission: String,
) {
    IMAGE("image", MEDIA_TYPE_IMAGE, "android.permission.READ_MEDIA_IMAGES"),
    VIDEO("video", MEDIA_TYPE_VIDEO, "android.permission.READ_MEDIA_VIDEO"),
    AUDIO("audio", MEDIA_TYPE_AUDIO, "android.permission.READ_MEDIA_AUDIO"),
    ;

    companion object {
        /** The kind of the `MediaStore` media type [type], or null for a file that is no image, video or audio. */
        fun fromMediaStoreType(type: Int): MediaKind? = entries.firstOrNull { it.mediaStoreType == type }
    }
}

/** `MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE`. */
internal const val MEDIA_TYPE_IMAGE = 1

/** `MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO`. */
internal const val MEDIA_TYPE_AUDIO = 2

/** `MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO`. */
internal const val MEDIA_TYPE_VIDEO = 3

/**
 * A point and a radius on the ground.
 *
 * @property latitude Degrees, -90 to 90.
 * @property longitude Degrees, -180 to 180.
 * @property radiusMeters The radius around the point, in meters.
 */
data class GeoCircle(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
)

/**
 * Where a photo or a video was taken.
 *
 * @property latitude Degrees.
 * @property longitude Degrees.
 */
data class MediaLocation(
    val latitude: Double,
    val longitude: Double,
)

/**
 * A gallery search. Every filter that is set must match.
 *
 * @property kinds The kinds of items to search.
 * @property nameContains Text the file name contains, ignoring case, or null.
 * @property album The exact album (folder) name, or null.
 * @property takenAfterMs Taken at or after this epoch millisecond, or null.
 * @property takenBeforeMs Taken at or before this epoch millisecond, or null.
 * @property minSizeBytes At least this many bytes, or null.
 * @property maxSizeBytes At most this many bytes, or null.
 * @property near Taken inside this circle (photos and videos, read from their metadata), or null.
 * @property offset How many matches to skip.
 * @property limit How many matches to return.
 */
data class MediaQuery(
    val kinds: Set<MediaKind>,
    val nameContains: String? = null,
    val album: String? = null,
    val takenAfterMs: Long? = null,
    val takenBeforeMs: Long? = null,
    val minSizeBytes: Long? = null,
    val maxSizeBytes: Long? = null,
    val near: GeoCircle? = null,
    val offset: Int = 0,
    val limit: Int = DEFAULT_MEDIA_PAGE,
)

/** The default page size of a gallery search. */
const val DEFAULT_MEDIA_PAGE = 50

/**
 * A gallery item as `MediaStore` describes it.
 *
 * @property id The `MediaStore` id.
 * @property kind Image, video or audio.
 * @property uri Its content URI.
 * @property displayName The file name.
 * @property mimeType The MIME type, or null.
 * @property sizeBytes The size in bytes.
 * @property dateTakenMs When it was taken (epoch ms), or null.
 * @property dateModifiedMs When the file last changed (epoch ms), or null.
 * @property width The width in pixels, or null.
 * @property height The height in pixels, or null.
 * @property durationMs The duration of a video or audio item, or null.
 * @property album The album (the name of its folder), or null.
 * @property relativePath Its folder relative to the volume, such as `DCIM/Camera/`, or null.
 * @property volume The `MediaStore` volume name, or null.
 * @property location Where it was taken, set only by a search near a point.
 */
data class MediaItem(
    val id: Long,
    val kind: MediaKind,
    val uri: String,
    val displayName: String,
    val mimeType: String?,
    val sizeBytes: Long,
    val dateTakenMs: Long?,
    val dateModifiedMs: Long?,
    val width: Int?,
    val height: Int?,
    val durationMs: Long?,
    val album: String?,
    val relativePath: String?,
    val volume: String?,
    val location: MediaLocation? = null,
)

/**
 * A page of search matches.
 *
 * @property items The matches, newest first.
 * @property hasMore Whether more matches follow.
 * @property locationScanTruncated For a search near a point, whether it stopped at its scan limit.
 */
data class MediaSearchResult(
    val items: List<MediaItem>,
    val hasMore: Boolean,
    val locationScanTruncated: Boolean,
)

/**
 * An album: the items of one folder.
 *
 * @property bucketId The `MediaStore` bucket id.
 * @property name The album name.
 * @property relativePath Its folder relative to the volume, or null.
 * @property counts The number of items of each kind.
 * @property latestTakenMs When its newest item was taken (epoch ms), or null.
 */
data class MediaAlbum(
    val bucketId: Long,
    val name: String,
    val relativePath: String?,
    val counts: Map<MediaKind, Int>,
    val latestTakenMs: Long?,
)

/** Whether the location of an item could be read, and if not why. */
enum class MediaLocationStatus(
    val jsonValue: String,
) {
    AVAILABLE("available"),
    NONE("none"),
    HIDDEN("hidden"),
}

/**
 * Everything known about one item.
 *
 * @property item What `MediaStore` says about it.
 * @property location Where it was taken, or null.
 * @property locationStatus Whether the location could be read.
 * @property metadata The EXIF tags of a photo or the metadata of a video or audio file, by name.
 */
data class MediaDetails(
    val item: MediaItem,
    val location: MediaLocation?,
    val locationStatus: MediaLocationStatus,
    val metadata: Map<String, String>,
)

/** What deleting one item did. */
enum class MediaDeleteOutcome(
    val jsonValue: String,
) {
    DELETED("deleted"),
    NOT_FOUND("not_found"),
    NOT_PHOTO_OR_VIDEO("not_a_photo_or_video"),
    CONFIRMATION_REQUIRED("android_confirmation_required"),
}

/** The device's gallery, through `MediaStore`. */
interface MediaLibrary {
    /** The kinds the app may read: by their media permission, the photos the user picked, or All files access. */
    fun readableKinds(): Set<MediaKind>

    /** Whether `ACCESS_MEDIA_LOCATION` is granted, without which Android hides where photos were taken. */
    fun canReadLocation(): Boolean

    /** The items [query] matches. */
    suspend fun search(query: MediaQuery): MediaSearchResult

    /** The item with the id [id], or null when the app cannot see one. */
    suspend fun find(id: Long): MediaItem?

    /** The item [id] with its metadata and location, or null when the app cannot see one. */
    suspend fun details(id: Long): MediaDetails?

    /** The albums holding items of [kinds]. */
    suspend fun albums(kinds: Set<MediaKind>): List<MediaAlbum>

    /** Deletes the photo or video [id], and nothing else. */
    suspend fun delete(id: Long): MediaDeleteOutcome
}
