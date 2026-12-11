package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.services.audio.AudioController
import com.danielealbano.androidremotecontrolmcp.services.audio.AudioSessions
import com.danielealbano.androidremotecontrolmcp.services.audio.MediaSessions
import javax.inject.Inject

/** What the audio tools act through: volume and Do Not Disturb, the media sessions, and what plays or records. */
class AudioToolDeps
    @Inject
    constructor(
        val audioController: AudioController,
        val mediaSessions: MediaSessions,
        val sessions: AudioSessions,
    )
