package com.danielealbano.androidremotecontrolmcp.services.sms

import android.Manifest
import android.net.Uri
import javax.inject.Inject
import javax.inject.Singleton

/** The permissions `get_sms_app_status` reports, by short name. */
internal val SMS_STATUS_PERMISSIONS = listOf("READ_SMS", "SEND_SMS", "RECEIVE_SMS", "READ_PHONE_STATE", "READ_CONTACTS")

/**
 * The SMS and MMS stored on the phone, as the SMS tools read them. Every call returns a [Result] whose failure is an
 * [SmsError]; reads need `READ_SMS`, and the changes ([markRead], [delete]) need this app to be the default SMS app,
 * which Android requires of any app that writes to the provider.
 */
interface SmsRepository {
    suspend fun threads(
        limit: Int,
        offset: Int,
    ): Result<SmsThreadPage>

    suspend fun searchSms(
        filter: SmsFilter,
        limit: Int,
        offset: Int,
    ): Result<SmsPage>

    suspend fun sms(id: Long): Result<SmsMessage>

    suspend fun searchMms(
        filter: MmsFilter,
        limit: Int,
        offset: Int,
    ): Result<MmsPage>

    suspend fun mms(id: Long): Result<MmsMessage>

    /** Copies the MMS part [partId] to [target]; returns the bytes copied. */
    suspend fun copyPart(
        partId: Long,
        target: Uri,
    ): Result<Long>

    suspend fun markRead(smsId: Long): Result<Unit>

    suspend fun delete(
        table: SmsTable,
        id: Long,
    ): Result<Unit>

    suspend fun status(): Result<SmsAppStatus>
}

/** [SmsRepository] over the provider: the permission and default-app checks, then [SmsReader] and [MmsReader]. */
@Singleton
class SmsRepositoryImpl
    @Inject
    constructor(
        private val device: SmsDevicePlatform,
        private val provider: SmsProviderPlatform,
    ) : SmsRepository {
        private val smsReader = SmsReader(provider)
        private val mmsReader = MmsReader(provider, smsReader)

        override suspend fun threads(
            limit: Int,
            offset: Int,
        ): Result<SmsThreadPage> = read { smsReader.threads(limit, offset) }

        override suspend fun searchSms(
            filter: SmsFilter,
            limit: Int,
            offset: Int,
        ): Result<SmsPage> = read { smsReader.search(filter, limit, offset) }

        override suspend fun sms(id: Long): Result<SmsMessage> = read { smsReader.message(id) ?: notFound() }

        override suspend fun searchMms(
            filter: MmsFilter,
            limit: Int,
            offset: Int,
        ): Result<MmsPage> = read { mmsReader.search(filter, limit, offset) }

        override suspend fun mms(id: Long): Result<MmsMessage> = read { mmsReader.message(id) ?: notFound() }

        override suspend fun copyPart(
            partId: Long,
            target: Uri,
        ): Result<Long> = read { provider.copyPart(partId, target) }

        override suspend fun markRead(smsId: Long): Result<Unit> =
            write(device) {
                provider.markRead(SmsTable.SMS, smsId)
            }

        override suspend fun delete(
            table: SmsTable,
            id: Long,
        ): Result<Unit> = write(device) { provider.delete(table, id) }

        override suspend fun status(): Result<SmsAppStatus> =
            smsRead {
                val default = device.defaultSmsPackage()
                SmsAppStatus(
                    defaultSmsPackage = default,
                    isDefault = default == device.packageName,
                    roleAvailable = device.smsRoleAvailable(),
                    permissions = SMS_STATUS_PERMISSIONS.associateWith { device.isGranted(fullName(it)) },
                    sims = if (device.isGranted(Manifest.permission.READ_PHONE_STATE)) device.sims() else null,
                )
            }

        private suspend fun <T> read(block: suspend () -> T): Result<T> =
            smsRead {
                requireGranted(device, "READ_SMS")
                block()
            }
    }

// Android drops the writes of any other app without an error, so the default-app check comes first
private suspend fun write(
    device: SmsDevicePlatform,
    block: suspend () -> Int,
): Result<Unit> =
    smsAction {
        val default = device.defaultSmsPackage()
        if (default != device.packageName) smsFailure(SmsError.NotDefaultSmsApp(default))
        if (block() == 0) notFound()
    }

private fun notFound(): Nothing = smsFailure(SmsError.NotFound())

/** The full name of the Android permission [shortName]. */
internal fun fullName(shortName: String): String = "android.permission.$shortName"

/** Fails with [SmsError.PermissionDenied] when the permission [shortName] is not granted. */
internal fun requireGranted(
    device: SmsDevicePlatform,
    shortName: String,
) {
    if (!device.isGranted(fullName(shortName))) smsFailure(SmsError.PermissionDenied(shortName, device.packageName))
}
