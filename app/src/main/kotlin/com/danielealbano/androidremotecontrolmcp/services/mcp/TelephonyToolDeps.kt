package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.services.telephony.BlockedNumberStore
import com.danielealbano.androidremotecontrolmcp.services.telephony.CallCompanion
import com.danielealbano.androidremotecontrolmcp.services.telephony.CallLogWriter
import com.danielealbano.androidremotecontrolmcp.services.telephony.InCallAudioPlatform
import com.danielealbano.androidremotecontrolmcp.services.telephony.UssdSender
import com.danielealbano.androidremotecontrolmcp.services.telephony.VoicemailStore
import javax.inject.Inject

/**
 * What the advanced calls tools act through: the calls tools' own dependencies (SIMs, call log search, keyed-call
 * store, Privacy Mode, call parties) and the services of the call log writes, USSD, in-call audio, blocked numbers and
 * voicemail.
 */
data class TelephonyToolDeps
    @Inject
    constructor(
        val calls: CallsToolDeps,
        val callLogWriter: CallLogWriter,
        val ussdSender: UssdSender,
        val inCallAudio: InCallAudioPlatform,
        val callCompanion: CallCompanion,
        val blockedNumbers: BlockedNumberStore,
        val voicemails: VoicemailStore,
    )
