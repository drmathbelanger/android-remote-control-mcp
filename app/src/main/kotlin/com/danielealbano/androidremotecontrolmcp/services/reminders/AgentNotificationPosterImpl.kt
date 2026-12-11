package com.danielealbano.androidremotecontrolmcp.services.reminders

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.service.notification.StatusBarNotification
import androidx.annotation.StringRes
import com.danielealbano.androidremotecontrolmcp.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** The tag of every notification the agent posts, which keeps them apart from the app's own notifications. */
private const val AGENT_NOTIFICATION_TAG = "mcp_agent_notification"
private const val CHANNEL_PREFIX = "agent_notifications_"

/** [AgentNotificationPoster] on [NotificationManager], with one notification category per importance. */
@Singleton
class AgentNotificationPosterImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : AgentNotificationPoster {
        private val manager: NotificationManager
            get() = context.getSystemService(NotificationManager::class.java)

        // The last id picked, so two posts in a row never get the same id while Android has not listed the first yet
        private val lastId = AtomicInteger(0)

        override fun unavailableReason(importance: NotificationImportance): String? {
            ensureChannels()
            val channel = manager.getNotificationChannel(channelIdOf(importance))
            return when {
                !manager.areNotificationsEnabled() -> {
                    "Notifications are off for this app. Allow them in Android Settings, Apps, " +
                        "${context.applicationInfo.loadLabel(context.packageManager)}, Notifications, or run: " +
                        "adb shell pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS"
                }

                channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE -> {
                    "The notification category '${channel.name}' of this app is turned off. Turn it back on in " +
                        "Android Settings, Apps, ${context.applicationInfo.loadLabel(context.packageManager)}, " +
                        "Notifications."
                }

                else -> {
                    null
                }
            }
        }

        override fun post(
            notification: AgentNotification,
            id: Int?,
        ): Int {
            ensureChannels()
            val notificationId = id ?: nextId()
            val builder =
                Notification
                    .Builder(context, channelIdOf(notification.importance))
                    .setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle(notification.title)
                    .setAutoCancel(true)
                    .setShowWhen(true)
            notification.text?.let { text ->
                builder.setContentText(text)
                builder.setStyle(Notification.BigTextStyle().bigText(text))
            }
            notification.openUri?.let { uri -> builder.setContentIntent(openIntentOf(uri, notificationId)) }
            manager.notify(AGENT_NOTIFICATION_TAG, notificationId, builder.build())
            return notificationId
        }

        override fun cancel(id: Int): Boolean {
            val showing = agentNotifications().any { it.id == id }
            if (showing) manager.cancel(AGENT_NOTIFICATION_TAG, id)
            return showing
        }

        override fun list(): List<PostedNotification> =
            agentNotifications()
                .sortedByDescending { it.postTime }
                .map { it.toPosted() }

        private fun agentNotifications(): List<StatusBarNotification> =
            manager.activeNotifications.filter { it.tag == AGENT_NOTIFICATION_TAG }

        private fun nextId(): Int {
            val showing = agentNotifications().maxOfOrNull { it.id } ?: 0
            return lastId.updateAndGet { last -> maxOf(last, showing) % MAX_AGENT_NOTIFICATION_ID + 1 }
        }

        private fun StatusBarNotification.toPosted(): PostedNotification {
            val extras = notification.extras
            return PostedNotification(
                id = id,
                title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
                importance = NotificationImportance.entries.firstOrNull { channelIdOf(it) == notification.channelId },
                postedAtMs = postTime,
            )
        }

        // A tap opens the URI in the app that handles it; Android shows its chooser when several do
        private fun openIntentOf(
            uri: String,
            notificationId: Int,
        ): PendingIntent {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return PendingIntent.getActivity(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        // Registering a category again only renames it, in the current language; idempotent
        private fun ensureChannels() {
            NotificationImportance.entries.forEach { importance ->
                val channel =
                    NotificationChannel(
                        channelIdOf(importance),
                        context.getString(channelNameOf(importance)),
                        androidImportanceOf(importance),
                    )
                channel.description = context.getString(R.string.notification_channel_agent_notifications_description)
                manager.createNotificationChannel(channel)
            }
        }

        private companion object {
            fun channelIdOf(importance: NotificationImportance): String = CHANNEL_PREFIX + importance.wireName

            @StringRes
            fun channelNameOf(importance: NotificationImportance): Int =
                when (importance) {
                    NotificationImportance.LOW -> R.string.notification_channel_agent_notifications_low_name
                    NotificationImportance.DEFAULT -> R.string.notification_channel_agent_notifications_default_name
                    NotificationImportance.HIGH -> R.string.notification_channel_agent_notifications_high_name
                }

            fun androidImportanceOf(importance: NotificationImportance): Int =
                when (importance) {
                    NotificationImportance.LOW -> NotificationManager.IMPORTANCE_LOW
                    NotificationImportance.DEFAULT -> NotificationManager.IMPORTANCE_DEFAULT
                    NotificationImportance.HIGH -> NotificationManager.IMPORTANCE_HIGH
                }
        }
    }
