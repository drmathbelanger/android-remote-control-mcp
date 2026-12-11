package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.media.MediaLibrary
import com.danielealbano.androidremotecontrolmcp.services.media.MediaLibraryImpl
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.MediaRouteController
import com.danielealbano.androidremotecontrolmcp.services.mediaroute.MediaRouteControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.printing.PrintLauncher
import com.danielealbano.androidremotecontrolmcp.services.printing.PrintLauncherImpl
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileReader
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileReaderImpl
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileWriter
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedFileWriterImpl
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedStorageAccess
import com.danielealbano.androidremotecontrolmcp.services.sharedstorage.SharedStorageAccessImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** The services of the storage and media tools: shared storage by path, the gallery, printing, media routes. */
@Module
@InstallIn(SingletonComponent::class)
abstract class FilesMediaModule {
    @Binds
    abstract fun bindSharedStorageAccess(impl: SharedStorageAccessImpl): SharedStorageAccess

    @Binds
    abstract fun bindSharedFileReader(impl: SharedFileReaderImpl): SharedFileReader

    @Binds
    abstract fun bindSharedFileWriter(impl: SharedFileWriterImpl): SharedFileWriter

    @Binds
    abstract fun bindMediaLibrary(impl: MediaLibraryImpl): MediaLibrary

    @Binds
    abstract fun bindPrintLauncher(impl: PrintLauncherImpl): PrintLauncher

    @Binds
    abstract fun bindMediaRouteController(impl: MediaRouteControllerImpl): MediaRouteController
}
