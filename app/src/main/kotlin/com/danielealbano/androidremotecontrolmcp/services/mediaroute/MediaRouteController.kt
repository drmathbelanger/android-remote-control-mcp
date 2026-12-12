package com.danielealbano.androidremotecontrolmcp.services.mediaroute

/**
 * A media output Android offers this app: the phone's speaker, a Bluetooth or wired device, or a remote device
 * (a TV or a speaker) that a route provider on the phone publishes.
 *
 * @property id The route id, which `select_media_route` takes.
 * @property name The name Android shows.
 * @property description The description, or null.
 * @property type The kind of output (Android 14 and later), or null.
 * @property features What it plays: `android.media.route.feature.LIVE_AUDIO`, `LIVE_VIDEO`, `REMOTE_PLAYBACK`...
 * @property connectionState `disconnected`, `connecting` or `connected`.
 * @property systemRoute Whether it is one of the phone's own outputs (speaker, Bluetooth, wired, USB).
 * @property selected Whether the phone's audio plays there now.
 * @property volume The volume, or null when it cannot be read.
 * @property volumeMax The highest volume, or null.
 */
data class MediaRouteInfo(
    val id: String,
    val name: String,
    val description: String?,
    val type: String?,
    val features: List<String>,
    val connectionState: String,
    val systemRoute: Boolean,
    val selected: Boolean,
    val volume: Int?,
    val volumeMax: Int?,
)

/** How a route selection ended. */
enum class RouteSelectionOutcome(
    val jsonValue: String,
) {
    TRANSFERRED("transferred"),
    FAILED("failed"),
    NO_ANSWER("no_answer"),
    NOT_FOUND("not_found"),
}

/**
 * What selecting a route did.
 *
 * @property outcome How it ended.
 * @property routeName The name of the route, when it was found.
 */
data class RouteSelection(
    val outcome: RouteSelectionOutcome,
    val routeName: String?,
)

/**
 * The media outputs of the phone, through the framework's `MediaRouter2` (no Google Play Services). An app can only
 * route its own media: selecting a route moves this app's media session, never another app's playback, and Android
 * may refuse to switch the phone's own outputs without a system permission. The system screens let the user choose.
 */
interface MediaRouteController {
    /** The routes found while scanning for [scanMillis] ms. */
    suspend fun listRoutes(scanMillis: Long): List<MediaRouteInfo>

    /**
     * Asks Android to move this app's media to the route [routeId], looked for during [scanMillis] ms, and waits
     * [timeoutMillis] ms for Android's answer.
     */
    suspend fun selectRoute(
        routeId: String,
        scanMillis: Long,
        timeoutMillis: Long,
    ): RouteSelection

    /** Opens Android's Cast screen; false when the device has none. */
    fun openCastSettings(): Boolean

    /**
     * Opens Android's media output switcher (Android 14 and later), from an activity of the app brought to the
     * foreground, as Android shows it only for an app in the foreground.
     */
    suspend fun openOutputSwitcher(): OutputSwitcherOutcome
}

/** How opening the output switcher ended. */
enum class OutputSwitcherOutcome {
    /** Android showed it. */
    SHOWN,

    /** The app's activity was in the foreground, and Android still did not show it. */
    REFUSED,

    /** The app's activity did not reach the foreground in time (Android blocked starting it from the background). */
    NOT_STARTED,

    /** Android older than 14, which has no output switcher an app can open. */
    UNSUPPORTED,
}
