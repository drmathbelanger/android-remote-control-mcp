package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * [SystemSettingsProvider] on [SettingsPlatform], falling back to the elevated `settings` command through
 * [ElevatedCommandRunner]. The settings API calls run on [ioDispatcher].
 */
class SystemSettingsProviderImpl
    @Inject
    constructor(
        private val platform: SettingsPlatform,
        elevatedCommandRunner: ElevatedCommandRunner,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : SystemSettingsProvider {
        private val elevation = SettingsElevation(elevatedCommandRunner)

        override suspend fun get(
            namespace: SettingsNamespace,
            key: String,
        ): SettingRead =
            try {
                SettingRead(withContext(ioDispatcher) { platform.getString(namespace, key) }, SettingSource.API)
            } catch (e: SecurityException) {
                val problem = "Android refuses to let apps read the ${namespace.key} setting '$key' (${e.message})"
                val command = SettingsShellCommands.get(namespace, key)
                val result = elevation.run(command, "Read the ${namespace.key} setting '$key'", problem)
                val value = SettingsShellCommands.parseGet(elevation.outputOf(result, "get"))
                SettingRead(value, SettingSource.ELEVATED_SHELL)
            }

        override suspend fun list(
            namespace: SettingsNamespace,
            elevated: Boolean,
        ): SettingsListing {
            val query = if (elevated) null else withContext(ioDispatcher) { queryProvider(namespace) }
            val entries = query?.entries
            return if (entries != null) {
                // Android hides some keys from apps in what the provider returns (199 of 250 secure keys measured
                // on Android 17), so a list read this way may always miss some
                SettingsListing(entries.sortedBy { it.key }, SettingSource.API, complete = false)
            } else {
                listElevated(namespace, query?.problem)
            }
        }

        override suspend fun put(
            namespace: SettingsNamespace,
            key: String,
            value: String,
        ): SettingWrite {
            val previous = withContext(ioDispatcher) { readQuietly(namespace, key) }
            val problem = withContext(ioDispatcher) { writeThroughApi(namespace, key, value) }
            if (problem != null) {
                val command = SettingsShellCommands.put(namespace, key, value)
                elevation.outputOf(elevation.run(command, "Write the ${namespace.key} setting '$key'", problem), "put")
            }
            return SettingWrite(previous, if (problem == null) SettingSource.API else SettingSource.ELEVATED_SHELL)
        }

        override suspend fun delete(
            namespace: SettingsNamespace,
            key: String,
        ): SettingDeletion {
            val command = SettingsShellCommands.delete(namespace, key)
            val result = elevation.run(command, "Delete the ${namespace.key} setting '$key'", apiProblem = null)
            val output = elevation.outputOf(result, "delete")
            return SettingDeletion(SettingsShellCommands.parseDeletedRows(output), output.trim())
        }

        private fun queryProvider(namespace: SettingsNamespace): ProviderQuery =
            try {
                val entries = platform.queryAll(namespace)?.takeIf { it.isNotEmpty() }
                val problem = "The settings provider returned no ${namespace.key} settings to this app"
                ProviderQuery(entries, problem.takeIf { entries == null })
            } catch (e: SecurityException) {
                ProviderQuery(null, "Android refuses to list the ${namespace.key} settings to apps (${e.message})")
            }

        private suspend fun listElevated(
            namespace: SettingsNamespace,
            apiProblem: String?,
        ): SettingsListing {
            val command = SettingsShellCommands.list(namespace)
            val result = elevation.run(command, "List the ${namespace.key} settings", apiProblem)
            val entries = SettingsShellCommands.parseList(elevation.outputOf(result, "list")).sortedBy { it.key }
            return SettingsListing(entries, SettingSource.ELEVATED_SHELL, complete = !result.truncated)
        }

        private fun readQuietly(
            namespace: SettingsNamespace,
            key: String,
        ): SettingRead? =
            try {
                SettingRead(platform.getString(namespace, key), SettingSource.API)
            } catch (_: SecurityException) {
                null
            }

        /** Writes through the settings API; null when it worked, otherwise why it did not. */
        private fun writeThroughApi(
            namespace: SettingsNamespace,
            key: String,
            value: String,
        ): String? {
            if (!platform.hasWriteAccess(namespace)) return platform.missingWriteAccess(namespace)
            return try {
                if (platform.putString(namespace, key, value)) null else "Android did not store the value"
            } catch (e: SecurityException) {
                "Android refused the write (${e.message})"
            } catch (e: IllegalArgumentException) {
                "Android refused the write (${e.message})"
            }
        }

        private data class ProviderQuery(
            val entries: List<SettingEntry>?,
            val problem: String?,
        )
    }
