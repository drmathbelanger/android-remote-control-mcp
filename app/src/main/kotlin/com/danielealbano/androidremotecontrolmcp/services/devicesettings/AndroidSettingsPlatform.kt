package com.danielealbano.androidremotecontrolmcp.services.devicesettings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** [SettingsPlatform] on Android's `Settings.System`, `Settings.Secure` and `Settings.Global`. */
class AndroidSettingsPlatform
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : SettingsPlatform {
        override val packageName: String get() = context.packageName

        override fun getString(
            namespace: SettingsNamespace,
            key: String,
        ): String? {
            val resolver = context.contentResolver
            return when (namespace) {
                SettingsNamespace.SYSTEM -> Settings.System.getString(resolver, key)
                SettingsNamespace.SECURE -> Settings.Secure.getString(resolver, key)
                SettingsNamespace.GLOBAL -> Settings.Global.getString(resolver, key)
            }
        }

        override fun putString(
            namespace: SettingsNamespace,
            key: String,
            value: String,
        ): Boolean {
            val resolver = context.contentResolver
            return when (namespace) {
                SettingsNamespace.SYSTEM -> Settings.System.putString(resolver, key, value)
                SettingsNamespace.SECURE -> Settings.Secure.putString(resolver, key, value)
                SettingsNamespace.GLOBAL -> Settings.Global.putString(resolver, key, value)
            }
        }

        override fun queryAll(namespace: SettingsNamespace): List<SettingEntry>? {
            val projection = arrayOf(Settings.NameValueTable.NAME, Settings.NameValueTable.VALUE)
            return context.contentResolver.query(contentUri(namespace), projection, null, null, null)?.use { cursor ->
                val entries = mutableListOf<SettingEntry>()
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let { key -> entries += SettingEntry(key, cursor.getString(1)) }
                }
                entries
            }
        }

        override fun canWriteSystemSettings(): Boolean = Settings.System.canWrite(context)

        override fun canWriteSecureSettings(): Boolean =
            context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

        private fun contentUri(namespace: SettingsNamespace): Uri =
            when (namespace) {
                SettingsNamespace.SYSTEM -> Settings.System.CONTENT_URI
                SettingsNamespace.SECURE -> Settings.Secure.CONTENT_URI
                SettingsNamespace.GLOBAL -> Settings.Global.CONTENT_URI
            }
    }
