package com.danielealbano.androidremotecontrolmcp.services.media

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.BaseColumns
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

private const val MILLIS_PER_SECOND = 1000L

private val ITEM_PROJECTION =
    arrayOf(
        BaseColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_MODIFIED,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.VOLUME_NAME,
    )

private val ALBUM_PROJECTION =
    arrayOf(
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DATE_TAKEN,
    )

private fun Cursor.stringOrNull(column: String): String? {
    val index = getColumnIndex(column)
    return if (index < 0 || isNull(index)) null else getString(index)
}

private fun Cursor.longOrNull(column: String): Long? {
    val index = getColumnIndex(column)
    return if (index < 0 || isNull(index)) null else getLong(index)
}

private fun Cursor.intOrNull(column: String): Int? = longOrNull(column)?.toInt()

/** Every row of the cursor that [read] maps, the cursor closed after; empty for a null cursor. */
private fun <T : Any> Cursor?.readRows(read: (Cursor) -> T?): List<T> {
    val rows = mutableListOf<T>()
    this?.use { cursor ->
        while (cursor.moveToNext()) read(cursor)?.let { rows += it }
    }
    return rows
}

private fun collectionUri(
    kind: MediaKind,
    volume: String,
): Uri =
    when (kind) {
        MediaKind.IMAGE -> MediaStore.Images.Media.getContentUri(volume)
        MediaKind.VIDEO -> MediaStore.Video.Media.getContentUri(volume)
        MediaKind.AUDIO -> MediaStore.Audio.Media.getContentUri(volume)
    }

private fun Cursor.toMediaItem(): MediaItem? {
    val kind = intOrNull(MediaStore.Files.FileColumns.MEDIA_TYPE)?.let { MediaKind.fromMediaStoreType(it) }
    val id = longOrNull(BaseColumns._ID)
    if (kind == null || id == null) return null
    val volume = stringOrNull(MediaStore.MediaColumns.VOLUME_NAME)
    return MediaItem(
        id = id,
        kind = kind,
        uri = ContentUris.withAppendedId(collectionUri(kind, volume ?: MediaStore.VOLUME_EXTERNAL), id).toString(),
        displayName = stringOrNull(MediaStore.MediaColumns.DISPLAY_NAME).orEmpty(),
        mimeType = stringOrNull(MediaStore.MediaColumns.MIME_TYPE),
        sizeBytes = longOrNull(MediaStore.MediaColumns.SIZE) ?: 0L,
        dateTakenMs = longOrNull(MediaStore.MediaColumns.DATE_TAKEN),
        dateModifiedMs = longOrNull(MediaStore.MediaColumns.DATE_MODIFIED)?.times(MILLIS_PER_SECOND),
        width = intOrNull(MediaStore.MediaColumns.WIDTH),
        height = intOrNull(MediaStore.MediaColumns.HEIGHT),
        durationMs = longOrNull(MediaStore.MediaColumns.DURATION),
        album = stringOrNull(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME),
        relativePath = stringOrNull(MediaStore.MediaColumns.RELATIVE_PATH),
        volume = volume,
    )
}

private fun Cursor.toAlbumRow(): AlbumRow? {
    val kind = intOrNull(MediaStore.Files.FileColumns.MEDIA_TYPE)?.let { MediaKind.fromMediaStoreType(it) }
    val bucketId = longOrNull(MediaStore.MediaColumns.BUCKET_ID)
    return if (kind == null || bucketId == null) {
        null
    } else {
        AlbumRow(
            bucketId = bucketId,
            name = stringOrNull(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME),
            relativePath = stringOrNull(MediaStore.MediaColumns.RELATIVE_PATH),
            kind = kind,
            takenMs = longOrNull(MediaStore.MediaColumns.DATE_TAKEN),
        )
    }
}

/** The `MediaStore` queries of the gallery tools, on the files table of every external volume. */
class MediaStoreQueries
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val filesUri: Uri
            get() = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

        /** The items [selection] matches, newest first, [limit] of them from [offset]. */
        fun items(
            selection: MediaSelection,
            limit: Int,
            offset: Int,
        ): List<MediaItem> {
            val args =
                queryArgs(selection).apply {
                    putStringArray(
                        ContentResolver.QUERY_ARG_SORT_COLUMNS,
                        arrayOf(MediaStore.MediaColumns.DATE_TAKEN, BaseColumns._ID),
                    )
                    putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
                    putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
                    putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
                }
            return context.contentResolver.query(filesUri, ITEM_PROJECTION, args, null).readRows { it.toMediaItem() }
        }

        /** The rows of every item [selection] matches, as an album count needs them. */
        internal fun albumRows(selection: MediaSelection): List<AlbumRow> {
            val cursor = context.contentResolver.query(filesUri, ALBUM_PROJECTION, queryArgs(selection), null)
            return cursor.readRows { it.toAlbumRow() }
        }

        /** Deletes the one item [uri] names; true when Android deleted it. */
        fun delete(uri: Uri): Boolean = context.contentResolver.delete(uri, null, null) > 0

        private fun queryArgs(selection: MediaSelection): Bundle =
            Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection.sql)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selection.args.toTypedArray())
            }
    }
