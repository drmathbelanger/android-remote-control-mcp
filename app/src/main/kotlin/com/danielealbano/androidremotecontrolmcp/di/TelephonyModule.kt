package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.telephony.AndroidBlockedNumberStore
import com.danielealbano.androidremotecontrolmcp.services.telephony.AndroidCallLogWriter
import com.danielealbano.androidremotecontrolmcp.services.telephony.AndroidInCallAudioPlatform
import com.danielealbano.androidremotecontrolmcp.services.telephony.AndroidUssdSender
import com.danielealbano.androidremotecontrolmcp.services.telephony.AndroidVoicemailStore
import com.danielealbano.androidremotecontrolmcp.services.telephony.BlockedNumberStore
import com.danielealbano.androidremotecontrolmcp.services.telephony.CallCompanion
import com.danielealbano.androidremotecontrolmcp.services.telephony.CallLogWriter
import com.danielealbano.androidremotecontrolmcp.services.telephony.InCallAudioPlatform
import com.danielealbano.androidremotecontrolmcp.services.telephony.TelecomCallCompanion
import com.danielealbano.androidremotecontrolmcp.services.telephony.UssdSender
import com.danielealbano.androidremotecontrolmcp.services.telephony.VoicemailStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** The services of the advanced calls tools (call log writes, USSD, in-call audio, blocked numbers, voicemail). */
@Module
@InstallIn(SingletonComponent::class)
abstract class TelephonyModule {
    @Binds
    @Singleton
    abstract fun bindCallLogWriter(impl: AndroidCallLogWriter): CallLogWriter

    @Binds
    @Singleton
    abstract fun bindUssdSender(impl: AndroidUssdSender): UssdSender

    @Binds
    @Singleton
    abstract fun bindInCallAudioPlatform(impl: AndroidInCallAudioPlatform): InCallAudioPlatform

    @Binds
    @Singleton
    abstract fun bindCallCompanion(impl: TelecomCallCompanion): CallCompanion

    @Binds
    @Singleton
    abstract fun bindBlockedNumberStore(impl: AndroidBlockedNumberStore): BlockedNumberStore

    @Binds
    @Singleton
    abstract fun bindVoicemailStore(impl: AndroidVoicemailStore): VoicemailStore
}
