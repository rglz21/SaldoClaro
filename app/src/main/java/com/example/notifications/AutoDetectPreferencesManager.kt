package com.example.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.DetectedNotificationSource
import com.example.util.FinanceFormatters

data class AutoDetectPreferences(
    val enabled: Boolean = true,
    val detectWhatsApp: Boolean = true,
    val detectSms: Boolean = true,
    val detectEmail: Boolean = true,
    val notifyOnPending: Boolean = true,
) {
    fun isSourceEnabled(source: DetectedNotificationSource): Boolean {
        if (!enabled) return false
        return when (source) {
            DetectedNotificationSource.WHATSAPP -> detectWhatsApp
            DetectedNotificationSource.SMS -> detectSms
            DetectedNotificationSource.EMAIL -> detectEmail
            DetectedNotificationSource.GOOGLE_WALLET,
            DetectedNotificationSource.BANK_APP -> false
        }
    }
}

object AutoDetectPreferencesManager {
    const val CHANNEL_PENDING_ID = "finanr_pending_transactions"
    const val EXTRA_OPEN_PENDING = "extra_open_pending_transactions"
    const val NOTIFICATION_ACCENT_RED = 0xFFE53935.toInt()
    private const val PENDING_NOTIFICATION_ID = 88421

    private const val PREFS_NAME = "finanr_autodetect_prefs"
    private const val KEY_ENABLED = "autodetect_enabled"
    private const val KEY_WHATSAPP = "autodetect_whatsapp"
    private const val KEY_SMS = "autodetect_sms"
    private const val KEY_EMAIL = "autodetect_email"
    private const val KEY_NOTIFY_PENDING = "autodetect_notify_pending"

    fun getPreferences(context: Context): AutoDetectPreferences {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AutoDetectPreferences(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            detectWhatsApp = prefs.getBoolean(KEY_WHATSAPP, true),
            detectSms = prefs.getBoolean(KEY_SMS, true),
            detectEmail = prefs.getBoolean(KEY_EMAIL, true),
            notifyOnPending = prefs.getBoolean(KEY_NOTIFY_PENDING, true),
        )
    }

    fun savePreferences(context: Context, updated: AutoDetectPreferences) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, updated.enabled)
            .putBoolean(KEY_WHATSAPP, updated.detectWhatsApp)
            .putBoolean(KEY_SMS, updated.detectSms)
            .putBoolean(KEY_EMAIL, updated.detectEmail)
            .putBoolean(KEY_NOTIFY_PENDING, updated.notifyOnPending)
            .apply()
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val enabledListeners = runCatching {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        if (enabledListeners.isBlank()) return false

        val component = ComponentName(context, BankNotificationListenerService::class.java)
        val fullName = component.flattenToString()
        val shortName = component.flattenToShortString()
        return enabledListeners.split(":").any { entry ->
            entry.equals(fullName, ignoreCase = true) || entry.equals(shortName, ignoreCase = true)
        }
    }

    fun openNotificationListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun ensurePendingChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_PENDING_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_PENDING_ID,
                    "Movimientos detectados por confirmar",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Avisa cuando se detectan compras o cobros desde WhatsApp, SMS o correo pendientes de confirmar."
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun notifyPendingDetected(
        context: Context,
        pendingCount: Int,
        latestMerchant: String,
        latestAmount: Double,
    ) {
        val prefs = getPreferences(context)
        if (!prefs.notifyOnPending || pendingCount <= 0) return
        if (!PaymentNotificationManager.hasNotificationPermission(context)) return

        ensurePendingChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_PENDING, true)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            PENDING_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (pendingCount == 1) {
            "1 movimiento por confirmar"
        } else {
            "$pendingCount movimientos por confirmar"
        }
        val body = "$latestMerchant · ${FinanceFormatters.currency(latestAmount)}. Toca para revisar y confirmar."

        val notification = NotificationCompat.Builder(context, CHANNEL_PENDING_ID)
            .setSmallIcon(R.drawable.ic_notification_r)
            .setColor(NOTIFICATION_ACCENT_RED)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(contentIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(PENDING_NOTIFICATION_ID, notification)
        }
    }

    fun cancelPendingNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(PENDING_NOTIFICATION_ID)
        }
    }
}
