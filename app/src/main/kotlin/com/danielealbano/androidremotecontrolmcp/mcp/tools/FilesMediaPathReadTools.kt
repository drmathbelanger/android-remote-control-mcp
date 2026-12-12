package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.FileInfo
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedEntryType
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileReader
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedSearchRequest
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedStorageAccess
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.allFilesAccessGrantCommand
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val PARAM_OFFSET = "offset"
private const val PARAM_LIMIT = "limit"
private const val PARAM_BYTE_OFFSET = "byte_offset"
private const val PARAM_BYTE_COUNT = "byte_count"
private const val PARAM_MAX_DEPTH = "max_depth"
private const val DEFAULT_SEARCH_DEPTH = 8
private const val DEFAULT_SEARCH_LIMIT = 100
private const val MAX_PAGE = SharedFileReader.MAX_PAGE_ENTRIES
private const val MAX_LINES = SharedFileReader.MAX_READ_LINES
private const val MAX_BYTES = SharedFileReader.MAX_READ_BYTES
private const val MAX_DEPTH = SharedFileReader.MAX_SEARCH_DEPTH

/** The JSON of a file or folder, with the fields of `list_files`. */
internal fun fileInfoJson(info: FileInfo): JsonObject =
    buildJsonObject {
        put("name", info.name)
        put("path", info.path)
        put("is_directory", info.isDirectory)
        put("size", info.size)
        put("last_modified", info.lastModified)
        put("mime_type", info.mimeType)
    }

/** The schema of a tool whose only parameter is `path`. */
internal fun pathOnlySchema(): ToolSchema =
    ToolSchema(
        properties = buildJsonObject { schemaProperty(PARAM_SHARED_PATH, "string", PATH_DESCRIPTION) },
        required = listOf(PARAM_SHARED_PATH),
    )

private fun listPathSchema(): ToolSchema {
    val properties =
        buildJsonObject {
            schemaProperty(PARAM_SHARED_PATH, "string", "Absolute path of the folder, e.g. /storage/emulated/0")
            schemaProperty(PARAM_OFFSET, "integer", "Entries to skip", JsonPrimitive(0))
            schemaProperty(PARAM_LIMIT, "integer", "Entries to return (max $MAX_PAGE)", JsonPrimitive(MAX_PAGE))
        }
    return ToolSchema(properties = properties, required = listOf(PARAM_SHARED_PATH))
}

private fun readPathSchema(): ToolSchema {
    val properties =
        buildJsonObject {
            schemaProperty(PARAM_SHARED_PATH, "string", PATH_DESCRIPTION)
            enumProperty(PARAM_ENCODING, ENCODINGS, "text: numbered lines; base64: byte chunks", ENCODING_TEXT)
            schemaProperty(PARAM_OFFSET, "integer", "text: first line, from 1", JsonPrimitive(1))
            schemaProperty(PARAM_LIMIT, "integer", "text: lines (max $MAX_LINES)", JsonPrimitive(MAX_LINES))
            schemaProperty(PARAM_BYTE_OFFSET, "integer", "base64: first byte, from 0", JsonPrimitive(0))
            schemaProperty(PARAM_BYTE_COUNT, "integer", "base64: bytes (max $MAX_BYTES)", JsonPrimitive(MAX_BYTES))
        }
    return ToolSchema(properties = properties, required = listOf(PARAM_SHARED_PATH))
}

private fun searchPathsSchema(): ToolSchema {
    val types = SharedEntryType.entries.map { it.jsonValue }
    val properties =
        buildJsonObject {
            schemaProperty(PARAM_SHARED_PATH, "string", "Absolute path of the folder to search in")
            schemaProperty("name", "string", "Glob on names, e.g. *.pdf", JsonPrimitive("*"))
            enumProperty("type", types, "Kind of entries", SharedEntryType.ANY.jsonValue)
            schemaProperty(
                PARAM_MAX_DEPTH,
                "integer",
                "Folder levels to search, 1 = the folder only (max $MAX_DEPTH)",
                JsonPrimitive(DEFAULT_SEARCH_DEPTH),
            )
            schemaProperty(PARAM_OFFSET, "integer", "Matches to skip", JsonPrimitive(0))
            schemaProperty(
                PARAM_LIMIT,
                "integer",
                "Matches to return (max $MAX_PAGE)",
                JsonPrimitive(DEFAULT_SEARCH_LIMIT),
            )
        }
    return ToolSchema(properties = properties, required = listOf(PARAM_SHARED_PATH))
}

// ─────────────────────────────────────────────────────────────────────────────
// get_all_files_access_status
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `get_all_files_access_status`: whether All files access is granted, how to grant it, and the
 * volumes of shared storage the path tools reach.
 */
class GetAllFilesAccessStatusHandler(
    private val access: SharedStorageAccess,
) {
    fun execute(): CallToolResult {
        val result =
            buildJsonObject {
                put("granted", access.isAllFilesAccessGranted())
                put("grant_command", allFilesAccessGrantCommand(access.packageName))
                put("grant_on_device", "Settings > Apps > Special app access > All files access")
                putJsonArray("volumes") {
                    access.volumes().forEach { volume ->
                        addJsonObject {
                            put("path", volume.path)
                            put("description", volume.description)
                            put("primary", volume.primary)
                            put("removable", volume.removable)
                            put("read_only", volume.readOnly)
                        }
                    }
                }
            }
        return McpToolUtils.untrustedTextResult(result.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Says whether All files access (MANAGE_EXTERNAL_STORAGE) is granted, which the path tools need, " +
                    "the adb command that grants it, and the shared storage volumes (internal, SD cards).",
            inputSchema = ToolSchema(properties = buildJsonObject {}, required = emptyList()),
        ) { execute() }
    }

    companion object {
        const val TOOL_NAME = "get_all_files_access_status"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// list_path
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `list_path`: the entries of a folder of shared storage, one page at a time. */
class ListPathHandler(
    private val reader: SharedFileReader,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val path = McpToolUtils.requireString(arguments, PARAM_SHARED_PATH)
        val offset = intInRange(arguments, PARAM_OFFSET, 0, 0..Int.MAX_VALUE)
        val result = reader.list(path, offset, intInRange(arguments, PARAM_LIMIT, MAX_PAGE, 1..MAX_PAGE))
        val json =
            buildJsonObject {
                putJsonArray("files") { result.files.forEach { add(fileInfoJson(it)) } }
                put("total_count", result.totalCount)
                put("has_more", result.hasMore)
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Lists a folder of shared storage by absolute path (needs All files access), folders first, " +
                    "with name, path, is_directory, size, last_modified and mime_type.",
            inputSchema = listPathSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "list_path"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// stat_path
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `stat_path`: what a path of shared storage is. */
class StatPathHandler(
    private val reader: SharedFileReader,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val stat = reader.stat(McpToolUtils.requireString(arguments, PARAM_SHARED_PATH))
        val json =
            buildJsonObject {
                fileInfoJson(stat.entry).forEach { (key, value) -> put(key, value) }
                put("is_file", stat.isFile)
                put("readable", stat.readable)
                put("writable", stat.writable)
                put("hidden", stat.hidden)
                put("child_count", stat.childCount)
                put("volume_root", stat.volumeRoot)
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Describes a path of shared storage (needs All files access): its real path, kind, size, " +
                    "last_modified, mime_type, readable, writable, hidden, child_count and volume_root.",
            inputSchema = pathOnlySchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "stat_path"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// read_path
// ─────────────────────────────────────────────────────────────────────────────

/**
 * MCP tool handler for `read_path`: a file of shared storage read by pages, as text lines (like `read_file`) or as
 * Base64 byte chunks for any file.
 */
class ReadPathHandler(
    private val reader: SharedFileReader,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val path = McpToolUtils.requireString(arguments, PARAM_SHARED_PATH)
        val base64 = requireEncoding(arguments) == ENCODING_BASE64
        return if (base64) readBytes(path, arguments) else readText(path, arguments)
    }

    private suspend fun readText(
        path: String,
        arguments: JsonObject?,
    ): CallToolResult {
        val offset = intInRange(arguments, PARAM_OFFSET, 1, 1..Int.MAX_VALUE)
        val result = reader.readText(path, offset, intInRange(arguments, PARAM_LIMIT, MAX_LINES, 1..MAX_LINES))
        val numbered = result.content.split("\n").mapIndexed { index, line -> "${result.startLine + index}| $line" }
        val more =
            if (result.hasMore) {
                "\n--- More lines available. Use offset=${result.endLine + 1} to continue reading. " +
                    "Total lines: ${result.totalLines} ---"
            } else {
                ""
            }
        return McpToolUtils.untrustedTextResult(numbered.joinToString("\n") + more)
    }

    private suspend fun readBytes(
        path: String,
        arguments: JsonObject?,
    ): CallToolResult {
        val byteOffset = McpToolUtils.optionalLong(arguments, PARAM_BYTE_OFFSET, 0L)
        if (byteOffset < 0L) throw McpToolException.InvalidParams("Parameter '$PARAM_BYTE_OFFSET' must be >= 0")
        val chunk = reader.readBytes(path, byteOffset, intInRange(arguments, PARAM_BYTE_COUNT, MAX_BYTES, 1..MAX_BYTES))
        val json =
            buildJsonObject {
                put(PARAM_BYTE_OFFSET, chunk.offset)
                put(PARAM_BYTE_COUNT, chunk.length)
                put("total_size", chunk.totalSize)
                put("has_more", chunk.offset + chunk.length < chunk.totalSize)
                put("base64", chunk.base64)
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Reads a file of shared storage by absolute path (needs All files access). encoding=text returns " +
                    "numbered lines, $MAX_LINES per call at most (file size limit applies); encoding=base64 returns " +
                    "byte chunks of up to $MAX_BYTES bytes of any file.",
            inputSchema = readPathSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "read_path"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// search_paths
// ─────────────────────────────────────────────────────────────────────────────

/** MCP tool handler for `search_paths`: the files and folders below a folder whose names match a glob. */
class SearchPathsHandler(
    private val reader: SharedFileReader,
) {
    suspend fun execute(arguments: JsonObject?): CallToolResult {
        val typeName = McpToolUtils.optionalString(arguments, "type", SharedEntryType.ANY.jsonValue)
        val type =
            SharedEntryType.fromJson(typeName)
                ?: throw McpToolException.InvalidParams("Parameter 'type' must be file, directory or any")
        val request =
            SharedSearchRequest(
                directory = McpToolUtils.requireString(arguments, PARAM_SHARED_PATH),
                namePattern = McpToolUtils.optionalString(arguments, "name", "*").ifEmpty { "*" },
                type = type,
                maxDepth = intInRange(arguments, PARAM_MAX_DEPTH, DEFAULT_SEARCH_DEPTH, 1..MAX_DEPTH),
                offset = intInRange(arguments, PARAM_OFFSET, 0, 0..Int.MAX_VALUE),
                limit = intInRange(arguments, PARAM_LIMIT, DEFAULT_SEARCH_LIMIT, 1..MAX_PAGE),
            )
        val result = reader.search(request)
        val json =
            buildJsonObject {
                putJsonArray("matches") { result.matches.forEach { add(fileInfoJson(it)) } }
                put("has_more", result.hasMore)
                put("scan_truncated", result.scanTruncated)
            }
        return McpToolUtils.untrustedTextResult(json.toString())
    }

    fun register(
        registrar: LoggedToolRegistrar,
        toolNamePrefix: String,
    ) {
        registrar.addTool(
            toolName = TOOL_NAME,
            name = "$toolNamePrefix$TOOL_NAME",
            description =
                "Finds files and folders below a folder of shared storage whose names match a glob (* and ?, " +
                    "case-insensitive); needs All files access. Breadth first, links not followed; " +
                    "scan_truncated says the scan stopped at its limit.",
            inputSchema = searchPathsSchema(),
        ) { request -> execute(request.arguments) }
    }

    companion object {
        const val TOOL_NAME = "search_paths"
    }
}
