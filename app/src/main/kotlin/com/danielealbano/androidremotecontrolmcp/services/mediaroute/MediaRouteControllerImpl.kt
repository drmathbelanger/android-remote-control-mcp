package com.danielealbano.androidremotecontrolmcp.services.mediaroute

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaRoute2Info
import android.media.MediaRouter2
import android.media.RouteDiscoveryPreference
import android.os.Build
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executor
import javax.inject.Inject

private const val ROUTE_POLL_MILLIS = 250L

/** How long the trampoline activity has to reach the foreground and ask for the output switcher. */
private const val OUTPUT_SWITCHER_WAIT_MILLIS = 3000L

private val DISCOVERY_FEATURES =
    listOf(
        MediaRoute2Info.FEATURE_LIVE_AUDIO,
        MediaRoute2Info.FEATURE_LIVE_VIDEO,
        MediaRoute2Info.FEATURE_REMOTE_PLAYBACK,
    )

/** Every output that plays audio, video or remote media, scanned actively. */
private fun discovery(): RouteDiscoveryPreference = RouteDiscoveryPreference.Builder(DISCOVERY_FEATURES, true).build()

/** The names of the route types of Android 14 (`MediaRoute2Info.getType`). */
private val ROUTE_TYPE_NAMES =
    mapOf(
        MediaRoute2Info.TYPE_UNKNOWN to "unknown",
        MediaRoute2Info.TYPE_BUILTIN_SPEAKER to "builtin_speaker",
        MediaRoute2Info.TYPE_WIRED_HEADSET to "wired_headset",
        MediaRoute2Info.TYPE_WIRED_HEADPHONES to "wired_headphones",
        MediaRoute2Info.TYPE_BLUETOOTH_A2DP to "bluetooth_a2dp",
        MediaRoute2Info.TYPE_HDMI to "hdmi",
        MediaRoute2Info.TYPE_USB_DEVICE to "usb_device",
        MediaRoute2Info.TYPE_USB_ACCESSORY to "usb_accessory",
        MediaRoute2Info.TYPE_DOCK to "dock",
        MediaRoute2Info.TYPE_USB_HEADSET to "usb_headset",
        MediaRoute2Info.TYPE_HEARING_AID to "hearing_aid",
        MediaRoute2Info.TYPE_BLE_HEADSET to "ble_headset",
        MediaRoute2Info.TYPE_REMOTE_TV to "remote_tv",
        MediaRoute2Info.TYPE_REMOTE_SPEAKER to "remote_speaker",
        MediaRoute2Info.TYPE_GROUP to "group",
    )

private val CONNECTION_STATE_NAMES =
    mapOf(
        MediaRoute2Info.CONNECTION_STATE_DISCONNECTED to "disconnected",
        MediaRoute2Info.CONNECTION_STATE_CONNECTING to "connecting",
        MediaRoute2Info.CONNECTION_STATE_CONNECTED to "connected",
    )

private fun MediaRoute2Info.toInfo(selectedIds: Set<String>): MediaRouteInfo =
    MediaRouteInfo(
        id = id,
        name = name.toString(),
        description = description?.toString(),
        type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ROUTE_TYPE_NAMES[type] ?: "type_$type"
            } else {
                null
            },
        features = features,
        connectionState = CONNECTION_STATE_NAMES[connectionState] ?: "unknown",
        systemRoute = isSystemRoute,
        selected = id in selectedIds,
        volume = volume.takeIf { volumeHandling != MediaRoute2Info.PLAYBACK_VOLUME_FIXED },
        volumeMax = volumeMax.takeIf { volumeHandling != MediaRoute2Info.PLAYBACK_VOLUME_FIXED },
    )

/** A route callback with nothing to do: registering one is what makes [MediaRouter2] discover routes. */
private class DiscoveryCallback : MediaRouter2.RouteCallback()

/** [MediaRouteController] over the framework's [MediaRouter2]. */
class MediaRouteControllerImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : MediaRouteController {
        private val executor: Executor
            get() = context.mainExecutor

        override suspend fun listRoutes(scanMillis: Long): List<MediaRouteInfo> {
            val router = MediaRouter2.getInstance(context)
            val callback = DiscoveryCallback()
            router.registerRouteCallback(executor, callback, discovery())
            return try {
                delay(scanMillis)
                val selectedRoutes = router.systemController.selectedRoutes
                val selectedIds = selectedRoutes.map { it.id }.toSet()
                router.routes.map { it.toInfo(selectedIds) }
            } finally {
                router.unregisterRouteCallback(callback)
            }
        }

        override suspend fun selectRoute(
            routeId: String,
            scanMillis: Long,
            timeoutMillis: Long,
        ): RouteSelection {
            val router = MediaRouter2.getInstance(context)
            val outcome = CompletableDeferred<RouteSelectionOutcome>()
            val routeCallback = DiscoveryCallback()
            val transferCallback =
                object : MediaRouter2.TransferCallback() {
                    override fun onTransfer(
                        oldController: MediaRouter2.RoutingController,
                        newController: MediaRouter2.RoutingController,
                    ) {
                        outcome.complete(RouteSelectionOutcome.TRANSFERRED)
                    }

                    override fun onTransferFailure(requestedRoute: MediaRoute2Info) {
                        outcome.complete(RouteSelectionOutcome.FAILED)
                    }
                }
            router.registerRouteCallback(executor, routeCallback, discovery())
            router.registerTransferCallback(executor, transferCallback)
            return try {
                val route = awaitRoute(router, routeId, scanMillis)
                if (route == null) {
                    RouteSelection(RouteSelectionOutcome.NOT_FOUND, null)
                } else {
                    router.transferTo(route)
                    val ended = withTimeoutOrNull(timeoutMillis) { outcome.await() }
                    RouteSelection(ended ?: RouteSelectionOutcome.NO_ANSWER, route.name.toString())
                }
            } finally {
                router.unregisterTransferCallback(transferCallback)
                router.unregisterRouteCallback(routeCallback)
            }
        }

        override fun openCastSettings(): Boolean {
            val intent = Intent(Settings.ACTION_CAST_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try {
                context.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }

        override suspend fun openOutputSwitcher(): OutputSwitcherOutcome {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return OutputSwitcherOutcome.UNSUPPORTED
            val request = OutputSwitcherRequests.register()
            val intent =
                Intent(context, OutputSwitcherTrampolineActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(OutputSwitcherTrampolineActivity.EXTRA_REQUEST_ID, request.id)
            return try {
                context.startActivity(intent)
                outputSwitcherOutcome(withTimeoutOrNull(OUTPUT_SWITCHER_WAIT_MILLIS) { request.shown.await() })
            } catch (_: ActivityNotFoundException) {
                OutputSwitcherOutcome.NOT_STARTED
            } finally {
                OutputSwitcherRequests.remove(request.id)
            }
        }

        private suspend fun awaitRoute(
            router: MediaRouter2,
            routeId: String,
            scanMillis: Long,
        ): MediaRoute2Info? {
            val found =
                withTimeoutOrNull(scanMillis) {
                    var route = router.routes.firstOrNull { it.id == routeId }
                    while (route == null) {
                        delay(ROUTE_POLL_MILLIS)
                        route = router.routes.firstOrNull { it.id == routeId }
                    }
                    route
                }
            return found ?: router.routes.firstOrNull { it.id == routeId }
        }
    }
