package com.danielealbano.androidremotecontrolmcp.services.shell

import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException

private const val MAX_PACKAGE_NAME_CHARS = 255
private const val MAX_COMPONENT_CHARS = 512

/**
 * Validates client values and quotes them for a `sh -c` command line, so that no value can inject a command.
 *
 * Every validator returns the value unchanged when it is valid and throws [McpToolException.InvalidParams]
 * naming [param] otherwise. Validated values still go through [quote] before entering a command line.
 */
object ShellArgs {
    private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)*")
    private val CLASS_NAME = Regex("\\.?[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*")

    /** Wraps [value] in single quotes, escaping the quotes it holds; the empty string becomes `''`. */
    fun quote(value: String): String {
        if (ShellScriptBuilder.hasNul(value)) {
            throw McpToolException.InvalidParams("A shell argument cannot hold a NUL character")
        }
        return ShellScriptBuilder.quoteForShell(value)
    }

    /** An Android package name, e.g. `com.example.app`. */
    fun packageName(
        value: String,
        param: String = "package_name",
    ): String {
        if (value.length > MAX_PACKAGE_NAME_CHARS || !PACKAGE_NAME.matches(value)) {
            throw McpToolException.InvalidParams(
                "Parameter '$param' must be an Android package name such as 'com.example.app', got: '$value'",
            )
        }
        return value
    }

    /** A component name, `package/class` or `package/.Class`, e.g. `com.example.app/.MainActivity`. */
    fun component(
        value: String,
        param: String = "component",
    ): String {
        val packagePart = value.substringBefore('/', "")
        val classPart = value.substringAfter('/', "")
        val valid =
            value.length <= MAX_COMPONENT_CHARS &&
                PACKAGE_NAME.matches(packagePart) &&
                CLASS_NAME.matches(classPart)
        if (!valid) {
            throw McpToolException.InvalidParams(
                "Parameter '$param' must be a component such as 'com.example.app/.MainActivity', got: '$value'",
            )
        }
        return value
    }

    /** An integer within [range]. */
    fun boundedInt(
        value: Int,
        range: IntRange,
        param: String,
    ): Int {
        if (value !in range) {
            throw McpToolException.InvalidParams(
                "Parameter '$param' must be between ${range.first} and ${range.last}, got: $value",
            )
        }
        return value
    }

    /** A keyword taken from the closed list [allowed], compared exactly. */
    fun keyword(
        value: String,
        allowed: Set<String>,
        param: String,
    ): String {
        if (value !in allowed) {
            throw McpToolException.InvalidParams(
                "Parameter '$param' must be one of ${allowed.sorted().joinToString()}, got: '$value'",
            )
        }
        return value
    }

    /** A value that fully matches [pattern]; [expected] says what it must look like, e.g. "a MAC address". */
    fun matching(
        value: String,
        pattern: Regex,
        expected: String,
        param: String,
    ): String {
        if (!pattern.matches(value)) {
            throw McpToolException.InvalidParams("Parameter '$param' must be $expected, got: '$value'")
        }
        return value
    }
}
