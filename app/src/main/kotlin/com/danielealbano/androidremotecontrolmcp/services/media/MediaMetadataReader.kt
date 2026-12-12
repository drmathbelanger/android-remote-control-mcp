package com.danielealbano.androidremotecontrolmcp.services.media

import android.content.Context
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * The EXIF tags `get_media_details` reports for a photo, by the name it reports them under. `LensModel` and
 * `ISOSpeedRatings` are the EXIF tag names, which the framework `ExifInterface` reads but names no constant for.
 */
private val EXIF_TAGS =
    mapOf(
        "make" to ExifInterface.TAG_MAKE,
        "model" to ExifInterface.TAG_MODEL,
        "lens_model" to "LensModel",
        "software" to ExifInterface.TAG_SOFTWARE,
        "date_time_original" to ExifInterface.TAG_DATETIME_ORIGINAL,
        "offset_time_original" to ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        "exposure_time" to ExifInterface.TAG_EXPOSURE_TIME,
        "f_number" to ExifInterface.TAG_F_NUMBER,
        "iso" to "ISOSpeedRatings",
        "focal_length" to ExifInterface.TAG_FOCAL_LENGTH,
        "flash" to ExifInterface.TAG_FLASH,
        "white_balance" to ExifInterface.TAG_WHITE_BALANCE,
        "orientation" to ExifInterface.TAG_ORIENTATION,
        "image_width" to ExifInterface.TAG_IMAGE_WIDTH,
        "image_length" to ExifInterface.TAG_IMAGE_LENGTH,
    )

/** The container metadata `get_media_details` reports for a video or an audio file, by the name it reports them. */
private val RETRIEVER_KEYS =
    mapOf(
        "duration_ms" to MediaMetadataRetriever.METADATA_KEY_DURATION,
        "mime_type" to MediaMetadataRetriever.METADATA_KEY_MIMETYPE,
        "date" to MediaMetadataRetriever.METADATA_KEY_DATE,
        "bitrate" to MediaMetadataRetriever.METADATA_KEY_BITRATE,
        "video_width" to MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH,
        "video_height" to MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT,
        "video_rotation" to MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION,
        "capture_framerate" to MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE,
        "title" to MediaMetadataRetriever.METADATA_KEY_TITLE,
        "artist" to MediaMetadataRetriever.METADATA_KEY_ARTIST,
        "album" to MediaMetadataRetriever.METADATA_KEY_ALBUM,
        "album_artist" to MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST,
        "genre" to MediaMetadataRetriever.METADATA_KEY_GENRE,
        "year" to MediaMetadataRetriever.METADATA_KEY_YEAR,
    )

/**
 * Reads, from the file itself, where a photo or a video was taken and its metadata. The location comes from the
 * original file (`MediaStore.setRequireOriginal`), which Android opens only with `ACCESS_MEDIA_LOCATION`; without
 * it Android removes the location from what it returns. A file that cannot be read yields no location and no
 * metadata, never an error: a corrupt file must not fail a whole search.
 */
class MediaMetadataReader
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        /** Where [item] was taken, read from its original file, or null (none, unreadable, or not permitted). */
        fun location(item: MediaItem): MediaLocation? =
            when (item.kind) {
                MediaKind.IMAGE -> exif(item, original = true)?.let { exifLocation(it) }
                MediaKind.VIDEO -> parseIso6709(retrieve(item, original = true) { it.extractMetadata(LOCATION_KEY) })
                MediaKind.AUDIO -> null
            }

        /** The EXIF tags of a photo, or the metadata of a video or audio file; [original] reads the original file. */
        fun metadata(
            item: MediaItem,
            original: Boolean,
        ): Map<String, String> {
            val isImage = item.kind == MediaKind.IMAGE
            return if (isImage) exifTags(item, original) else retrieverTags(item, original)
        }

        private fun exifLocation(exif: ExifInterface): MediaLocation? {
            val latLong = FloatArray(2)
            return if (exif.getLatLong(latLong)) MediaLocation(latLong[0].toDouble(), latLong[1].toDouble()) else null
        }

        private fun exifTags(
            item: MediaItem,
            original: Boolean,
        ): Map<String, String> {
            val exif = exif(item, original) ?: return emptyMap()
            return EXIF_TAGS.mapNotNull { (name, tag) -> exif.getAttribute(tag)?.let { name to it } }.toMap()
        }

        private fun retrieverTags(
            item: MediaItem,
            original: Boolean,
        ): Map<String, String> =
            retrieve(item, original) { retriever ->
                RETRIEVER_KEYS.mapNotNull { (name, key) -> retriever.extractMetadata(key)?.let { name to it } }.toMap()
            }.orEmpty()

        private fun exif(
            item: MediaItem,
            original: Boolean,
        ): ExifInterface? =
            runCatching {
                context.contentResolver.openInputStream(uriOf(item, original))?.use { ExifInterface(it) }
            }.getOrNull()

        private fun <T> retrieve(
            item: MediaItem,
            original: Boolean,
            read: (MediaMetadataRetriever) -> T,
        ): T? =
            runCatching {
                MediaMetadataRetriever().use { retriever ->
                    retriever.setDataSource(context, uriOf(item, original))
                    read(retriever)
                }
            }.getOrNull()

        private fun uriOf(
            item: MediaItem,
            original: Boolean,
        ): Uri {
            val uri = Uri.parse(item.uri)
            return if (original) MediaStore.setRequireOriginal(uri) else uri
        }

        private companion object {
            const val LOCATION_KEY = MediaMetadataRetriever.METADATA_KEY_LOCATION
        }
    }
