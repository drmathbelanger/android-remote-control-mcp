package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyToolGate
import com.danielealbano.androidremotecontrolmcp.services.appadmin.ApkStager
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppPackageInfo
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppShortcuts
import com.danielealbano.androidremotecontrolmcp.services.appadmin.PackageDialogs
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import javax.inject.Inject

/**
 * What the app administration tools act through: elevated commands, APK staging, Android's install confirmation,
 * the package reads, other apps' shortcuts, and Privacy Mode for the app names and labels they return.
 */
class AppAdminToolDeps
    @Inject
    constructor(
        val elevated: ElevatedCommandRunner,
        val apkStager: ApkStager,
        val packageDialogs: PackageDialogs,
        val packageInfo: AppPackageInfo,
        val shortcuts: AppShortcuts,
        val privacyToolGate: PrivacyToolGate,
    )
