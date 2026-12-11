package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.sms.AndroidSmsDevicePlatform
import com.danielealbano.androidremotecontrolmcp.services.sms.AndroidSmsProviderPlatform
import com.danielealbano.androidremotecontrolmcp.services.sms.AndroidSmsRadioPlatform
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsDevicePlatform
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsMessaging
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsMessagingImpl
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsProviderPlatform
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsRadioPlatform
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsRepository
import com.danielealbano.androidremotecontrolmcp.services.sms.SmsRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SmsModule {
    @Binds
    @Singleton
    abstract fun bindSmsDevicePlatform(impl: AndroidSmsDevicePlatform): SmsDevicePlatform

    @Binds
    @Singleton
    abstract fun bindSmsProviderPlatform(impl: AndroidSmsProviderPlatform): SmsProviderPlatform

    @Binds
    @Singleton
    abstract fun bindSmsRadioPlatform(impl: AndroidSmsRadioPlatform): SmsRadioPlatform

    @Binds
    @Singleton
    abstract fun bindSmsRepository(impl: SmsRepositoryImpl): SmsRepository

    @Binds
    @Singleton
    abstract fun bindSmsMessaging(impl: SmsMessagingImpl): SmsMessaging
}
