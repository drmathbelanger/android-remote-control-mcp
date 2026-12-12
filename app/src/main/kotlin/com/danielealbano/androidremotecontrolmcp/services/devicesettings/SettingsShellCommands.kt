package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import com.danielealbano.androidremotecontrolmcp.services.shell.ShellArgs

/**
 * The `settings` command lines the device settings tools run elevated, every client value quoted by [ShellArgs], and
 * the parsing of what the command prints.
 */
internal object SettingsShellCommands {
    /** What `settings get` and `settings list` print for a key that holds no value. */
    private const val UNSET_OUTPUT = "null"
    private val DELETED_ROWS = Regex("""Deleted (\d+) rows?""")

    fun get(
        namespace: SettingsNamespace,
        key: String,
    ): String = "settings get ${namespace.key} ${ShellArgs.quote(key)}"

    fun put(
        namespace: SettingsNamespace,
        key: String,
        value: String,
    ): String = "settings put ${namespace.key} ${ShellArgs.quote(key)} ${ShellArgs.quote(value)}"

    fun delete(
        namespace: SettingsNamespace,
        key: String,
    ): String = "settings delete ${namespace.key} ${ShellArgs.quote(key)}"

    fun list(namespace: SettingsNamespace): String = "settings list ${namespace.key}"

    /** The value `settings get` printed, without its final line break; null for a key that holds no value. */
    fun parseGet(output: String): String? = output.removeSuffix("\n").takeUnless { it == UNSET_OUTPUT }

    /**
     * The `key=value` lines `settings list` printed; a line without `=` continues the value of the line before (a
     * value holding a line break).
     */
    fun parseList(output: String): List<SettingEntry> {
        val entries = mutableListOf<Pair<String, StringBuilder>>()
        output.removeSuffix("\n").lineSequence().forEach { line ->
            val separator = line.indexOf('=')
            val last = entries.lastOrNull()
            if (separator > 0) {
                entries += line.substring(0, separator) to StringBuilder(line.substring(separator + 1))
            } else {
                last?.second?.append('\n')?.append(line)
            }
        }
        return entries.map { (key, value) -> SettingEntry(key, value.toString().takeUnless { it == UNSET_OUTPUT }) }
    }

    /** The row count `settings delete` printed (`Deleted 1 rows`), or null when it printed something else. */
    fun parseDeletedRows(output: String): Int? =
        DELETED_ROWS
            .find(output)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
}
