package com.danielealbano.androidremotecontrolmcp.services.media

import android.net.Uri
import android.provider.BaseColumns
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedStorageAccess
import com.danielealbano.androidremotecontrolmcp.services.storage.PermissionChecker
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** The permission Android 14 grants when the user allows only some photos and videos. */
private const val READ_VISUAL_USER_SELECTED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"

/** The permission without which Android removes where photos and videos were taken. */
const val ACCESS_MEDIA_LOCATION = "android.permission.ACCESS_MEDIA_LOCATION"

/** The most items a search near a point reads the location of, so one call stays bounded. */
const val MAX_LOCATION_SCAN = 500

/** [MediaLibrary] over `MediaStore`, on the IO dispatcher. */
class MediaLibraryImpl
    @Inject
    constructor(
        private val permissionChecker: PermissionChecker,
        private val sharedStorageAccess: SharedStorageAccess,
        private val metadataReader: MediaMetadataReader,
        private val queries: MediaStoreQueries,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : MediaLibrary {
        override fun readableKinds(): Set<MediaKind> {
            val allFiles = sharedStorageAccess.isAllFilesAccessGranted()
            val someVisual = permissionChecker.hasPermission(READ_VISUAL_USER_SELECTED)
            return MediaKind.entries
                .filter { kind ->
                    allFiles ||
                        permissionChecker.hasPermission(kind.readPermission) ||
                        (someVisual && kind != MediaKind.AUDIO)
                }.toSet()
        }

        override fun canReadLocation(): Boolean = permissionChecker.hasPermission(ACCESS_MEDIA_LOCATION)

        override suspend fun search(query: MediaQuery): MediaSearchResult =
            withContext(ioDispatcher) {
                val near = query.near
                if (near == null) {
                    val items = queries.items(mediaSelection(query), query.limit + 1, query.offset)
                    MediaSearchResult(items.take(query.limit), items.size > query.limit, false)
                } else {
                    searchNear(query, near)
                }
            }

        override suspend fun find(id: Long): MediaItem? = withContext(ioDispatcher) { findNow(id) }

        override suspend fun details(id: Long): MediaDetails? =
            withContext(ioDispatcher) {
                findNow(id)?.let { item ->
                    val permitted = canReadLocation()
                    val location = if (permitted) metadataReader.location(item) else null
                    val status =
                        when {
                            item.kind == MediaKind.AUDIO -> MediaLocationStatus.NONE
                            !permitted -> MediaLocationStatus.HIDDEN
                            location != null -> MediaLocationStatus.AVAILABLE
                            else -> MediaLocationStatus.NONE
                        }
                    MediaDetails(item, location, status, metadataReader.metadata(item, original = permitted))
                }
            }

        override suspend fun albums(kinds: Set<MediaKind>): List<MediaAlbum> =
            withContext(ioDispatcher) {
                aggregateAlbums(queries.albumRows(mediaSelection(MediaQuery(kinds = kinds))).asSequence())
            }

        override suspend fun delete(id: Long): MediaDeleteOutcome =
            withContext(ioDispatcher) {
                val item = findNow(id)
                when {
                    item == null -> MediaDeleteOutcome.NOT_FOUND
                    item.kind == MediaKind.AUDIO -> MediaDeleteOutcome.NOT_PHOTO_OR_VIDEO
                    else -> deleteItem(Uri.parse(item.uri))
                }
            }

        private fun findNow(id: Long): MediaItem? =
            queries.items(MediaSelection("${BaseColumns._ID} = ?", listOf(id.toString())), 1, 0).firstOrNull()

        private fun searchNear(
            query: MediaQuery,
            near: GeoCircle,
        ): MediaSearchResult {
            val wanted = query.offset + query.limit
            val visualKinds = query.kinds - MediaKind.AUDIO
            if (visualKinds.isEmpty()) return MediaSearchResult(emptyList(), false, false)
            val candidates = queries.items(mediaSelection(query.copy(kinds = visualKinds)), MAX_LOCATION_SCAN + 1, 0)
            val matches =
                candidates
                    .take(MAX_LOCATION_SCAN)
                    .asSequence()
                    .mapNotNull { item -> metadataReader.location(item)?.let { item.copy(location = it) } }
                    .filter { item -> item.location?.let { near.contains(it) } == true }
                    .take(wanted + 1)
                    .toList()
            return MediaSearchResult(
                items = matches.drop(query.offset).take(query.limit),
                hasMore = matches.size > wanted,
                locationScanTruncated = candidates.size > MAX_LOCATION_SCAN && matches.size <= wanted,
            )
        }

        private fun deleteItem(uri: Uri): MediaDeleteOutcome =
            try {
                if (queries.delete(uri)) MediaDeleteOutcome.DELETED else MediaDeleteOutcome.NOT_FOUND
            } catch (_: SecurityException) {
                MediaDeleteOutcome.CONFIRMATION_REQUIRED
            }
    }
