package com.danielealbano.androidremotecontrolmcp.services.reminders

import com.danielealbano.androidremotecontrolmcp.data.model.ServerStatus
import com.danielealbano.androidremotecontrolmcp.services.mcp.McpServerService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Whether the MCP server runs, as a scheduled action needs it. */
interface McpServerState {
    /** Waits up to [timeoutMs] for the MCP server to run; true when it runs, false when it still does not. */
    suspend fun awaitRunning(timeoutMs: Long): Boolean
}

/** [McpServerState] on the status [McpServerService] publishes. */
class McpServerStateImpl
    @Inject
    constructor() : McpServerState {
        override suspend fun awaitRunning(timeoutMs: Long): Boolean =
            withTimeoutOrNull(timeoutMs) { McpServerService.serverStatus.first { it is ServerStatus.Running } } != null
    }
