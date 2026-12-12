package com.danielealbano.androidremotecontrolmcp.services.sms

private const val LOOSE_MIN_DIGITS = 7
private const val LOOSE_MAX_DIGITS = 10
private const val RECIPIENT_MIN_DIGITS = 3
private const val RECIPIENT_MAX_DIGITS = 15
private val RECIPIENT_FORMAT = Regex("""\+?[0-9][0-9 ().\-]*""")

/** How the SMS tools compare and validate phone numbers, without Android's number utilities. */
internal object SmsNumbers {
    /**
     * Whether [a] and [b] name the same sender. With 7 digits or more on both sides their last digits match, up to 10
     * (so `+1 613 555 0100`, `613-555-0100` and `555-0100` are the same); shorter numbers (short codes) must have the
     * same digits; a sender without digits (an alphanumeric sender ID) is compared as text, ignoring case.
     */
    fun matches(
        a: String,
        b: String,
    ): Boolean {
        val left = a.filter(Char::isDigit)
        val right = b.filter(Char::isDigit)
        val shortest = minOf(left.length, right.length)
        val compared = minOf(shortest, LOOSE_MAX_DIGITS)
        return when {
            left.isEmpty() && right.isEmpty() -> a.trim().equals(b.trim(), ignoreCase = true)
            shortest >= LOOSE_MIN_DIGITS -> left.takeLast(compared) == right.takeLast(compared)
            else -> left == right
        }
    }

    /**
     * [raw] as a number Android can send to (an optional `+` then its digits), or null when it is not one: digits,
     * spaces, dots, dashes and parentheses only, after an optional leading `+`, with 3 to 15 digits.
     */
    fun recipientOf(raw: String): String? {
        val trimmed = raw.trim()
        val digits = trimmed.filter(Char::isDigit)
        val valid = RECIPIENT_FORMAT.matches(trimmed) && digits.length in RECIPIENT_MIN_DIGITS..RECIPIENT_MAX_DIGITS
        val plus = if (trimmed.startsWith("+")) "+" else ""
        return if (valid) plus + digits else null
    }
}
