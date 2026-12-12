package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import javax.inject.Inject

private const val MAX_PATH_LENGTH = 4096
private const val PARENT_SEGMENT = ".."
private const val CURRENT_SEGMENT = "."
private const val ANDROID_DIR = "android"
private val APP_PRIVATE_DIRS = setOf("data", "obb")

/**
 * A client path checked against shared storage.
 *
 * @property file The real location: symbolic links resolved, `.` segments and repeated slashes removed.
 * @property root The real root of the volume holding it.
 */
data class ResolvedSharedPath(
    val file: File,
    val root: File,
) {
    /** Whether the path is the root of its volume. */
    val isVolumeRoot: Boolean
        get() = file == root
}

/**
 * Whether [path], inside the volume [root], is in a folder apps keep their own files in (`Android/data`,
 * `Android/obb`, any case): the app's own external files and the folders of other apps.
 */
internal fun isAppPrivatePath(
    root: Path,
    path: Path,
): Boolean {
    val relative = root.relativize(path)
    return relative.nameCount >= 2 &&
        relative.getName(0).toString().equals(ANDROID_DIR, ignoreCase = true) &&
        relative.getName(1).toString().lowercase() in APP_PRIVATE_DIRS
}

/**
 * Turns a client path into a real path inside shared storage, refusing every way out: a relative path, a `..`
 * segment, a symbolic link (or a broken one) leading outside the volumes, and the folders apps keep their own
 * files in.
 */
class SharedPathResolver
    @Inject
    constructor() {
        /**
         * The real path of [rawPath] inside one of [roots]. The path need not exist: its existing part is resolved,
         * symbolic links included, and the rest appended.
         *
         * @throws McpToolException.InvalidParams the path is empty, relative, too long, or has a NUL or a `..` segment
         * @throws McpToolException.PermissionDenied the path leads outside [roots] or into an app's private folder
         */
        fun resolve(
            rawPath: String,
            roots: List<File>,
        ): ResolvedSharedPath {
            val real = realPathOf(validSegments(rawPath))
            val realRoots = roots.mapNotNull { realOrNull(it.toPath()) }
            val root =
                realRoots.firstOrNull { real.startsWith(it) }
                    ?: throw McpToolException.PermissionDenied(
                        "Path is outside shared storage. Allowed roots: ${realRoots.joinToString(", ")}",
                    )
            if (isAppPrivatePath(root, real)) {
                throw McpToolException.PermissionDenied(
                    "Android/data and Android/obb hold the private files of apps and cannot be reached",
                )
            }
            return ResolvedSharedPath(real.toFile(), root.toFile())
        }

        private fun validSegments(rawPath: String): List<String> {
            val segments = rawPath.split('/')
            val error =
                when {
                    !rawPath.startsWith("/") -> "Path must be absolute, e.g. /storage/emulated/0/Download/a.txt"
                    rawPath.length > MAX_PATH_LENGTH -> "Path is longer than $MAX_PATH_LENGTH characters"
                    rawPath.contains('\u0000') -> "Path must not contain a NUL character"
                    PARENT_SEGMENT in segments -> "Path must not contain '..' segments: give the absolute path"
                    else -> null
                }
            if (error != null) throw McpToolException.InvalidParams(error)
            return segments.filter { it.isNotEmpty() && it != CURRENT_SEGMENT }
        }

        private fun realPathOf(segments: List<String>): Path {
            var existing: Path = Paths.get("/")
            var index = 0
            while (index < segments.size && existsNoFollow(existing.resolve(segments[index]))) {
                existing = existing.resolve(segments[index])
                index++
            }
            val realExisting =
                realOrNull(existing)
                    ?: throw McpToolException.PermissionDenied("Path goes through a broken symbolic link: $existing")
            return segments.drop(index).fold(realExisting) { path, segment -> path.resolve(segment) }
        }

        private fun existsNoFollow(path: Path): Boolean = Files.exists(path, LinkOption.NOFOLLOW_LINKS)

        private fun realOrNull(path: Path): Path? =
            try {
                path.toRealPath()
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            }
    }
