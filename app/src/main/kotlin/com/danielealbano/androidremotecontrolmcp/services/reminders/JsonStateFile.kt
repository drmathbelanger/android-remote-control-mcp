package com.danielealbano.androidremotecontrolmcp.services.reminders

import com.danielealbano.androidremotecontrolmcp.utils.Logger
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

private const val TAG = "MCP:JsonStateFile"

private val STATE_JSON =
    Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

/**
 * A value of type [T] kept as JSON in [file], written atomically (a temporary file moved over it), so a crash in the
 * middle of a write leaves the previous value. Not thread-safe: its owner serializes the calls.
 */
class JsonStateFile<T>(
    private val file: File,
    private val serializer: KSerializer<T>,
    private val empty: () -> T,
) {
    /** The stored value: [empty] when there is no file yet, or when the file cannot be read, which is set aside. */
    fun read(): T {
        if (!file.exists()) return empty()
        return try {
            STATE_JSON.decodeFromString(serializer, file.readText())
        } catch (e: IllegalArgumentException) {
            setAside(e)
        } catch (e: IOException) {
            setAside(e)
        }
    }

    /** Replaces the stored value with [value]; throws [IOException] when the file cannot be written. */
    fun write(value: T) {
        val directory = checkNotNull(file.absoluteFile.parentFile) { "No directory for ${file.name}" }
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create ${directory.name}")
        val temporary = File(directory, "${file.name}.tmp")
        // Flushed to the disk before the move, so a power loss leaves the old file or the new one, never a torn one
        FileOutputStream(temporary).use { stream ->
            stream.write(STATE_JSON.encodeToString(serializer, value).toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
        Files.move(
            temporary.toPath(),
            file.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    }

    // An unreadable file is kept beside, under another name, and the state starts over empty
    private fun setAside(error: Exception): T {
        val aside = File(file.absoluteFile.parentFile, "${file.name}.unreadable-${System.currentTimeMillis()}")
        val moved = file.renameTo(aside)
        Logger.w(TAG, "Could not read ${file.name}, set aside: $moved", error)
        return empty()
    }
}
