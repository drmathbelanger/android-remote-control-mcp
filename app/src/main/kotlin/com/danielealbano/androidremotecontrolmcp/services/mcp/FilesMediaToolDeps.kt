package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.services.media.MediaLibrary
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.MediaRouteController
import com.danielealbano.androidremotecontrolmcp.services.printing.PrintLauncher
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileReader
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileWriter
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedStorageAccess
import javax.inject.Inject

/** What the storage and media tools act through: shared storage by path, the gallery, printing and media routes. */
class FilesMediaToolDeps
    @Inject
    constructor(
        val storageAccess: SharedStorageAccess,
        val fileReader: SharedFileReader,
        val fileWriter: SharedFileWriter,
        val mediaLibrary: MediaLibrary,
        val printLauncher: PrintLauncher,
        val mediaRoutes: MediaRouteController,
    )
