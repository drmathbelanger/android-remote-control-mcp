package com.danielealbano.androidremotecontrolmcp.services.display

import android.view.accessibility.AccessibilityNodeInfo
import com.danielealbano.androidremotecontrolmcp.services.accessibility.AccessibilityServiceProvider
import com.danielealbano.androidremotecontrolmcp.services.accessibility.AccessibilityTreeLock
import com.danielealbano.androidremotecontrolmcp.services.accessibility.ActionExecutor
import javax.inject.Inject

/** What [PinUnlockerImpl] reads and touches on the lock screen, through the accessibility service. */
interface LockScreenPad {
    /** Reads every window on screen, fresh, and finds the lock screen PIN pad in it, or null. */
    fun findPad(): PinPad?

    /**
     * Presses the key [node] with an accessibility click. There is no tap fallback: a tap goes through the gesture
     * code, which logs its coordinates, from which the PIN could be read back.
     */
    suspend fun press(node: PadNode): Boolean

    /** Swipes up from the bottom of the screen, which brings up the credential prompt of most lock screens. */
    suspend fun swipeUp(): Boolean
}

/** A [PadNode] over a real [AccessibilityNodeInfo]. */
internal class AccessibilityPadNode(
    val info: AccessibilityNodeInfo,
) : PadNode {
    override val viewId: String? get() = info.viewIdResourceName
    override val text: String? get() = info.text?.toString()
    override val description: String? get() = info.contentDescription?.toString()
    override val packageName: String? get() = info.packageName?.toString()

    override fun children(): List<PadNode> =
        (0 until info.childCount).mapNotNull { index -> info.getChild(index)?.let { AccessibilityPadNode(it) } }
}

/**
 * [LockScreenPad] over the accessibility service. The whole read, the walk of the tree included, holds
 * [AccessibilityTreeLock] like every other fresh read of the tree.
 */
class AccessibilityLockScreenPad
    @Inject
    constructor(
        private val accessibilityServiceProvider: AccessibilityServiceProvider,
        private val actionExecutor: ActionExecutor,
    ) : LockScreenPad {
        override fun findPad(): PinPad? =
            synchronized(AccessibilityTreeLock.monitor) {
                accessibilityServiceProvider.clearFrameworkNodeCache()
                val windowRoots = accessibilityServiceProvider.getAccessibilityWindows().mapNotNull { it.root }
                val activeRoot = listOfNotNull(accessibilityServiceProvider.getRootNode())
                PinPadFinder.find((windowRoots + activeRoot).map { AccessibilityPadNode(it) })
            }

        override suspend fun press(node: PadNode): Boolean =
            (node as? AccessibilityPadNode)?.info?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

        override suspend fun swipeUp(): Boolean {
            val screen = accessibilityServiceProvider.getScreenInfo()
            val x = screen.width / 2f
            return actionExecutor
                .swipe(x, screen.height * SWIPE_FROM, x, screen.height * SWIPE_TO, SWIPE_DURATION_MS)
                .isSuccess
        }

        private companion object {
            const val SWIPE_FROM = 0.85f
            const val SWIPE_TO = 0.35f
            const val SWIPE_DURATION_MS = 250L
        }
    }
