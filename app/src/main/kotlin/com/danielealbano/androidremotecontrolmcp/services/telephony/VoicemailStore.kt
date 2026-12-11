package com.danielealbano.androidremotecontrolmcp.services.telephony

/** A voicemail as Android's voicemail provider stores it; [transcription] is carrier text, never trusted. */
data class VoicemailRow(
    val voicemailId: Long,
    val number: String?,
    val dateMillis: Long,
    val durationSeconds: Long,
    val read: Boolean,
    val transcription: String?,
    val hasAudio: Boolean,
    val mimeType: String?,
)

/** A SIM's voicemail number and its label, each null when the carrier does not provide it. */
data class VoicemailNumber(
    val number: String?,
    val alphaTag: String?,
)

/**
 * The phone's voicemails (`VoicemailContract`), on the IO dispatcher. Android lets only the default phone app (and
 * carrier apps) read and delete them: for any other app [list], [get], [saveAudio] and [delete] throw
 * [com.danielealbano.androidremotecontrolmcp.mcp.McpToolException.PermissionDenied] saying so. [voicemailNumber] only
 * needs `READ_PHONE_STATE`.
 */
interface VoicemailStore {
    /** The voicemails not marked deleted, newest first, from [offset], at most [limit]. */
    suspend fun list(
        limit: Int,
        offset: Int,
    ): List<VoicemailRow>

    /** The voicemail [voicemailId], or null when there is none. */
    suspend fun get(voicemailId: Long): VoicemailRow?

    /** Copies the audio of [voicemailId] into [path] of the storage location [locationId]; the bytes written. */
    suspend fun saveAudio(
        voicemailId: Long,
        locationId: String,
        path: String,
    ): Long

    /** Deletes [voicemailId]; 1, or 0 when there is none. */
    suspend fun delete(voicemailId: Long): Int

    suspend fun voicemailNumber(subscriptionId: Int): VoicemailNumber
}
