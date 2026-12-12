package com.danielealbano.androidremotecontrolmcp.services.keys

import android.view.KeyEvent
import java.util.Locale
import javax.inject.Inject

/**
 * One Android key code.
 *
 * @property name its `KEYCODE_*` name, as [KeyEvent.keyCodeToString] gives it.
 * @property code its number.
 * @property mediaSessionKey whether Android delivers it to media sessions ([KeyEvent.isMediaSessionKey]), so it can be
 *   sent with [android.media.AudioManager.dispatchMediaKeyEvent] without elevation.
 */
data class KeyCodeInfo(
    val name: String,
    val code: Int,
    val mediaSessionKey: Boolean,
)

/** The key codes the running Android version knows. */
interface KeyCodeCatalog {
    /** Every key code from 1 to [KeyEvent.getMaxKeyCode] that has a `KEYCODE_*` name, by number. */
    fun all(): List<KeyCodeInfo>

    /** The key named [name] (`KEYCODE_VOLUME_UP` or `VOLUME_UP`, any case), or null when Android does not know it. */
    fun byName(name: String): KeyCodeInfo?

    /** The key numbered [code], or null when Android does not know it. */
    fun byCode(code: Int): KeyCodeInfo?
}

class KeyCodeCatalogImpl
    @Inject
    constructor() : KeyCodeCatalog {
        private val keys: List<KeyCodeInfo> by lazy {
            (1..KeyEvent.getMaxKeyCode()).mapNotNull { code ->
                val name = KeyEvent.keyCodeToString(code)
                if (name.startsWith(PREFIX)) KeyCodeInfo(name, code, KeyEvent.isMediaSessionKey(code)) else null
            }
        }
        private val namesIndex: Map<String, KeyCodeInfo> by lazy { keys.associateBy { it.name } }
        private val codesIndex: Map<Int, KeyCodeInfo> by lazy { keys.associateBy { it.code } }

        override fun all(): List<KeyCodeInfo> = keys

        override fun byName(name: String): KeyCodeInfo? {
            val upper = name.uppercase(Locale.ROOT)
            return namesIndex[if (upper.startsWith(PREFIX)) upper else PREFIX + upper]
        }

        override fun byCode(code: Int): KeyCodeInfo? = codesIndex[code]

        companion object {
            /** The prefix of every key code name. */
            const val PREFIX = "KEYCODE_"
        }
    }
