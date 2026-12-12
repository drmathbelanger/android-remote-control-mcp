package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileWriter
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

private const val PARAM_SOURCE = "source"
private const val PARAM_DESTINATION = "destination"
private const val PARAM_OVERWRITE = "overwrite"
private const val PARAM_RECURSIVE = "recursive"
private const val PARAM_CONTENT = "content"

private fun contentSchema(contentDescription: String): ToolSchema {
    val properties =
        buildJsonObject {
            schemaProperty(PARAM_SHARED_PATH, "string", PATH_DESCRIPTION)
            schemaProperty(PARAM_CONTENT, "string", contentDescription)
            enumProperty(PARAM_ENCODING, ENCODINGS, "text: UTF-8 text; base64: bytes in Base64", ENCODING_TEXT)
        }
    return ToolSchema(properties = properties, required = listOf(PARAM_SHARED_PATH, PARAM_CONTENT))
}

private fun transferSchema(): ToolSchema {
    val properties =
        buildJsonObject {
            schemaProperty(PARAM_SOURCE, "string", "Absolute path of the file or folder")
            schemaProperty(PARAM_DESTINATION, "string", "Absolute path it gets, the new name included")
            schemaProperty(PARAM_OVERWRITE, "boolean", "Replace an existing destination", JsonPrimitive(false))
        }
    return ToolSchema(properties = properties, required = listOf(PARAM_SOURCE, PARAM_DESTINATION))
}

private fun deleteSchema(): ToolSchema {
    val properties =
        buildJsonObject {
            schemaProperty(PARAM_SHARED_PATH, "string", PATH_DESCRIPTION)
            schemaProperty(PARAM_RECURSIVE, "boolean", "Delete a folder and everything in it", JsonPrimitive(false))
        }
    return ToolSchema(properties = properties, required = listOf(PARAM_SHARED_PATH))
}

/** The `source`, `destination` and `overwrite` of a copy or a move. */
private data class TransferArguments(
    val source: String,
    val destination: String,
    val overwrite: Boolean,
) {
    companion object {
        fun of(arguments: JsonObject?): TransferArguments =
            TransferArguments(
                source = McpToolUtils.requireString(arguments, PARAM_SOURCE),
                destination = McpToolUtils.requireString(arguments, PARAM_DESTINATION),
                overwrite = McpToolUtils.optionalBoolean(arguments, PARAM_OVERWRITE, false),
            )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// write_path
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `write_path`: writes a file of shared storage, creating it and its missing folders. */
class WritePathHandler(
    private val writer: SharedFileWriter,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val path = McpToolUtils.requireString(arguments, PARAM_SHARED_PATH)
        val bytes = contentBytes(arguments)
        val written = writer.write(path, bytes)
        return McpToolUtils.textResult("File written successfully: $written (${bytes.size} bytes)")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Writes a file of shared storage by absolute path (needs All files access), creating it and its " +
                    "missing folders and replacing what it held; content is UTF-8 text or Base64 bytes, held to " +
                    "the file size limit.",
            inputSchema = contentSchema("What to write; empty for an empty file"),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "write_path"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// append_path
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `append_path`: adds content to the end of an existing file of shared storage. */
class AppendPathHandler(
    private val writer: SharedFileWriter,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val path = McpToolUtils.requireString(arguments, PARAM_SHARED_PATH)
        val newSize = writer.append(path, contentBytes(arguments))
        return McpToolUtils.textResult("Content appended successfully to: $path (now $newSize bytes)")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Adds content (UTF-8 text or Base64 bytes) to the end of an existing file of shared storage " +
                    "(needs All files access); the file size limit applies to the file after appending.",
            inputSchema = contentSchema("What to add"),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "append_path"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// copy_path
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `copy_path`: copies a file or a folder tree inside shared storage. */
class CopyPathHandler(
    private val writer: SharedFileWriter,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val transfer = TransferArguments.of(arguments)
        val result = writer.copy(transfer.source, transfer.destination, transfer.overwrite)
        val links = if (result.skippedLinks > 0) ", ${result.skippedLinks} symbolic link(s) left out" else ""
        return McpToolUtils.textResult(
            "Copied ${result.copied} entr${if (result.copied == 1) "y" else "ies"} to ${transfer.destination}$links",
        )
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Copies a file or a folder (with everything in it, at most " +
                    "${SharedFileWriter.MAX_TREE_ENTRIES} entries) inside shared storage (needs All files access); " +
                    "missing folders of the destination are created, folders merge, links are not copied.",
            inputSchema = transferSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "copy_path"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// move_path
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `move_path`: moves or renames a file or a folder inside shared storage. */
class MovePathHandler(
    private val writer: SharedFileWriter,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val transfer = TransferArguments.of(arguments)
        val moved = writer.move(transfer.source, transfer.destination, transfer.overwrite)
        return McpToolUtils.textResult("Moved ${transfer.source} to $moved")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Moves or renames a file or a folder inside shared storage (needs All files access), creating " +
                    "missing folders of the destination. A folder with entries cannot move to another volume: " +
                    "copy it, then delete it.",
            inputSchema = transferSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "move_path"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// delete_path
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `delete_path`: deletes a file or a folder of shared storage. */
class DeletePathHandler(
    private val writer: SharedFileWriter,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val path = McpToolUtils.requireString(arguments, PARAM_SHARED_PATH)
        val deleted = writer.delete(path, McpToolUtils.optionalBoolean(arguments, PARAM_RECURSIVE, false))
        return McpToolUtils.textResult("Deleted $path ($deleted entr${if (deleted == 1) "y" else "ies"})")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Deletes a file or an empty folder of shared storage (needs All files access); recursive=true " +
                    "deletes a folder with everything in it (at most ${SharedFileWriter.MAX_TREE_ENTRIES} entries). " +
                    "Nothing goes to a trash: it cannot be undone. A volume root is refused.",
            inputSchema = deleteSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "delete_path"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// make_directory
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `make_directory`: creates a folder of shared storage and its missing parents. */
class MakeDirectoryHandler(
    private val writer: SharedFileWriter,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val path = McpToolUtils.requireString(arguments, PARAM_SHARED_PATH)
        val created = writer.makeDirectory(path)
        return McpToolUtils.textResult(if (created) "Folder created: $path" else "Folder already exists: $path")
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Creates a folder of shared storage and its missing parents (needs All files access); an " +
                    "existing folder is left as it is.",
            inputSchema = pathOnlySchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "make_directory"
    }
}
