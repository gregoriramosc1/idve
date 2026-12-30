package com.example.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.sanitizeHttpsUrl
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlin.math.abs

/**
 * Manages Firebase Messaging (FCM) channels, opt-in/out topics, safe payload
 * sanitization, and display of foreground push messages sent from the Firebase Console.
 */
object PushNotificationManager {
    const val CHANNEL_ANNOUNCEMENTS = "idve_announcements"
    const val CHANNEL_PROMOTIONS = "idve_promotions"

    const val TOPIC_ANNOUNCEMENTS = "anuncios"
    const val TOPIC_PROMOTIONS = "promociones"

    const val EXTRA_OPEN_URL = "push_open_url"

    private const val TAG = "IdvePush"
    private const val PREFS_NAME = "idve_push_prefs"
    private const val KEY_ANNOUNCEMENTS_ENABLED = "topic_announcements_enabled"
    private const val KEY_PROMOTIONS_ENABLED = "topic_promotions_enabled"
    private const val KEY_PERMISSION_PROMPTED = "push_permission_prompted"

    private const val MAX_TITLE_LENGTH = 80
    private const val MAX_BODY_LENGTH = 300
    private const val MAX_CHANNEL_ID_OFFSET = 50_000

    private val ALLOWED_DESTINATIONS = setOf(
        "HOME",
        "DOCUMENTS",
        "PAYMENTS",
        "SHIPMENTS",
        "SETTINGS",
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ANNOUNCEMENTS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ANNOUNCEMENTS,
                    "Avisos y novedades",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Mensajes cortos, alertas y avisos importantes de iDve."
                }
            )
        }
        if (manager.getNotificationChannel(CHANNEL_PROMOTIONS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_PROMOTIONS,
                    "Promociones y alianzas",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Campañas opcionales, novedades comerciales y alianzas."
                }
            )
        }
    }

    fun isAnnouncementsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ANNOUNCEMENTS_ENABLED, true)

    fun isPromotionsEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PROMOTIONS_ENABLED, true)

    fun hasPromptedPermission(context: Context): Boolean =
        prefs(context).getBoolean(KEY_PERMISSION_PROMPTED, false)

    fun markPermissionPrompted(context: Context) {
        prefs(context).edit().putBoolean(KEY_PERMISSION_PROMPTED, true).apply()
    }

    fun setAnnouncementsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ANNOUNCEMENTS_ENABLED, enabled).apply()
        updateTopicSubscription(TOPIC_ANNOUNCEMENTS, enabled)
    }

    fun setPromotionsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PROMOTIONS_ENABLED, enabled).apply()
        updateTopicSubscription(TOPIC_PROMOTIONS, enabled)
    }

    fun syncTopicSubscriptions(context: Context) {
        updateTopicSubscription(TOPIC_ANNOUNCEMENTS, isAnnouncementsEnabled(context))
        updateTopicSubscription(TOPIC_PROMOTIONS, isPromotionsEnabled(context))
    }

    private fun updateTopicSubscription(topic: String, subscribe: Boolean) {
        runCatching {
            val messaging = FirebaseMessaging.getInstance()
            if (subscribe) {
                messaging.subscribeToTopic(topic)
            } else {
                messaging.unsubscribeFromTopic(topic)
            }
        }.onFailure { error ->
            Log.w(TAG, "Topic sync skipped ($topic): ${error.javaClass.simpleName}")
        }
    }

    internal fun sanitizeText(raw: String?, maxLength: Int): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = raw
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]"), "")
            .trim()
        return if (cleaned.length > maxLength) cleaned.take(maxLength).trimEnd() else cleaned
    }

    internal fun sanitizeDestination(raw: String?): String? {
        val candidate = raw?.trim()?.uppercase()?.takeIf { it.isNotBlank() } ?: return null
        return candidate.takeIf { it in ALLOWED_DESTINATIONS }
    }

    internal fun shouldDisplayMessage(context: Context, messageType: String?): Boolean {
        val isPromo = isPromoType(messageType)
        return if (isPromo) isPromotionsEnabled(context) else isAnnouncementsEnabled(context)
    }

    internal fun isPromoType(messageType: String?): Boolean {
        val normalized = messageType?.trim()?.lowercase().orEmpty()
        return normalized == "promo" || normalized == "promocion" || normalized == "promotion" || normalized == "ad"
    }

    internal fun buildContentIntent(
        context: Context,
        notificationId: Int,
        destination: String?,
        rawUrl: String?,
    ): PendingIntent {
        val safeUrl = rawUrl?.let { sanitizeHttpsUrl(it) }.orEmpty()
        val intent = if (safeUrl.isNotBlank()) {
            Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        } else {
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                sanitizeDestination(destination)?.let { dest ->
                    putExtra(ShipmentReminderManager.EXTRA_OPEN_DESTINATION, dest)
                }
            }
        }
        return PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun showPushNotification(
        context: Context,
        title: String?,
        body: String?,
        messageType: String? = null,
        destination: String? = null,
        url: String? = null,
        messageId: String? = null,
    ): Boolean {
        if (!ShipmentReminderManager.hasNotificationPermission(context)) return false
        if (!shouldDisplayMessage(context, messageType)) return false

        val safeTitle = sanitizeText(title, MAX_TITLE_LENGTH).ifBlank { "iDve" }
        val safeBody = sanitizeText(body, MAX_BODY_LENGTH)
        if (safeBody.isBlank()) return false

        ensureChannels(context)
        val isPromo = isPromoType(messageType)
        val channelId = if (isPromo) CHANNEL_PROMOTIONS else CHANNEL_ANNOUNCEMENTS
        val priority = if (isPromo) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH
        val notificationId = MAX_CHANNEL_ID_OFFSET + abs(
            (messageId ?: "$safeTitle:$safeBody:${System.currentTimeMillis() / 60_000L}").hashCode() % 40_000
        )

        val pendingIntent = buildContentIntent(
            context = context,
            notificationId = notificationId,
            destination = destination,
            rawUrl = url,
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_idgital_isotipo)
            .setContentTitle(safeTitle)
            .setContentText(safeBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(safeBody))
            .setPriority(priority)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        }.getOrDefault(false)
    }
}

class IdveMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Re-sync topic subscriptions whenever FCM rotates the device token.
        // Intentionally never log the raw token value.
        PushNotificationManager.syncTopicSubscriptions(applicationContext)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val title = message.notification?.title ?: data["title"]
        val body = message.notification?.body ?: data["body"] ?: data["message"]
        val messageType = data["type"] ?: data["categoria"]
        val destination = data["destination"] ?: data["screen"]
        val url = data["url"] ?: data["link"]

        PushNotificationManager.showPushNotification(
            context = applicationContext,
            title = title,
            body = body,
            messageType = messageType,
            destination = destination,
            url = url,
            messageId = message.messageId,
        )
    }
}
