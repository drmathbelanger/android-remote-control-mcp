package com.danielealbano.androidremotecontrolmcp.services.accounts

import android.accounts.AccountManager
import android.content.Context
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** [DeviceAccountsReader] over `AccountManager`, on the IO dispatcher. */
class AndroidDeviceAccountsReader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : DeviceAccountsReader {
        override suspend fun visibleAccounts(): List<DeviceAccount> =
            withContext(ioDispatcher) {
                AccountManager.get(context).accounts.map { DeviceAccount(it.type, it.name) }
            }
    }
