package com.danielealbano.androidremotecontrolmcp.services.keys

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Sends media keys to the media session that receives them, without elevation. */
interface MediaKeyDispatcher {
    /**
     * Sends [presses] presses (a down then an up event each) of the media key [code] through
     * [AudioManager.dispatchMediaKeyEvent]. Android drops a key that is not a media session key.
     *
     * @return false when Android's audio service is not available.
     */
    fun press(
        code: Int,
        presses: Int,
    ): Boolean
}

class MediaKeyDispatcherImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : MediaKeyDispatcher {
        override fun press(
            code: Int,
            presses: Int,
        ): Boolean {
            val audioManager = context.getSystemService(AudioManager::class.java) ?: return false
            repeat(presses) {
                val downTime = SystemClock.uptimeMillis()
                audioManager.dispatchMediaKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, code, 0))
                audioManager.dispatchMediaKeyEvent(
                    KeyEvent(downTime, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0),
                )
            }
            return true
        }
    }
