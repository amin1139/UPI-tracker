package com.personal.upitracker.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

class PaymentNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val appName = TARGET_PACKAGES[sbn.packageName] ?: return
        val notification = sbn.notification ?: return

        val flags = notification.flags
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()

        if (title.isBlank() && text.isBlank() && bigText.isBlank()) return

        val log = CapturedNotificationLog(
            appName = appName,
            packageName = sbn.packageName,
            title = title,
            text = text,
            bigText = bigText,
            timestamp = if (sbn.postTime > 0L) sbn.postTime else System.currentTimeMillis()
        )

        NotificationLogStore.addLog(applicationContext, log)
        Log.d(
            TAG,
            "Captured [$appName] (${sbn.packageName}) | title=\"$title\" | text=\"$text\" | bigText=\"$bigText\""
        )
    }

    companion object {
        private const val TAG = "UPITracker"

        private val TARGET_PACKAGES = mapOf(
            "com.google.android.apps.nbu.paisa.user" to "GPay",
            "com.phonepe.app" to "PhonePe",
            "net.one97.paytm" to "Paytm",
            "in.org.npci.upiapp" to "BHIM"
        )
    }
}
