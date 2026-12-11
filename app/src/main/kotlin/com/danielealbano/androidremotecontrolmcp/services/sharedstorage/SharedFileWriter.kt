package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

/**
 * What a copy did.
 *
 * @property copied How many entries were copied (files and folders).
 * @property skippedLinks How many symbolic links were left out (they are never copied).
 */
data class SharedCopyResult(
    val copied: Int,
    val skippedLinks: Int,
)

/**
 * Writes anywhere in shared storage by absolute path, with All files access, on volumes mounted read-write. Paths go
 * through [SharedPathResolver]; content that crosses the MCP connection is held to the file size limit.
 */
interface SharedFileWriter {
    /** Writes [bytes] to the file [path], creating it and its missing parent folders; returns its real path. */
    suspend fun write(
        path: String,
        bytes: ByteArray,
    ): String

    /** Adds [bytes] to the end of the existing file [path]; returns its new size. */
    suspend fun append(
        path: String,
        bytes: ByteArray,
    ): Long

    /** Copies the file or folder [source] to [destination], replacing existing files only with [overwrite]. */
    suspend fun copy(
        source: String,
        destination: String,
        overwrite: Boolean,
    ): SharedCopyResult

    /** Moves or renames [source] to [destination], replacing an existing file only with [overwrite]. */
    suspend fun move(
        source: String,
        destination: String,
        overwrite: Boolean,
    ): String

    /** Deletes the file or folder [path] (a folder with entries only with [recursive]); returns entries deleted. */
    suspend fun delete(
        path: String,
        recursive: Boolean,
    ): Int

    /** Creates the folder [path] and its missing parents; returns false when it already existed. */
    suspend fun makeDirectory(path: String): Boolean

    companion object {
        /** The most entries a folder copy or a recursive delete handles, so one call stays bounded. */
        const val MAX_TREE_ENTRIES = 10_000
    }
}
