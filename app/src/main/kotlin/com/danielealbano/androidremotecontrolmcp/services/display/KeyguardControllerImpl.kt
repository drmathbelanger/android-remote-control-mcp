package com.danielealbano.androidremotecontrolmcp.services.display

import android.accessibilityservice.AccessibilityService
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import com.danielealbano.androidremotecontrolmcp.services.accessibility.McpAccessibilityService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * [KeyguardController] over the accessibility service (lock) and [DismissKeyguardActivity] (dismiss). Starting the
 * activity from the background is allowed while the app's accessibility service is bound by the system.
 */
class KeyguardControllerImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : KeyguardController {
        override fun lockScreen(): Result<Unit> {
            val service =
                McpAccessibilityService.instance
                    ?: return Result.failure(IllegalStateException("Accessibility service is not available"))
            return if (service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) {
                Result.success(Unit)
            } else {
                Result.failure(RuntimeException("Android refused the lock screen action"))
            }
        }

        override fun requestDismiss(): String? {
            val id = KeyguardDismissRequests.create()
            val intent =
                Intent(context, DismissKeyguardActivity::class.java)
                    .addFlags(TRAMPOLINE_FLAGS)
                    .putExtra(DismissKeyguardActivity.EXTRA_REQUEST_ID, id)
            return try {
                context.startActivity(intent)
                id
            } catch (e: ActivityNotFoundException) {
                Log.e(TAG, "The lock screen trampoline is not declared", e)
                KeyguardDismissRequests.forget(id)
                null
            }
        }

        override suspend fun awaitDismiss(
            requestId: String,
            timeoutMs: Long,
        ): KeyguardDismissOutcome {
            val outcome =
                KeyguardDismissRequests.outcome(requestId)?.let { pending ->
                    withTimeoutOrNull(timeoutMs) { pending.await() } ?: KeyguardDismissOutcome.TIMED_OUT
                } ?: KeyguardDismissOutcome.ERROR
            KeyguardDismissRequests.forget(requestId)
            return outcome
        }

        private companion object {
            const val TAG = "MCP:Keyguard"
            const val TRAMPOLINE_FLAGS =
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        }
    }
