package com.danielealbano.androidremotecontrolmcp.services.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.danielealbano.androidremotecontrolmcp.utils.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * [AssistantResolver] on [PackageManager]: the apps that handle the action (`MATCH_DEFAULT_ONLY`) and the activity
 * Android would start. When that activity belongs to none of them, it is Android's app chooser.
 */
class AssistantResolverImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : AssistantResolver {
        override fun resolve(action: String): AssistantTarget {
            val packageManager = context.packageManager
            val intent = Intent(action)
            val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            val candidates =
                packageManager.queryIntentActivities(intent, flags).map { it.activityInfo.packageName }.distinct()
            val resolved = packageManager.resolveActivity(intent, flags)?.activityInfo?.packageName
            val defaultApp = defaultAssistantPackage()?.takeIf { it in candidates }
            return when {
                candidates.isEmpty() -> AssistantTarget.Unhandled
                resolved != null && resolved in candidates -> AssistantTarget.Direct(resolved)
                defaultApp != null -> AssistantTarget.DefaultAssistant(defaultApp)
                else -> AssistantTarget.Chooser(candidates)
            }
        }

        /** The package of the phone's default assistant (`Settings.Secure` `assistant`, a component), if readable. */
        private fun defaultAssistantPackage(): String? =
            runCatching { Settings.Secure.getString(context.contentResolver, SETTING_ASSISTANT) }
                .onFailure { Logger.w(TAG, "The default assistant setting could not be read", it) }
                .getOrNull()
                ?.substringBefore('/')
                ?.takeIf { it.isNotBlank() }

        companion object {
            private const val TAG = "MCP:Assistant"

            /** `Settings.Secure.ASSISTANT` (hidden, readable by apps): the default assistant's component. */
            const val SETTING_ASSISTANT = "assistant"
        }
    }
