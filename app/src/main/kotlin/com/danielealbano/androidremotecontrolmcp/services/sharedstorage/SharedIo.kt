package com.danielealbano.androidremotecontrolmcp.services.sharedstorage

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException

/**
 * Runs the blocking file work [block] of [operation] on [dispatcher], turning what the file system refuses into the
 * tool errors: an [IOException] becomes [McpToolException.ActionFailed], a [SecurityException]
 * [McpToolException.PermissionDenied]. A [McpToolException] passes unchanged.
 */
internal suspend fun <T> runSharedIo(
    dispatcher: CoroutineDispatcher,
    operation: String,
    block: suspend () -> T,
): T =
    withContext(dispatcher) {
        try {
            block()
        } catch (e: IOException) {
            throw McpToolException.ActionFailed("Failed to $operation: ${describeIoFailure(e)}", e)
        } catch (e: SecurityException) {
            throw McpToolException.PermissionDenied("Android refused to $operation: ${e.message}", e)
        }
    }

/** What went wrong in [failure], in words. */
internal fun describeIoFailure(failure: IOException): String =
    when (failure) {
        is NoSuchFileException -> "not found: ${failure.file}"
        is FileAlreadyExistsException -> "already exists: ${failure.file}"
        is DirectoryNotEmptyException -> "the folder is not empty: ${failure.file}"
        is NotDirectoryException -> "not a folder: ${failure.file}"
        is AccessDeniedException -> "access denied: ${failure.file}"
        else -> failure.message ?: failure.javaClass.simpleName
    }
