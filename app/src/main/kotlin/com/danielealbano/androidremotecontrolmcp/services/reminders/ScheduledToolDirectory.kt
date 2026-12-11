package com.danielealbano.androidremotecontrolmcp.services.reminders

import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import javax.inject.Inject
import javax.inject.Singleton

/** A tool's registered handler, logged like a client's call. */
typealias ScheduledToolHandler = suspend (CallToolRequest) -> CallToolResult

/**
 * The tools of the MCP server running now, by their un-prefixed names, so a scheduled action calls the very handler a
 * client would. Each server start attaches its own tools, replacing the previous server's.
 */
@Singleton
class ScheduledToolDirectory
    @Inject
    constructor() {
        private class Attached(
            val toolNamePrefix: String,
            val lookup: (String) -> ScheduledToolHandler?,
        )

        @Volatile
        private var attached: Attached? = null

        /** Attaches the tools of the server just started, named with [toolNamePrefix], found by [lookup]. */
        fun attach(
            toolNamePrefix: String,
            lookup: (String) -> ScheduledToolHandler?,
        ) {
            attached = Attached(toolNamePrefix, lookup)
        }

        /** The handler of the tool [toolName] (un-prefixed) on the attached server; null when it has no such tool. */
        fun handlerOf(toolName: String): ScheduledToolHandler? = attached?.lookup?.invoke(toolName)

        /** [name] without the attached server's tool name prefix, when it starts with it. */
        fun unprefixed(name: String): String = attached?.let { name.removePrefix(it.toolNamePrefix) } ?: name

        /** [toolName] with the attached server's tool name prefix. */
        fun prefixed(toolName: String): String = (attached?.toolNamePrefix ?: "") + toolName
    }
