package com.danielealbano.androidremotecontrolmcp.di

import com.danielealbano.androidremotecontrolmcp.services.appadmin.ApkStager
import com.danielealbano.androidremotecontrolmcp.services.appadmin.ApkStagerImpl
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppPackageInfo
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppPackageInfoImpl
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppShortcuts
import com.danielealbano.androidremotecontrolmcp.services.appadmin.AppShortcutsImpl
import com.danielealbano.androidremotecontrolmcp.services.appadmin.PackageDialogs
import com.danielealbano.androidremotecontrolmcp.services.appadmin.PackageDialogsImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** The services behind the app administration tools. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AppAdminModule {
    @Binds
    @Singleton
    abstract fun bindApkStager(impl: ApkStagerImpl): ApkStager

    @Binds
    @Singleton
    abstract fun bindPackageDialogs(impl: PackageDialogsImpl): PackageDialogs

    @Binds
    @Singleton
    abstract fun bindAppPackageInfo(impl: AppPackageInfoImpl): AppPackageInfo

    @Binds
    @Singleton
    abstract fun bindAppShortcuts(impl: AppShortcutsImpl): AppShortcuts
}
