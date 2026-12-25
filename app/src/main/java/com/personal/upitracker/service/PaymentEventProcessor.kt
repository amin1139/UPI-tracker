package com.personal.upitracker.service

import android.content.Context
import android.provider.Settings
import android.util.Log
import com.personal.upitracker.parser.DuplicatePaymentGuard
import com.personal.upitracker.parser.ParsedPayment
import com.personal.upitracker.parser.PaymentParser

object PaymentEventProcessor {

    private const val TAG = "UPITracker"

    fun processIncomingEvent(
        context: Context,
        appName: String,
        packageName: String,
        title: String,
        body: String,
        bigText: String = "",
        timestamp: Long = System.currentTimeMillis()
    ): ParsedPayment? {
        val appContext = context.applicationContext
        val parseBody = if (bigText.isNotBlank()) bigText else body
        val parsed = PaymentParser.parse(
            appName = appName,
            title = title,
            body = parseBody
        )

        val validPayment: ParsedPayment?
        val parseStatus = when {
            parsed == null -> {
                validPayment = null
                "IGNORED (Not a valid debit)"
            }
            DuplicatePaymentGuard.isDuplicate(appContext, parsed.amount) -> {
                validPayment = null
                "DUPLICATE BLOCKED (₹${parsed.amount})"
            }
            else -> {
                validPayment = parsed
                val baseStatus = "PARSED DEBIT: ₹${parsed.amount}" +
                    if (parsed.recipient.isNotBlank()) " → ${parsed.recipient}" else ""
                if (Settings.canDrawOverlays(appContext)) {
                    PopupOverlayService.start(appContext, parsed)
                    baseStatus
                } else {
                    "$baseStatus (Overlay OFF)"
                }
            }
        }

        val log = CapturedNotificationLog(
            appName = appName,
            packageName = packageName,
            title = title,
            text = body,
            bigText = bigText,
            timestamp = if (timestamp > 0L) timestamp else System.currentTimeMillis(),
            parseStatus = parseStatus
        )

        NotificationLogStore.addLog(appContext, log)
        Log.d(
            TAG,
            "Event [$appName] [$parseStatus] ($packageName) | title=\"$title\" | text=\"$body\" | bigText=\"$bigText\""
        )

        return validPayment
    }
}
