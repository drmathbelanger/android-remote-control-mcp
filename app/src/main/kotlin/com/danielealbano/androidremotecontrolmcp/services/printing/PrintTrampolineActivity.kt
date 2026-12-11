package com.danielealbano.androidremotecontrolmcp.services.printing

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.print.PrintManager

/**
 * Invisible [Activity] that opens Android's print screen for one file. `PrintManager.print` needs an activity, and
 * Android cancels the job when that activity is destroyed, so this one stays (translucent, with nothing drawn) until
 * the print screen is done with the document, then finishes. Not exported: only the app starts it.
 */
class PrintTrampolineActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.getStringExtra(EXTRA_URI)?.let { Uri.parse(it) }
        val kind = PrintKind.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_KIND) }
        // A recreated activity lost the job of the first one: printing again would open a second print screen
        if (savedInstanceState == null && uri != null && kind != null) startPrint(uri, kind) else finish()
    }

    private fun startPrint(
        uri: Uri,
        kind: PrintKind,
    ) {
        val jobName = intent.getStringExtra(EXTRA_JOB_NAME) ?: DEFAULT_JOB_NAME
        val printManager = getSystemService(PrintManager::class.java)
        if (printManager == null) {
            finish()
        } else {
            printManager.print(jobName, FilePrintDocumentAdapter(this, uri, jobName, kind) { finish() }, null)
        }
    }

    companion object {
        /** The `file://` or `content://` URI to print. */
        const val EXTRA_URI = "uri"

        /** The name of the print job. */
        const val EXTRA_JOB_NAME = "job_name"

        /** The [PrintKind] name. */
        const val EXTRA_KIND = "kind"

        private const val DEFAULT_JOB_NAME = "Document"
    }
}
