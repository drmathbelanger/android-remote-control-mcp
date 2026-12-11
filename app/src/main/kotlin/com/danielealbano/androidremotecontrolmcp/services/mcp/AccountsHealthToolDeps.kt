package com.danielealbano.androidremotecontrolmcp.services.mcp

import com.danielealbano.androidremotecontrolmcp.privacy.PrivacyModeManager
import com.danielealbano.androidremotecontrolmcp.services.accounts.DeviceAccountsReader
import com.danielealbano.androidremotecontrolmcp.services.health.HealthConnectGateway
import com.danielealbano.androidremotecontrolmcp.services.shell.ElevatedCommandRunner
import javax.inject.Inject

/**
 * What the accounts & health tools act through: the accounts Android shows this app, Health Connect, the elevated
 * shell (for the accounts Android hides) and the Privacy Mode config.
 */
class AccountsHealthToolDeps
    @Inject
    constructor(
        val accountsReader: DeviceAccountsReader,
        val healthConnect: HealthConnectGateway,
        val elevated: ElevatedCommandRunner,
        val privacyModeManager: PrivacyModeManager,
    )
