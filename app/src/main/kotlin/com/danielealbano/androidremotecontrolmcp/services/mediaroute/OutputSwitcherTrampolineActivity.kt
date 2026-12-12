package com.danielealbano.androidremotecontrolmcp.services.mediaroute

import android.app.Activity
import android.media.MediaRouter2
import android.os.Build

/**
 * Invisible [Activity] that shows Android's media output switcher. Android 14 and later show it only for an app in
 * the foreground (`MediaRouter2ServiceImpl`: "showMediaOutputSwitcher only works when called from foreground"), so
 * the tool starts this translucent activity, which asks once it is resumed and its window attached, answers the
 * request of [OutputSwitcherRequests] it was started for, and finishes. The switcher is a system dialog and stays
 * open after it. Not exported: only the app starts it.
 */
class OutputSwitcherTrampolineActivity : Activity() {
    private var asked = false

    override fun onResume() {
        super.onResume()
        if (!asked) {
            asked = true
            window.decorView.post { showAndFinish() }
        }
    }

    private fun showAndFinish() {
        val shown =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                MediaRouter2.getInstance(this).showSystemOutputSwitcher()
        val requestId = intent.getIntExtra(EXTRA_REQUEST_ID, OutputSwitcherRequests.NO_REQUEST)
        OutputSwitcherRequests.complete(requestId, shown)
        finish()
    }

    companion object {
        /** The id of the [OutputSwitcherRequests] request to answer. */
        const val EXTRA_REQUEST_ID = "request_id"
    }
}
