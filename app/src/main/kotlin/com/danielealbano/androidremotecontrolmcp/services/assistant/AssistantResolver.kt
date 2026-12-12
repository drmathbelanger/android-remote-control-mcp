package com.danielealbano.androidremotecontrolmcp.services.assistant

/** Which app an assistant action (`ACTION_ASSIST`, `ACTION_VOICE_COMMAND`) would reach. */
sealed interface AssistantTarget {
    /** Android starts [packageName] on its own: the only app that handles the action, or the user's default for it. */
    data class Direct(
        val packageName: String,
    ) : AssistantTarget

    /**
     * Android would show its app chooser, and [packageName], the phone's default assistant app (`Settings.Secure`
     * `assistant`), handles the action: it is started directly.
     */
    data class DefaultAssistant(
        val packageName: String,
    ) : AssistantTarget

    /** Android would show its app chooser between [candidates] (package names): nothing starts until someone picks. */
    data class Chooser(
        val candidates: List<String>,
    ) : AssistantTarget

    /** No app handles the action. */
    data object Unhandled : AssistantTarget
}

/** Resolves an assistant action before it is sent, so a chooser is never mistaken for a started assistant. */
interface AssistantResolver {
    /** The app the activity action [action] would reach. */
    fun resolve(action: String): AssistantTarget
}
