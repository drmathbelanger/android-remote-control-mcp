package com.danielealbano.androidremotecontrolmcp.services.printing

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.danielealbano.androidremotecontrolmcp.mcp.McpToolException
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** [PrintLauncher] that starts [PrintTrampolineActivity], which holds the print job while Android shows it. */
class PrintLauncherImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : PrintLauncher {
        override fun isPrintingSupported(): Boolean {
            val packageManager = context.packageManager
            return packageManager.hasSystemFeature(PackageManager.FEATURE_PRINTING)
        }

        override fun launch(request: PrintRequest) {
            val intent =
                Intent(context, PrintTrampolineActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(PrintTrampolineActivity.EXTRA_URI, request.uri)
                    .putExtra(PrintTrampolineActivity.EXTRA_JOB_NAME, request.jobName)
                    .putExtra(PrintTrampolineActivity.EXTRA_KIND, request.kind.name)
            try {
                context.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                throw McpToolException.ActionFailed("The print screen of the app is missing: ${e.message}", e)
            } catch (e: SecurityException) {
                throw McpToolException.ActionFailed("Android refused to open the print screen: ${e.message}", e)
            }
        }
    }
