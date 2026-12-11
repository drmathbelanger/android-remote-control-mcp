package com.danielealbano.androidremotecontrolmcp.services.media

import android.provider.MediaStore
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS_METERS = 6_371_008.8
private const val LIKE_ESCAPE = '\\'
private val ISO_6709_POINT = Regex("^([+-]\\d+(?:\\.\\d+)?)([+-]\\d+(?:\\.\\d+)?)")

/**
 * A `MediaStore` selection.
 *
 * @property sql The `WHERE` clause, with `?` placeholders.
 * @property args The values of the placeholders, in order.
 */
data class MediaSelection(
    val sql: String,
    val args: List<String>,
)

/** [text] with the `LIKE` wildcards and the escape character escaped, so it matches literally. */
internal fun escapeLike(text: String): String =
    buildString {
        for (char in text) {
            if (char == '%' || char == '_' || char == LIKE_ESCAPE) append(LIKE_ESCAPE)
            append(char)
        }
    }

/** The selection of the `MediaStore` files table that [query] describes, its location filter aside. */
internal fun mediaSelection(query: MediaQuery): MediaSelection {
    val clauses = mutableListOf<String>()
    val args = mutableListOf<String>()

    fun addIfSet(
        clause: String,
        value: Any?,
    ) {
        if (value != null) {
            clauses += clause
            args += value.toString()
        }
    }

    val kinds = query.kinds.sortedBy { it.mediaStoreType }
    clauses += "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${kinds.joinToString(",") { "?" }})"
    args += kinds.map { it.mediaStoreType.toString() }
    val nameLike = query.nameContains?.let { "%${escapeLike(it)}%" }
    addIfSet("${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? ESCAPE '$LIKE_ESCAPE'", nameLike)
    addIfSet("${MediaStore.MediaColumns.BUCKET_DISPLAY_NAME} = ?", query.album)
    addIfSet("${MediaStore.MediaColumns.DATE_TAKEN} >= ?", query.takenAfterMs)
    addIfSet("${MediaStore.MediaColumns.DATE_TAKEN} <= ?", query.takenBeforeMs)
    addIfSet("${MediaStore.MediaColumns.SIZE} >= ?", query.minSizeBytes)
    addIfSet("${MediaStore.MediaColumns.SIZE} <= ?", query.maxSizeBytes)
    return MediaSelection(clauses.joinToString(" AND "), args)
}

/** The great-circle distance between [from] and [to], in meters (haversine). */
internal fun distanceMeters(
    from: MediaLocation,
    to: MediaLocation,
): Double {
    val latitudeDelta = Math.toRadians(to.latitude - from.latitude)
    val longitudeDelta = Math.toRadians(to.longitude - from.longitude)
    val haversine =
        sin(latitudeDelta / 2).pow(2) +
            cos(Math.toRadians(from.latitude)) * cos(Math.toRadians(to.latitude)) * sin(longitudeDelta / 2).pow(2)
    return 2 * EARTH_RADIUS_METERS * asin(sqrt(haversine.coerceIn(0.0, 1.0)))
}

/** Whether [location] is inside the circle. */
internal fun GeoCircle.contains(location: MediaLocation): Boolean =
    distanceMeters(MediaLocation(latitude, longitude), location) <= radiusMeters

/** The point of an ISO 6709 location such as `+37.4219-122.0840/` (the form of video metadata), or null. */
internal fun parseIso6709(text: String?): MediaLocation? {
    val match = text?.let { ISO_6709_POINT.find(it.trim()) }
    val latitude = match?.groupValues?.get(1)?.toDoubleOrNull()
    val longitude = match?.groupValues?.get(2)?.toDoubleOrNull()
    return if (latitude == null || longitude == null) null else MediaLocation(latitude, longitude)
}

/**
 * One gallery row, as an album count needs it.
 *
 * @property bucketId The `MediaStore` bucket id.
 * @property name The album name, or null.
 * @property relativePath The folder relative to the volume, or null.
 * @property kind The kind of the item.
 * @property takenMs When the item was taken, or null.
 */
internal data class AlbumRow(
    val bucketId: Long,
    val name: String?,
    val relativePath: String?,
    val kind: MediaKind,
    val takenMs: Long?,
)

/** The albums of [rows], with their counts per kind, in name order. */
internal fun aggregateAlbums(rows: Sequence<AlbumRow>): List<MediaAlbum> {
    val albums = linkedMapOf<Long, MediaAlbum>()
    for (row in rows) {
        val current = albums[row.bucketId]
        val counts = current?.counts.orEmpty()
        albums[row.bucketId] =
            MediaAlbum(
                bucketId = row.bucketId,
                name = current?.name ?: row.name.orEmpty(),
                relativePath = current?.relativePath ?: row.relativePath,
                counts = counts + (row.kind to (counts[row.kind] ?: 0) + 1),
                latestTakenMs = listOfNotNull(current?.latestTakenMs, row.takenMs).maxOrNull(),
            )
    }
    return albums.values.sortedBy { it.name.lowercase() }
}
