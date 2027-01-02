package com.personal.upitracker.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class PaymentNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val isSmsApp = sbn.packageName in SMS_PACKAGES
        val mappedUpiApp = TARGET_PACKAGES[sbn.packageName]
        if (!isSmsApp && mappedUpiApp == null) return

        val notification = sbn.notification ?: return

        val flags = notification.flags
        if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()

        if (title.isBlank() && text.isBlank() && bigText.isBlank()) return

        val appName = if (isSmsApp) {
            "SMS (${title.ifBlank { "Bank" }})"
        } else {
            mappedUpiApp!!
        }
        val body = bigText.ifBlank { text }

        PaymentEventProcessor.processIncomingEvent(
            context = applicationContext,
            appName = appName,
            packageName = sbn.packageName,
            title = title,
            body = body,
            bigText = bigText,
            timestamp = if (sbn.postTime > 0L) sbn.postTime else System.currentTimeMillis()
        )
    }

    companion object {
        private val TARGET_PACKAGES = mapOf(
            "com.google.android.apps.nbu.paisa.user" to "GPay",
            "com.phonepe.app" to "PhonePe",
            "net.one97.paytm" to "Paytm",
            "in.org.npci.upiapp" to "BHIM"
        )

        private val SMS_PACKAGES = setOf(
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.miui.mms",
            "com.samsung.android.messaging"
        )
    }
}
