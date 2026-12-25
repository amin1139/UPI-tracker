package com.personal.upitracker.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvExporter {

    private const val HEADER = "ID,Date,Time,Amount,Note,Tag,App Name"

    fun buildCsvContent(payments: List<PaymentEntity>): String {
        val dateFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.US)
        val sortedPayments = payments.sortedByDescending { it.timestamp }

        val sb = StringBuilder()
        sb.append(HEADER).append('\n')

        for (payment in sortedPayments) {
            val date = Date(payment.timestamp)
            val dateStr = dateFormatter.format(date)
            val timeStr = timeFormatter.format(date)
            val amountStr = String.format(Locale.US, "%.2f", payment.amount)

            sb.append(payment.id)
                .append(',')
                .append(dateStr)
                .append(',')
                .append(timeStr)
                .append(',')
                .append(amountStr)
                .append(',')
                .append(escapeCsv(payment.note))
                .append(',')
                .append(escapeCsv(payment.tag))
                .append(',')
                .append(escapeCsv(payment.appName))
                .append('\n')
        }

        return sb.toString()
    }

    fun defaultBackupFileName(): String {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return "upi_tracker_backup_$today.csv"
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') ||
            value.contains('"') ||
            value.contains('\n') ||
            value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
