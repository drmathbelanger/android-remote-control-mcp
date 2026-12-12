package com.danielealbano.androidremotecontrolmcp.mcp.tools

import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** The text of an audio tool's result. */
internal fun CallToolResult.audioText(): String = (content[0] as TextContent).text

/** An audio tool's JSON text as an object, without the untrusted content warning. */
internal fun String.audioJson(): JsonObject = Json.parseToJsonElement(stripUntrustedWarning(this)).jsonObject
