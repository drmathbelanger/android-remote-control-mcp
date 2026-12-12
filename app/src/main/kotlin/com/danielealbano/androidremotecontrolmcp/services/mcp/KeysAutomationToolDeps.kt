package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.services.assistant.AssistantResolver
import com.danielealbano.androidremotecontrolmcp.services.inputmethods.InputMethodController
import com.danielealbano.androidremotecontrolmcp.services.intents.IntentDispatcher
import com.danielealbano.androidremotecontrolmcp.services.keys.KeyCodeCatalog
import com.danielealbano.androidremotecontrolmcp.services.keys.MediaKeyDispatcher
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import com.danielealbano.androidremotecontrolmcp.services.tasker.TaskerClient
import javax.inject.Inject

/**
 * What the keys, input method and automation tools act through: the key codes, the media keys, the input methods,
 * Tasker, the assistant apps and the intents (voice assistant), and the elevated shell.
 */
class KeysAutomationToolDeps
    @Inject
    constructor(
        val keyCodeCatalog: KeyCodeCatalog,
        val mediaKeyDispatcher: MediaKeyDispatcher,
        val inputMethodController: InputMethodController,
        val taskerClient: TaskerClient,
        val intentDispatcher: IntentDispatcher,
        val assistantResolver: AssistantResolver,
        val elevated: ElevatedCommandRunner,
    )
