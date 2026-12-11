package com.danielealbano.androidremotecontrolmcp.services.appadmin

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Process
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** One shortcut of an app, from `LauncherApps`. */
data class AppShortcut(
    val id: String,
    val shortLabel: String?,
    val longLabel: String?,
    val enabled: Boolean,
    val dynamic: Boolean,
    val pinned: Boolean,
    val declared: Boolean,
)

/**
 * Another app's shortcuts through `LauncherApps`. Android lets only the default home app (or an app holding the
 * shortcut host permission) read and start them: [isHost] tells whether this app may.
 */
interface AppShortcuts {
    /** Whether Android lets this app read and start other apps' shortcuts. */
    fun isHost(): Boolean

    /** The dynamic, pinned, declared and cached shortcuts of [packageName]; requires [isHost]. */
    fun list(packageName: String): List<AppShortcut>

    /** Starts the shortcut [shortcutId] of [packageName]; false when Android cannot start it. Requires [isHost]. */
    fun start(
        packageName: String,
        shortcutId: String,
    ): Boolean
}

private const val ALL_SHORTCUTS =
    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or
        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
        LauncherApps.ShortcutQuery.FLAG_MATCH_CACHED

class AppShortcutsImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : AppShortcuts {
        private val launcherApps: LauncherApps get() = context.getSystemService(LauncherApps::class.java)

        override fun isHost(): Boolean = launcherApps.hasShortcutHostPermission()

        override fun list(packageName: String): List<AppShortcut> {
            val query = LauncherApps.ShortcutQuery().setPackage(packageName).setQueryFlags(ALL_SHORTCUTS)
            return launcherApps.getShortcuts(query, Process.myUserHandle()).orEmpty().map { it.toAppShortcut() }
        }

        override fun start(
            packageName: String,
            shortcutId: String,
        ): Boolean =
            try {
                launcherApps.startShortcut(packageName, shortcutId, null, null, Process.myUserHandle())
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: IllegalStateException) {
                false
            }

        private fun ShortcutInfo.toAppShortcut(): AppShortcut =
            AppShortcut(
                id = id,
                shortLabel = shortLabel?.toString(),
                longLabel = longLabel?.toString(),
                enabled = isEnabled,
                dynamic = isDynamic,
                pinned = isPinned,
                declared = isDeclaredInManifest,
            )
    }
