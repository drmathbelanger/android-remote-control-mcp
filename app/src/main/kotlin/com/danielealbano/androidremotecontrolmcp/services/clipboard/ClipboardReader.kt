package com.danielealbano.androidremotecontrolmcp.services.clipboard

import android.content.ClipboardManager
import android.content.Context

/** What came of a clipboard read. */
sealed interface ClipboardRead {
    /** The clipboard's text, null when it is empty or holds no text. */
    data class Text(
        val text: String?,
    ) : ClipboardRead

    /** The clipboard could not be read, for [reason] (a sentence for the client). */
    data class Failed(
        val reason: String,
    ) : ClipboardRead
}

/** Reads the clipboard's text. */
interface ClipboardReader {
    /** Reads the clipboard, starting activities, when needed, from [context] (the accessibility service). */
    suspend fun read(context: Context): ClipboardRead
}

/**
 * The text of the first item of the clipboard, read through [context]. Android answers an app that may not read the
 * clipboard (in the background, from Android 10) exactly as an empty clipboard, so a null text only means empty when
 * [context] is the focused window.
 */
internal fun readClipboardText(context: Context): ClipboardRead {
    val manager =
        context.getSystemService(ClipboardManager::class.java)
            ?: return ClipboardRead.Failed("ClipboardManager not available")
    val clip = manager.primaryClip
    val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.toString() else null
    return ClipboardRead.Text(text)
}
