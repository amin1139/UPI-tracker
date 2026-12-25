package com.personal.upitracker.service

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class CapturedNotificationLog(
    val appName: String,
    val packageName: String,
    val title: String,
    val text: String,
    val bigText: String,
    val timestamp: Long,
    val parseStatus: String = ""
)

object NotificationLogStore {

    private const val PREFS_NAME = "upi_notification_logs"
    private const val KEY_LOGS = "logs_json"
    private const val MAX_LOGS = 25

    private val lock = Any()

    fun addLog(context: Context, log: CapturedNotificationLog) {
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existingArray = readArrayLocked(prefs.getString(KEY_LOGS, null))

            val updatedArray = JSONArray()
            updatedArray.put(log.toJson())

            val copyCount = minOf(existingArray.length(), MAX_LOGS - 1)
            for (i in 0 until copyCount) {
                existingArray.optJSONObject(i)?.let { updatedArray.put(it) }
            }

            prefs.edit().putString(KEY_LOGS, updatedArray.toString()).apply()
        }
    }

    fun getLogs(context: Context): List<CapturedNotificationLog> {
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val array = readArrayLocked(prefs.getString(KEY_LOGS, null))
            val result = ArrayList<CapturedNotificationLog>(array.length())

            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                result.add(
                    CapturedNotificationLog(
                        appName = obj.optString("appName", ""),
                        packageName = obj.optString("packageName", ""),
                        title = obj.optString("title", ""),
                        text = obj.optString("text", ""),
                        bigText = obj.optString("bigText", ""),
                        timestamp = obj.optLong("timestamp", 0L),
                        parseStatus = obj.optString("parseStatus", "")
                    )
                )
            }

            return result
        }
    }

    fun clearLogs(context: Context) {
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove(KEY_LOGS).apply()
        }
    }

    private fun readArrayLocked(raw: String?): JSONArray {
        if (raw.isNullOrBlank()) return JSONArray()
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun CapturedNotificationLog.toJson(): JSONObject {
        return JSONObject().apply {
            put("appName", appName)
            put("packageName", packageName)
            put("title", title)
            put("text", text)
            put("bigText", bigText)
            put("timestamp", timestamp)
            put("parseStatus", parseStatus)
        }
    }
}
