package com.danielealbano.androidremotecontrolmcp.services.sms

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import android.telephony.SubscriptionManager
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import com.danielealbano.androidremotecontrolmcp.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** [SmsDevicePlatform] over the package manager, `Telephony.Sms`, `RoleManager` and `SubscriptionManager`. */
class AndroidSmsDevicePlatform
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : SmsDevicePlatform {
        override val packageName: String get() = context.packageName

        override fun isGranted(permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        override fun defaultSmsPackage(): String? = Telephony.Sms.getDefaultSmsPackage(context)

        override fun smsRoleAvailable(): Boolean =
            context.getSystemService(RoleManager::class.java)?.isRoleAvailable(RoleManager.ROLE_SMS) == true

        @RequiresPermission(Manifest.permission.READ_PHONE_STATE)
        override suspend fun sims(): List<SmsSim> =
            withContext(ioDispatcher) {
                val defaultId = SubscriptionManager.getDefaultSmsSubscriptionId()
                context
                    .getSystemService(SubscriptionManager::class.java)
                    .activeSubscriptionInfoList
                    .orEmpty()
                    .map {
                        SmsSim(
                            subscriptionId = it.subscriptionId,
                            simSlot = it.simSlotIndex,
                            displayName = it.displayName?.toString(),
                            carrierName = it.carrierName?.toString(),
                            defaultForSms = it.subscriptionId == defaultId,
                        )
                    }.sortedWith(compareBy({ it.simSlot }, { it.subscriptionId }))
            }

        override fun defaultSmsSubscriptionId(): Int = SubscriptionManager.getDefaultSmsSubscriptionId()
    }
