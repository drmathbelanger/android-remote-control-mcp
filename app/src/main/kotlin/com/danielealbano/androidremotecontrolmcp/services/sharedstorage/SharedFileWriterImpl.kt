package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import kotlinx.coroutines.CoroutineDispatcher
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import javax.inject.Inject

/** Why moving or copying [from] to [to] is refused, or null when it can go ahead. */
private fun transferError(
    from: Path,
    to: Path,
    overwrite: Boolean,
): McpToolException? =
    when {
        !Files.exists(from, LinkOption.NOFOLLOW_LINKS) -> {
            McpToolException.ActionFailed("Source not found: $from")
        }

        to.startsWith(from) -> {
            McpToolException.InvalidParams("The destination is the source or inside it: $to")
        }

        Files.exists(to, LinkOption.NOFOLLOW_LINKS) && !overwrite -> {
            McpToolException.ActionFailed("The destination exists: $to. Pass overwrite: true to replace it")
        }

        else -> {
            null
        }
    }

/** [root] and everything below it, parents before children, symbolic links not followed, capped. */
private fun treeEntries(root: Path): List<Path> {
    val entries =
        Files.walk(root).use { stream ->
            stream
                .iterator()
                .asSequence()
                .take(SharedFileWriter.MAX_TREE_ENTRIES + 1)
                .toList()
        }
    if (entries.size > SharedFileWriter.MAX_TREE_ENTRIES) {
        throw McpToolException.ActionFailed(
            "$root holds more than ${SharedFileWriter.MAX_TREE_ENTRIES} entries: work on its subfolders instead",
        )
    }
    return entries
}

/** Copies [from] (a file or a folder tree) to [to]; folders merge into existing ones, links are left out. */
private fun copyTree(
    from: Path,
    to: Path,
    overwrite: Boolean,
): SharedCopyResult {
    var copied = 0
    var skippedLinks = 0
    for (entry in treeEntries(from)) {
        val target = to.resolve(from.relativize(entry).toString())
        when {
            Files.isSymbolicLink(entry) -> skippedLinks++
            Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS) -> Files.createDirectories(target)
            overwrite -> Files.copy(entry, target, StandardCopyOption.REPLACE_EXISTING)
            else -> Files.copy(entry, target)
        }
        if (!Files.isSymbolicLink(entry)) copied++
    }
    return SharedCopyResult(copied, skippedLinks)
}

/** Whether the folder [directory] holds at least one entry. */
private fun hasEntries(directory: Path): Boolean = Files.newDirectoryStream(directory).use { it.iterator().hasNext() }

/** Why deleting [resolved] is refused, or null when it can go ahead. */
private fun deleteRefusal(
    resolved: ResolvedSharedPath,
    recursive: Boolean,
): McpToolException? {
    val target = resolved.file.toPath()
    val isFolder = Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)
    return when {
        resolved.isVolumeRoot -> {
            McpToolException.InvalidParams("A volume root cannot be deleted")
        }

        !Files.exists(target, LinkOption.NOFOLLOW_LINKS) -> {
            McpToolException.ActionFailed("Path not found: $target")
        }

        isFolder && !recursive && hasEntries(target) -> {
            McpToolException.ActionFailed(
                "The folder is not empty: $target. Pass recursive: true to delete it and everything in it",
            )
        }

        else -> {
            null
        }
    }
}

/** [SharedFileWriter] over `java.nio.file`, on the IO dispatcher. */
class SharedFileWriterImpl
    @Inject
    constructor(
        private val guard: SharedStorageGuard,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : SharedFileWriter {
        override suspend fun write(
            path: String,
            bytes: ByteArray,
        ): String =
            runSharedIo(ioDispatcher, "write $path") {
                val target = guard.forWrite(path).file
                guard.sizeLimit().check(bytes.size.toLong(), "Content size")
                if (target.isDirectory) throw McpToolException.ActionFailed("A folder exists at ${target.path}")
                target.parentFile?.let { Files.createDirectories(it.toPath()) }
                Files.write(target.toPath(), bytes)
                target.path
            }

        override suspend fun append(
            path: String,
            bytes: ByteArray,
        ): Long =
            runSharedIo(ioDispatcher, "append to $path") {
                val target = guard.forWrite(path).file
                if (!target.isFile) throw McpToolException.ActionFailed("Not an existing file: ${target.path}")
                val newSize = target.length() + bytes.size
                guard.sizeLimit().check(newSize, "The file after appending")
                Files.write(target.toPath(), bytes, StandardOpenOption.APPEND)
                newSize
            }

        override suspend fun copy(
            source: String,
            destination: String,
            overwrite: Boolean,
        ): SharedCopyResult =
            runSharedIo(ioDispatcher, "copy $source") {
                val from = guard.forRead(source).file.toPath()
                val to = guard.forWrite(destination).file.toPath()
                transferError(from, to, overwrite)?.let { throw it }
                to.parent?.let { Files.createDirectories(it) }
                copyTree(from, to, overwrite)
            }

        override suspend fun move(
            source: String,
            destination: String,
            overwrite: Boolean,
        ): String =
            runSharedIo(ioDispatcher, "move $source") {
                val resolved = guard.forWrite(source)
                if (resolved.isVolumeRoot) throw McpToolException.InvalidParams("A volume root cannot be moved")
                val from = resolved.file.toPath()
                val to = guard.forWrite(destination).file.toPath()
                transferError(from, to, overwrite)?.let { throw it }
                to.parent?.let { Files.createDirectories(it) }
                if (overwrite) Files.move(from, to, StandardCopyOption.REPLACE_EXISTING) else Files.move(from, to)
                to.toString()
            }

        override suspend fun delete(
            path: String,
            recursive: Boolean,
        ): Int =
            runSharedIo(ioDispatcher, "delete $path") {
                val resolved = guard.forWrite(path)
                deleteRefusal(resolved, recursive)?.let { throw it }
                val target = resolved.file.toPath()
                val entries = if (recursive) treeEntries(target) else listOf(target)
                entries.asReversed().forEach { Files.delete(it) }
                entries.size
            }

        override suspend fun makeDirectory(path: String): Boolean =
            runSharedIo(ioDispatcher, "create $path") {
                val target = guard.forWrite(path).file
                if (target.exists() && !target.isDirectory) {
                    throw McpToolException.ActionFailed("A file exists at ${target.path}")
                }
                val created = !target.isDirectory
                if (created) Files.createDirectories(target.toPath())
                created
            }
    }
