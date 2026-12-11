package com.danielealbano.androidremotecontrolmcp.mcp.tools

import com.danielealbano.androidremotecontrolmcp.data.model.ToolPermissionsConfig
import com.danielealbano.androidremotecontrolmcp.services.mcp.FilesMediaToolDeps

/**
 * Registers the storage and media tools (shared storage by path, the gallery, printing, media routes), each only
 * while it is enabled in Settings, MCP Tools.
 */
fun registerFilesMediaTools(
    registrar: LoggedToolRegistrar,
    deps: FilesMediaToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    registerPathReadTools(registrar, deps, toolNamePrefix, perms)
    registerPathWriteTools(registrar, deps, toolNamePrefix, perms)
    registerGalleryTools(registrar, deps, toolNamePrefix, perms)
    registerPrintCastTools(registrar, deps, toolNamePrefix, perms)
}

private fun registerPathReadTools(
    registrar: LoggedToolRegistrar,
    deps: FilesMediaToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    if (perms.isToolEnabled(GetAllFilesAccessStatusHandler.TOOL_NAME)) {
        GetAllFilesAccessStatusHandler(deps.storageAccess).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListPathHandler.TOOL_NAME)) {
        ListPathHandler(deps.fileReader).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(StatPathHandler.TOOL_NAME)) {
        StatPathHandler(deps.fileReader).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ReadPathHandler.TOOL_NAME)) {
        ReadPathHandler(deps.fileReader).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(SearchPathsHandler.TOOL_NAME)) {
        SearchPathsHandler(deps.fileReader).register(registrar, toolNamePrefix)
    }
}

private fun registerPathWriteTools(
    registrar: LoggedToolRegistrar,
    deps: FilesMediaToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    if (perms.isToolEnabled(WritePathHandler.TOOL_NAME)) {
        WritePathHandler(deps.fileWriter).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(AppendPathHandler.TOOL_NAME)) {
        AppendPathHandler(deps.fileWriter).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(CopyPathHandler.TOOL_NAME)) {
        CopyPathHandler(deps.fileWriter).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(MovePathHandler.TOOL_NAME)) {
        MovePathHandler(deps.fileWriter).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(DeletePathHandler.TOOL_NAME)) {
        DeletePathHandler(deps.fileWriter).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(MakeDirectoryHandler.TOOL_NAME)) {
        MakeDirectoryHandler(deps.fileWriter).register(registrar, toolNamePrefix)
    }
}

private fun registerGalleryTools(
    registrar: LoggedToolRegistrar,
    deps: FilesMediaToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    val packageName = deps.storageAccess.packageName
    if (perms.isToolEnabled(SearchMediaHandler.TOOL_NAME)) {
        SearchMediaHandler(deps.mediaLibrary, packageName).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(GetMediaDetailsHandler.TOOL_NAME)) {
        GetMediaDetailsHandler(deps.mediaLibrary, packageName).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListMediaAlbumsHandler.TOOL_NAME)) {
        ListMediaAlbumsHandler(deps.mediaLibrary, packageName).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(DeleteMediaHandler.TOOL_NAME)) {
        DeleteMediaHandler(deps.mediaLibrary, deps.storageAccess).register(registrar, toolNamePrefix)
    }
}

private fun registerPrintCastTools(
    registrar: LoggedToolRegistrar,
    deps: FilesMediaToolDeps,
    toolNamePrefix: String,
    perms: ToolPermissionsConfig,
) {
    if (perms.isToolEnabled(PrintFileHandler.TOOL_NAME)) {
        PrintFileHandler(deps.fileReader, deps.mediaLibrary, deps.printLauncher).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(ListMediaRoutesHandler.TOOL_NAME)) {
        ListMediaRoutesHandler(deps.mediaRoutes).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(SelectMediaRouteHandler.TOOL_NAME)) {
        SelectMediaRouteHandler(deps.mediaRoutes).register(registrar, toolNamePrefix)
    }
    if (perms.isToolEnabled(OpenCastSettingsHandler.TOOL_NAME)) {
        OpenCastSettingsHandler(deps.mediaRoutes).register(registrar, toolNamePrefix)
    }
}
