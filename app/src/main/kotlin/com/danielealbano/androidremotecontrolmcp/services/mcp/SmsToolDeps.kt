package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.mcp.IdempotencyStore
import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyModeManager
import com.danielealbano.androidremotecontrolmcp.services.calls.CallPartyResolver
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsMessaging
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsRepository
import com.danielealbano.androidremotecontrolmcp.services.storage.FileOperationProvider
import javax.inject.Inject

/**
 * What the SMS tools act through: the stored messages, sending and receiving, the keyed-call store, the Privacy Mode
 * config, the message parties (numbers and contacts) and the storage locations MMS parts are saved to and read from.
 */
class SmsToolDeps
    @Inject
    constructor(
        val repository: SmsRepository,
        val messaging: SmsMessaging,
        val idempotencyStore: IdempotencyStore,
        val privacyModeManager: PrivacyModeManager,
        val partyResolver: CallPartyResolver,
        val fileOperationProvider: FileOperationProvider,
    )
