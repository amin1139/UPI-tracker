package com.personal.upitracker.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import java.util.Locale

class SmsPaymentReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val groupedBodies = LinkedHashMap<String, StringBuilder>()
        for (sms in messages) {
            val sender = sms.originatingAddress?.trim().takeUnless { it.isNullOrEmpty() } ?: "Unknown"
            val bodyPart = sms.messageBody ?: continue
            groupedBodies.getOrPut(sender) { StringBuilder() }.append(bodyPart)
        }

        val now = System.currentTimeMillis()
        for ((sender, bodyBuilder) in groupedBodies) {
            val fullBody = bodyBuilder.toString().trim()
            if (fullBody.isBlank()) continue

            val lowerBody = fullBody.lowercase(Locale.ROOT)
            val isTransactional = TRANSACTION_KEYWORDS.any { keyword -> lowerBody.contains(keyword) }
            if (!isTransactional) continue

            val log = CapturedNotificationLog(
                appName = "SMS ($sender)",
                packageName = "BANK_SMS",
                title = sender,
                text = fullBody,
                bigText = "",
                timestamp = now
            )

            NotificationLogStore.addLog(context.applicationContext, log)
            Log.d(TAG, "SMS captured from $sender: $fullBody")
        }
    }

    companion object {
        private const val TAG = "UPITracker"

        private val TRANSACTION_KEYWORDS = listOf(
            "upi",
            "debited",
            "debit",
            "paid",
            "sent",
            "spent",
            "withdrawn",
            "a/c",
            "acct",
            "rs.",
            "rs ",
            "inr",
            "₹"
        )
    }
}
