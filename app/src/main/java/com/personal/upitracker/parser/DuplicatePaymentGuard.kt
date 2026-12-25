package com.personal.upitracker.parser

import android.content.Context

object DuplicatePaymentGuard {

    private const val PREFS_NAME = "upi_dedup_prefs"
    private const val KEY_LAST_AMOUNT = "last_amount"
    private const val KEY_LAST_TIMESTAMP = "last_timestamp"

    private val lock = Any()

    fun isDuplicate(
        context: Context,
        amount: Double,
        windowSeconds: Long = 120L
    ): Boolean {
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastAmount = prefs.getString(KEY_LAST_AMOUNT, null)?.toDoubleOrNull()
            val lastTimestamp = prefs.getLong(KEY_LAST_TIMESTAMP, 0L)

            val withinWindow = lastTimestamp > 0L && (now - lastTimestamp) in 0L..(windowSeconds * 1000L)
            if (lastAmount != null && lastAmount == amount && withinWindow) {
                return true
            }

            prefs.edit()
                .putString(KEY_LAST_AMOUNT, amount.toString())
                .putLong(KEY_LAST_TIMESTAMP, now)
                .apply()

            return false
        }
    }

    fun reset(context: Context) {
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .remove(KEY_LAST_AMOUNT)
                .remove(KEY_LAST_TIMESTAMP)
                .apply()
        }
    }
}
