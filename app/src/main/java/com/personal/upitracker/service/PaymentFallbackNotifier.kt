package com.personal.upitracker.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.personal.upitracker.MainActivity
import com.personal.upitracker.parser.ParsedPayment

object PaymentFallbackNotifier {

    private const val TAG = "UPITracker"
    private const val CHANNEL_ID = "upi_fallback_channel"
    private const val CHANNEL_NAME = "UPI Payment Alerts"

    const val EXTRA_PENDING_AMOUNT = "extra_pending_amount"
    const val EXTRA_PENDING_RECIPIENT = "extra_pending_recipient"
    const val EXTRA_PENDING_APP = "extra_pending_app"
    const val EXTRA_PENDING_RAW = "extra_pending_raw"

    fun showFallbackNotification(context: Context, payment: ParsedPayment) {
        val appContext = context.applicationContext
        ensureChannel(appContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Cannot post fallback notification: POST_NOTIFICATIONS not granted")
            return
        }

        val notificationId = ((System.currentTimeMillis() % 100_000L).toInt()) + 2000

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_PENDING_AMOUNT, payment.amount)
            putExtra(EXTRA_PENDING_RECIPIENT, payment.recipient)
            putExtra(EXTRA_PENDING_APP, payment.appName)
            putExtra(EXTRA_PENDING_RAW, payment.rawText)
        }

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val text = "Tap to record note" +
            if (payment.recipient.isNotBlank()) " (${payment.recipient})" else ""

        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("UPI Payment: ₹${payment.amount}")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(appContext).notify(notificationId, notification)
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException posting fallback notification", e)
        }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Heads-up alerts when a UPI debit popup cannot be shown over other apps"
        }
        manager.createNotificationChannel(channel)
    }
}
