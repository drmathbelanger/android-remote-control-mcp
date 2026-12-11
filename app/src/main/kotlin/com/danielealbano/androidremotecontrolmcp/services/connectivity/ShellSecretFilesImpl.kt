package com.danielealbano.androidremotecontrolmcp.services.connectivity

import android.util.Log
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.shell.ShellScratchDirectory
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

private const val TAG = "MCP:ShellSecretFiles"
private const val FILE_PREFIX = "secret-"

/**
 * Writes secrets to the shell scratch folder ([ShellScratchDirectory]), which the app and the elevated shell share
 * and which no other app can read. Each secret gets its own random file name, so concurrent calls never meet.
 */
class ShellSecretFilesImpl
    @Inject
    constructor(
        private val scratchDirectory: ShellScratchDirectory,
    ) : ShellSecretFiles {
        override fun write(secret: String): File {
            val directory =
                scratchDirectory.path()
                    ?: throw McpToolException.ActionFailed(
                        "The folder shared with the elevated shell is not available (external storage not mounted)",
                    )
            val file = File(directory, "$FILE_PREFIX${UUID.randomUUID()}")
            try {
                directory.mkdirs()
                file.writeText(secret, Charsets.UTF_8)
            } catch (e: IOException) {
                delete(file)
                throw McpToolException.ActionFailed("The secret could not be handed to the elevated shell", e)
            }
            return file
        }

        override fun delete(file: File) {
            if (file.exists() && !file.delete()) Log.w(TAG, "A secret file could not be deleted: ${file.name}")
        }
    }
