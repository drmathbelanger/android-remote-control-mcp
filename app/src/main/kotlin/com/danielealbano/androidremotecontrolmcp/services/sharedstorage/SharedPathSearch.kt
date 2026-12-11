package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

import com.danielealbano.androidremotecontrolmcp.data.model.FileInfo
import com.danielealbano.androidremotecontrolmcp.services.storage.MimeTypeUtils
import java.io.File
import java.nio.file.Files

/** The most entries a search looks at before it stops, so a search over a whole card stays bounded. */
internal const val MAX_SCANNED_ENTRIES = 20_000

/** Folders first, then files, each group in name order: the order of `list_files`. */
internal val SHARED_ENTRY_ORDER: Comparator<File> = compareByDescending<File> { it.isDirectory }.thenBy { it.name }

/** The [FileInfo] of [file], with its absolute path. */
internal fun sharedFileInfo(file: File): FileInfo =
    FileInfo(
        name = file.name,
        path = file.path,
        isDirectory = file.isDirectory,
        size = if (file.isFile) file.length() else 0L,
        lastModified = file.lastModified().takeIf { it > 0L },
        mimeType = if (file.isFile) MimeTypeUtils.guessMimeType(file.name) else null,
    )

/**
 * The regular expression of the glob [pattern]: `*` matches any run of characters, `?` one character, everything
 * else itself; matched ignoring case.
 */
internal fun globToRegex(pattern: String): Regex {
    val body =
        buildString {
            for (char in pattern) {
                when (char) {
                    '*' -> append(".*")
                    '?' -> append('.')
                    else -> append(Regex.escape(char.toString()))
                }
            }
        }
    return Regex(body, RegexOption.IGNORE_CASE)
}

/**
 * The entries below [start] (inside the volume [root]) that [request] asks for, breadth first. Symbolic links are
 * never followed and the private folders of apps never entered.
 */
internal fun searchSharedEntries(
    start: File,
    root: File,
    request: SharedSearchRequest,
): SharedSearchResult {
    val matcher = globToRegex(request.namePattern)
    val wanted = request.offset + request.limit
    val matches = mutableListOf<File>()
    val queue = ArrayDeque<Pair<File, Int>>()
    queue.addLast(start to 1)
    var scanned = 0
    while (queue.isNotEmpty() && matches.size <= wanted && scanned < MAX_SCANNED_ENTRIES) {
        val (directory, depth) = queue.removeFirst()
        val children = directory.listFiles()?.sortedBy { it.name }.orEmpty()
        scanned += children.size
        matches += children.filter { matcher.matches(it.name) && request.type.accepts(it) }
        if (depth < request.maxDepth) {
            children.filter { isDescendable(it, root) }.forEach { queue.addLast(it to depth + 1) }
        }
    }
    return SharedSearchResult(
        matches = matches.drop(request.offset).take(request.limit).map { sharedFileInfo(it) },
        hasMore = matches.size > wanted,
        scanTruncated = scanned >= MAX_SCANNED_ENTRIES && queue.isNotEmpty(),
    )
}

private fun isDescendable(
    file: File,
    root: File,
): Boolean =
    file.isDirectory &&
        !Files.isSymbolicLink(file.toPath()) &&
        !isAppPrivatePath(root.toPath(), file.toPath())
