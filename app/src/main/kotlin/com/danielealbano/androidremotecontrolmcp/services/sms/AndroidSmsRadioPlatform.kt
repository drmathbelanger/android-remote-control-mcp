package com.danielealbano.androidremotecontrolmcp.services.sms

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.annotation.RequiresPermission
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject

private const val EXTRA_PART = "part"
private const val DEFAULT_MMS_MAX_SIZE = 300 * 1024

/**
 * [SmsRadioPlatform] over `SmsManager` and the `SMS_RECEIVED` broadcast. Each send gets its own result action, its
 * receiver not exported and its immutable `PendingIntent`s addressed to this app; incoming SMS are received only from a
 * sender holding `BROADCAST_SMS` (the system), so no other app can fake one.
 */
class AndroidSmsRadioPlatform
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : SmsRadioPlatform {
        private fun manager(subscriptionId: Int): SmsManager {
            val default = checkNotNull(context.getSystemService(SmsManager::class.java)) { "No SMS on this device" }
            return default.createForSubscriptionId(subscriptionId)
        }

        override fun divideMessage(
            subscriptionId: Int,
            text: String,
        ): List<String> = manager(subscriptionId).divideMessage(text).orEmpty()

        @RequiresPermission(Manifest.permission.SEND_SMS)
        override fun sendText(
            subscriptionId: Int,
            destination: String,
            parts: List<String>,
            onResult: (partIndex: Int, resultCode: Int) -> Unit,
        ): AutoCloseable {
            val action = "${context.packageName}.SMS_SENT.${UUID.randomUUID()}"
            val handle = register(action) { intent, code -> onResult(intent.getIntExtra(EXTRA_PART, -1), code) }
            var sent = false
            try {
                val intents = ArrayList(parts.indices.map { index -> resultIntent(action, index) })
                manager(subscriptionId).sendMultipartTextMessage(destination, null, ArrayList(parts), intents, null)
                sent = true
            } finally {
                if (!sent) handle.close()
            }
            return handle
        }

        @RequiresPermission(Manifest.permission.SEND_SMS)
        override fun sendMms(
            subscriptionId: Int,
            pdu: ByteArray,
            onResult: (resultCode: Int) -> Unit,
        ): AutoCloseable {
            val name = "${UUID.randomUUID()}.pdu"
            val file = File(MmsPduProvider.directoryOf(context).apply { mkdirs() }, name)
            file.writeBytes(pdu)
            val action = "${context.packageName}.MMS_SENT.$name"
            val receiver = register(action) { _, code -> onResult(code) }
            val handle =
                AutoCloseable {
                    receiver.close()
                    file.delete()
                }
            var sent = false
            try {
                val uri = MmsPduProvider.uriOf(context, name)
                manager(subscriptionId).sendMultimediaMessage(context, uri, null, null, resultIntent(action, 0))
                sent = true
            } finally {
                if (!sent) handle.close()
            }
            return handle
        }

        override fun mmsMaxSize(subscriptionId: Int): Int {
            val config = manager(subscriptionId).carrierConfigValues
            return config.getInt(SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE, DEFAULT_MMS_MAX_SIZE)
        }

        override fun registerIncoming(onMessage: (IncomingSms) -> Unit): AutoCloseable {
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) {
                        incomingOf(intent)?.let(onMessage)
                    }
                }
            context.registerReceiver(
                receiver,
                IntentFilter(Telephony.Sms.Intents.SMS_RECEIVED_ACTION),
                Manifest.permission.BROADCAST_SMS,
                null,
                Context.RECEIVER_EXPORTED,
            )
            return AutoCloseable { context.unregisterReceiver(receiver) }
        }

        private fun register(
            action: String,
            onResult: (intent: Intent, resultCode: Int) -> Unit,
        ): AutoCloseable {
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) {
                        onResult(intent, resultCode)
                    }
                }
            context.registerReceiver(receiver, IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
            return AutoCloseable { context.unregisterReceiver(receiver) }
        }

        // One PendingIntent per part: the request code tells them apart, the extra names the part
        private fun resultIntent(
            action: String,
            index: Int,
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                index,
                Intent(action).setPackage(context.packageName).putExtra(EXTRA_PART, index),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
            )

        private fun incomingOf(intent: Intent): IncomingSms? {
            val messages =
                Telephony.Sms.Intents
                    .getMessagesFromIntent(intent)
                    .orEmpty()
                    .filterNotNull()
            val first = messages.firstOrNull()
            val subscription = intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, -1)
            return first?.let {
                IncomingSms(
                    number = it.displayOriginatingAddress,
                    body = messages.joinToString("") { message -> message.displayMessageBody.orEmpty() },
                    dateMillis = it.timestampMillis,
                    subscriptionId = subscription.takeIf { id -> id >= 0 },
                )
            }
        }
    }
