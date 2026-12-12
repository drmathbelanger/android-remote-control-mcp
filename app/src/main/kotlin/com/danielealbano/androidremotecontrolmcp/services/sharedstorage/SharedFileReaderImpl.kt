package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.storage.FileListResult
import com.danielealbano.androidremotecontrolmcp.services.storage.FileReadResult
import kotlinx.coroutines.CoroutineDispatcher
import java.io.File
import java.io.RandomAccessFile
import java.util.Base64
import javax.inject.Inject

/** [limit] lines of the UTF-8 text [file] from the 1-based line [offset], streamed so the file is never held whole. */
private fun readLinePage(
    file: File,
    offset: Int,
    limit: Int,
): FileReadResult {
    val lines = mutableListOf<String>()
    var totalLines = 0
    file.bufferedReader(Charsets.UTF_8).use { reader ->
        var line = reader.readLine()
        while (line != null) {
            totalLines++
            if (totalLines >= offset && lines.size < limit) lines += line
            line = reader.readLine()
        }
    }
    val endLine = if (lines.isEmpty()) offset else offset + lines.size - 1
    return FileReadResult(lines.joinToString("\n"), totalLines, endLine < totalLines, offset, endLine)
}

/** [SharedFileReader] over `java.io` and `java.nio.file`, on the IO dispatcher. */
class SharedFileReaderImpl
    @Inject
    constructor(
        private val guard: SharedStorageGuard,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : SharedFileReader {
        override suspend fun list(
            path: String,
            offset: Int,
            limit: Int,
        ): FileListResult =
            runSharedIo(ioDispatcher, "list $path") {
                val directory = existingDirectory(guard.forRead(path).file)
                val children = directory.listFiles()?.sortedWith(SHARED_ENTRY_ORDER) ?: unreadable(directory)
                val page = children.drop(offset).take(limit.coerceAtMost(SharedFileReader.MAX_PAGE_ENTRIES))
                FileListResult(page.map { sharedFileInfo(it) }, children.size, offset + page.size < children.size)
            }

        override suspend fun stat(path: String): SharedPathStat =
            runSharedIo(ioDispatcher, "read $path") {
                val resolved = guard.forRead(path)
                val file = resolved.file
                if (!file.exists()) throw McpToolException.ActionFailed("Path not found: ${file.path}")
                SharedPathStat(
                    entry = sharedFileInfo(file),
                    isFile = file.isFile,
                    readable = file.canRead(),
                    writable = file.canWrite(),
                    hidden = file.name.startsWith("."),
                    childCount = if (file.isDirectory) file.list()?.size else null,
                    volumeRoot = resolved.root.path,
                )
            }

        override suspend fun readText(
            path: String,
            offset: Int,
            limit: Int,
        ): FileReadResult =
            runSharedIo(ioDispatcher, "read $path") {
                val file = existingFile(guard.forRead(path).file)
                guard.sizeLimit().check(file.length(), "File size")
                readLinePage(file, offset, limit.coerceAtMost(SharedFileReader.MAX_READ_LINES))
            }

        override suspend fun readBytes(
            path: String,
            offset: Long,
            count: Int,
        ): SharedBytesChunk =
            runSharedIo(ioDispatcher, "read $path") {
                val file = existingFile(guard.forRead(path).file)
                RandomAccessFile(file, "r").use { input ->
                    val total = input.length()
                    val length = (total - offset).coerceIn(0L, count.toLong()).toInt()
                    val buffer = ByteArray(length)
                    input.seek(offset.coerceAtMost(total))
                    input.readFully(buffer)
                    SharedBytesChunk(Base64.getEncoder().encodeToString(buffer), offset, length, total)
                }
            }

        override suspend fun search(request: SharedSearchRequest): SharedSearchResult =
            runSharedIo(ioDispatcher, "search ${request.directory}") {
                val resolved = guard.forRead(request.directory)
                searchSharedEntries(existingDirectory(resolved.file), resolved.root, request)
            }

        private fun existingDirectory(file: File): File =
            file.takeIf { it.isDirectory }
                ?: throw McpToolException.ActionFailed("Not an existing folder: ${file.path}")

        private fun existingFile(file: File): File =
            file.takeIf { it.isFile }
                ?: throw McpToolException.ActionFailed("Not an existing file: ${file.path}")

        private fun unreadable(directory: File): Nothing =
            throw McpToolException.ActionFailed("The folder cannot be read: ${directory.path}")
    }
