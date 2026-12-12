package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.assistant.AssistantResolver
import com.danielealbano.androidremotecontrolmcp.services.assistant.AssistantResolverImpl
import com.danielealbano.androidremotecontrolmcp.services.clipboard.ClipboardReader
import com.danielealbano.androidremotecontrolmcp.services.clipboard.ForegroundClipboardReader
import com.danielealbano.androidremotecontrolmcp.services.inputmethods.InputMethodController
import com.danielealbano.androidremotecontrolmcp.services.inputmethods.InputMethodControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.keys.KeyCodeCatalog
import com.danielealbano.androidremotecontrolmcp.services.keys.KeyCodeCatalogImpl
import com.danielealbano.androidremotecontrolmcp.services.keys.MediaKeyDispatcher
import com.danielealbano.androidremotecontrolmcp.services.keys.MediaKeyDispatcherImpl
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerClient
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerClientImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Bindings of the keys, input method and automation tools' services, and of the clipboard reader of get_clipboard. */
@Module
@InstallIn(SingletonComponent::class)
abstract class KeysAutomationModule {
    @Binds
    @Singleton
    abstract fun bindKeyCodeCatalog(impl: KeyCodeCatalogImpl): KeyCodeCatalog

    @Binds
    abstract fun bindMediaKeyDispatcher(impl: MediaKeyDispatcherImpl): MediaKeyDispatcher

    @Binds
    abstract fun bindInputMethodController(impl: InputMethodControllerImpl): InputMethodController

    @Binds
    abstract fun bindTaskerClient(impl: TaskerClientImpl): TaskerClient

    @Binds
    abstract fun bindAssistantResolver(impl: AssistantResolverImpl): AssistantResolver

    @Binds
    abstract fun bindClipboardReader(impl: ForegroundClipboardReader): ClipboardReader
}
