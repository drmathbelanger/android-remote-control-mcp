package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.audio.AudioController
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioControllerImpl
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioPlayer
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioPlayerImpl
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioRecorder
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioRecorderImpl
import com.danielealbano.androidremotecontrolmcp.services.audio.MediaSessions
import com.danielealbano.androidremotecontrolmcp.services.audio.MediaSessionsImpl
import com.danielealbano.androidremotecontrolmcp.services.audio.SpeechSynthesizer
import com.danielealbano.androidremotecontrolmcp.services.audio.SpeechSynthesizerImpl
import com.danielealbano.androidremotecontrolmcp.services.audio.VibrationController
import com.danielealbano.androidremotecontrolmcp.services.audio.VibrationControllerImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** The audio tools' services: stateless controllers, and the singletons that hold what plays or records. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AudioModule {
    @Binds
    abstract fun bindAudioController(impl: AudioControllerImpl): AudioController

    @Binds
    abstract fun bindMediaSessions(impl: MediaSessionsImpl): MediaSessions

    @Binds
    abstract fun bindVibrationController(impl: VibrationControllerImpl): VibrationController

    @Binds
    @Singleton
    abstract fun bindAudioPlayer(impl: AudioPlayerImpl): AudioPlayer

    @Binds
    @Singleton
    abstract fun bindSpeechSynthesizer(impl: SpeechSynthesizerImpl): SpeechSynthesizer

    @Binds
    @Singleton
    abstract fun bindAudioRecorder(impl: AudioRecorderImpl): AudioRecorder
}
