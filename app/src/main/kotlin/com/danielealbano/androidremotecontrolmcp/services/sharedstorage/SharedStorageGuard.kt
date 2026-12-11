package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

import com.danielealbano.androidremotecontrolmcp.data.repository.SettingsRepository
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import java.io.File
import javax.inject.Inject

private const val BYTES_PER_MB = 1024L * 1024L

/**
 * The configured file size limit, which every path operation that moves content through the MCP connection obeys.
 *
 * @property megabytes The limit set in the app, in MB.
 */
data class SharedSizeLimit(
    val megabytes: Int,
) {
    /** The limit in bytes. */
    val bytes: Long
        get() = megabytes.toLong() * BYTES_PER_MB

    /** Throws [McpToolException.ActionFailed] when [size] bytes of [what] exceed the limit. */
    fun check(
        size: Long,
        what: String,
    ) {
        if (size > bytes) {
            throw McpToolException.ActionFailed(
                "$what ($size bytes) exceeds the configured file size limit of $megabytes MB",
            )
        }
    }
}

/** What every path operation checks first: All files access, the path inside shared storage, the size limit. */
class SharedStorageGuard
    @Inject
    constructor(
        private val access: SharedStorageAccess,
        private val resolver: SharedPathResolver,
        private val settingsRepository: SettingsRepository,
    ) {
        /** [rawPath] resolved inside any mounted volume, once All files access is checked. */
        fun forRead(rawPath: String): ResolvedSharedPath {
            requireAccess()
            return resolver.resolve(rawPath, access.volumes().map { File(it.path) })
        }

        /** [rawPath] resolved inside a volume mounted read-write, once All files access is checked. */
        fun forWrite(rawPath: String): ResolvedSharedPath {
            requireAccess()
            return resolver.resolve(rawPath, access.volumes().filterNot { it.readOnly }.map { File(it.path) })
        }

        /** The configured file size limit. */
        suspend fun sizeLimit(): SharedSizeLimit = SharedSizeLimit(settingsRepository.getServerConfig().fileSizeLimitMb)

        private fun requireAccess() {
            if (!access.isAllFilesAccessGranted()) {
                throw McpToolException.PermissionDenied(allFilesAccessMissingMessage(access.packageName))
            }
        }
    }
