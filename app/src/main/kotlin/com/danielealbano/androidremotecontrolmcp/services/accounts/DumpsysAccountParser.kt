package com.danielealbano.androidremotecontrolmcp.services.accounts

/** An account read from `dumpsys account`, with the Android user it belongs to when the dump names one. */
data class ElevatedAccount(
    val userId: Int?,
    val type: String,
    val name: String,
)

/**
 * Reads the account list out of `dumpsys account`, where each Android user starts with a `User UserInfo{<id>:...}`
 * line and each of its accounts is an `Account {name=<name>, type=<type>}` line. Every other line is ignored, and an
 * account listed twice for the same user is kept once.
 */
object DumpsysAccountParser {
    private val USER_LINE = Regex("""^\s*User UserInfo\{(\d+):.*$""")

    // Greedy name: a name holding ", type=" still ends at the last one, before the type
    private val ACCOUNT_LINE = Regex("""^\s*Account \{name=(.*), type=([^,\{\}]+)\}\s*$""")

    fun parse(output: String): List<ElevatedAccount> {
        var userId: Int? = null
        val accounts = LinkedHashSet<ElevatedAccount>()
        output.lineSequence().forEach { line ->
            val user = USER_LINE.matchEntire(line)
            if (user != null) {
                userId = user.groupValues[1].toIntOrNull()
            } else {
                ACCOUNT_LINE.matchEntire(line)?.let { match ->
                    accounts += ElevatedAccount(userId, match.groupValues[2], match.groupValues[1])
                }
            }
        }
        return accounts.toList()
    }
}
