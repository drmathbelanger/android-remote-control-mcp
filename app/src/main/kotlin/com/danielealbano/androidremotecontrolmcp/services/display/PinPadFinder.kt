package com.danielealbano.androidremotecontrolmcp.services.display

/** One node of the screen as [PinPadFinder] reads it. */
interface PadNode {
    /** The view resource id (`com.android.systemui:id/key5`), or null. */
    val viewId: String?

    /** The node text, or null. */
    val text: String?

    /** The node content description, or null. */
    val description: String?

    /** The package the node belongs to, or null. */
    val packageName: String?

    /** The node's children. */
    fun children(): List<PadNode>
}

/**
 * The keys of a lock-screen PIN pad: one node per digit, and the enter key when one was found. [simPrompt] is true when
 * the pad belongs to the SIM PIN or PUK prompt, where the device PIN must never be typed.
 */
data class PinPad(
    val digits: Map<Char, PadNode>,
    val enter: PadNode?,
    val simPrompt: Boolean = false,
)

/**
 * Finds the PIN pad of the lock screen in the accessibility tree. Only System UI nodes count, so nothing else on the
 * screen (a notification, an app) can be mistaken for a key. A pad is found only when all ten digit keys are:
 * - first by view id (`…:id/key0` to `…:id/key9`, as on AOSP and Pixel lock screens),
 * - else by label: a text or content description that is exactly the digit, optionally followed by a space or a comma
 *   and its letters (`2`, `2 ABC`, `2,ABC`, `0 +`); a clock (`9:41`) or a network label (`5G`) is not a key.
 *
 * The enter key is matched by view id (`…:id/key_enter`, `…:id/enter`) or, failing that, by an English label. A pad
 * shown with a SIM PIN or PUK view (`…:id/keyguard_sim…`, `…:id/sim…`, `…:id/puk…`) is marked [PinPad.simPrompt].
 */
object PinPadFinder {
    /** The package of the Android System UI, which draws the lock screen. */
    const val SYSTEM_UI_PACKAGE = "com.android.systemui"

    private const val MAX_NODES = 3_000
    private const val DIGIT_COUNT = 10
    private val DIGIT_ID = Regex(""".*:id/key([0-9])""")
    private val DIGIT_LABEL = Regex("""([0-9])(?:[ ,]+[A-Za-z+]+)?""")
    private val SIM_ID = Regex("""(?i).*:id/(keyguard_sim|sim|puk).*""")
    private val ENTER_IDS = setOf("key_enter", "enter")
    private val ENTER_LABELS = setOf("enter", "ok", "done")

    /** The PIN pad found under [roots], or null when not all ten digit keys are on screen. */
    fun find(roots: List<PadNode>): PinPad? {
        val nodes = collectSystemUiNodes(roots)
        val byId = digitsById(nodes)
        val digits = if (byId.size == DIGIT_COUNT) byId else digitsByLabel(nodes)
        val simPrompt = nodes.any { node -> node.viewId?.let { SIM_ID.matches(it) } == true }
        return if (digits.size == DIGIT_COUNT) PinPad(digits, findEnter(nodes), simPrompt) else null
    }

    private fun collectSystemUiNodes(roots: List<PadNode>): List<PadNode> {
        val result = mutableListOf<PadNode>()
        val stack = ArrayDeque(roots)
        var visited = 0
        while (stack.isNotEmpty() && visited < MAX_NODES) {
            val node = stack.removeLast()
            visited++
            if (node.packageName == SYSTEM_UI_PACKAGE) result += node
            stack.addAll(node.children())
        }
        return result
    }

    private fun digitsById(nodes: List<PadNode>): Map<Char, PadNode> {
        val digits = mutableMapOf<Char, PadNode>()
        for (node in nodes) {
            val match = node.viewId?.let { DIGIT_ID.matchEntire(it) }
            val digit = match?.groupValues?.get(1)?.single()
            if (digit != null && digit !in digits) digits[digit] = node
        }
        return digits
    }

    private fun digitsByLabel(nodes: List<PadNode>): Map<Char, PadNode> {
        val digits = mutableMapOf<Char, PadNode>()
        for (node in nodes) {
            val digit = labelDigit(node.text) ?: labelDigit(node.description)
            if (digit != null && digit !in digits) digits[digit] = node
        }
        return digits
    }

    /** The digit a key label stands for: exactly the digit, or the digit, a space or comma, and its letters. */
    internal fun labelDigit(label: String?): Char? {
        val match = label?.trim()?.let { DIGIT_LABEL.matchEntire(it) }
        return match?.groupValues?.get(1)?.single()
    }

    private fun findEnter(nodes: List<PadNode>): PadNode? =
        nodes.firstOrNull { node -> node.viewId?.substringAfter(":id/", "")?.lowercase() in ENTER_IDS }
            ?: nodes.firstOrNull { node -> isEnterLabel(node.description) || isEnterLabel(node.text) }

    private fun isEnterLabel(label: String?): Boolean = label?.trim()?.lowercase() in ENTER_LABELS
}
