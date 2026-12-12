package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

import com.danielealbano.androidremotecontrolmcp.data.model.FileInfo
import com.danielealbano.androidremotecontrolmcp.services.storage.FileListResult
import com.danielealbano.androidremotecontrolmcp.services.storage.FileReadResult
import java.io.File

/**
 * What `stat_path` reports about a path.
 *
 * @property entry Its name, real path, kind, size, modification time and MIME type.
 * @property isFile Whether it is a regular file (neither a file nor a folder: a special file).
 * @property readable Whether the app can read it.
 * @property writable Whether the app can write it.
 * @property hidden Whether its name starts with a dot.
 * @property childCount For a folder, how many entries it holds, or null when it cannot be listed.
 * @property volumeRoot The root of the volume it is on.
 */
data class SharedPathStat(
    val entry: FileInfo,
    val isFile: Boolean,
    val readable: Boolean,
    val writable: Boolean,
    val hidden: Boolean,
    val childCount: Int?,
    val volumeRoot: String,
)

/**
 * One chunk of a file's bytes.
 *
 * @property base64 The bytes, Base64-encoded.
 * @property offset The offset of the first byte.
 * @property length How many bytes the chunk holds.
 * @property totalSize The size of the file.
 */
data class SharedBytesChunk(
    val base64: String,
    val offset: Long,
    val length: Int,
    val totalSize: Long,
)

/** Which entries a search keeps. */
enum class SharedEntryType(
    val jsonValue: String,
) {
    FILE("file"),
    DIRECTORY("directory"),
    ANY("any"),
    ;

    /** Whether [file] is of this type. */
    fun accepts(file: File): Boolean =
        when (this) {
            FILE -> file.isFile
            DIRECTORY -> file.isDirectory
            ANY -> true
        }

    companion object {
        /** The type named [value] in a tool argument, or null. */
        fun fromJson(value: String): SharedEntryType? = entries.firstOrNull { it.jsonValue == value }
    }
}

/**
 * A name search below a folder.
 *
 * @property directory The folder to search in.
 * @property namePattern A glob on the entry names (`*` any run of characters, `?` one), matched ignoring case.
 * @property type The kind of entries kept.
 * @property maxDepth How many folder levels to look into: 1 is the folder itself.
 * @property offset How many matches to skip.
 * @property limit How many matches to return.
 */
data class SharedSearchRequest(
    val directory: String,
    val namePattern: String,
    val type: SharedEntryType,
    val maxDepth: Int,
    val offset: Int,
    val limit: Int,
)

/**
 * The matches of a search.
 *
 * @property matches The page of matches, breadth first, each folder's entries in name order.
 * @property hasMore Whether more matches follow the page.
 * @property scanTruncated Whether the search stopped at its scan limit before looking everywhere.
 */
data class SharedSearchResult(
    val matches: List<FileInfo>,
    val hasMore: Boolean,
    val scanTruncated: Boolean,
)

/**
 * Reads anywhere in shared storage by absolute path, with All files access. Paths go through [SharedPathResolver].
 */
interface SharedFileReader {
    /** The entries of the folder [path], folders first then files, each group in name order. */
    suspend fun list(
        path: String,
        offset: Int,
        limit: Int,
    ): FileListResult

    /** What [path] is. */
    suspend fun stat(path: String): SharedPathStat

    /** [limit] lines of the text file [path] from the 1-based line [offset], held to the file size limit. */
    suspend fun readText(
        path: String,
        offset: Int,
        limit: Int,
    ): FileReadResult

    /** Up to [count] bytes of the file [path] from the byte [offset]. */
    suspend fun readBytes(
        path: String,
        offset: Long,
        count: Int,
    ): SharedBytesChunk

    /** The entries below a folder whose names match a glob. */
    suspend fun search(request: SharedSearchRequest): SharedSearchResult

    companion object {
        /** Maximum entries per page of `list_path` and `search_paths`. */
        const val MAX_PAGE_ENTRIES = 200

        /** Maximum lines per `read_path` call in text mode. */
        const val MAX_READ_LINES = 200

        /** Maximum bytes per `read_path` call in Base64 mode. */
        const val MAX_READ_BYTES = 256 * 1024

        /** Maximum folder levels a search looks into. */
        const val MAX_SEARCH_DEPTH = 32
    }
}
