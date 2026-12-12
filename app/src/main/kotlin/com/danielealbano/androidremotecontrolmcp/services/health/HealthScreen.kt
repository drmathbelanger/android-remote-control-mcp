package com.danielealbano.androidremotecontrolmcp.services.health

/**
 * The Health Connect screens a third-party app may open, in the order `open_health_permissions` tries them. Health
 * Connect's `MANAGE_HEALTH_PERMISSIONS` and `REQUEST_HEALTH_PERMISSIONS` activities require the system permission
 * `GRANT_RUNTIME_PERMISSIONS`, so they are not among them (AOSP, HealthFitness `apk/AndroidManifest.xml`).
 */
enum class HealthScreen(
    val action: String,
    val withPackage: Boolean,
) {
    /** `HealthConnectManager.ACTION_SHOW_HEALTH_PERMISSIONS`: this app's permissions, or the connected apps list. */
    APP_PERMISSIONS("android.health.connect.action.SHOW_HEALTH_PERMISSIONS", withPackage = true),

    /** `HEALTH_HOME_SETTINGS`: Health Connect's home screen, which its trampoline activity opens for any app. */
    HOME("android.health.connect.action.HEALTH_HOME_SETTINGS", withPackage = false),
}

/** What Android did with one screen's intent. */
enum class ScreenStart {
    STARTED,
    NOT_FOUND,
    REFUSED,
}

/**
 * Starts the first of [screens] that [start] reports started, and returns it; null when none answers. When none
 * started and Android refused at least one, throws [HealthConnectFailure.ScreenRefused].
 */
fun openFirstScreen(
    screens: List<HealthScreen>,
    start: (HealthScreen) -> ScreenStart,
): HealthScreen? {
    val outcomes = mutableListOf<ScreenStart>()
    val opened = screens.firstOrNull { screen -> start(screen).also { outcomes += it } == ScreenStart.STARTED }
    if (opened == null && ScreenStart.REFUSED in outcomes) throw HealthConnectFailure.ScreenRefused()
    return opened
}
