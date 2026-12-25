package com.personal.upitracker

import com.personal.upitracker.data.CsvExporter
import com.personal.upitracker.data.PaymentEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvExporterTest {

    @Test
    fun buildsCsvWithHeaderEscapingAndLatestFirstOrder() {
        val older = PaymentEntity(
            id = 1,
            amount = 10.0,
            note = "Chai, samosa \"hot\"",
            tag = "Food",
            appName = "SMS (JX-INDBNK-S)",
            timestamp = 1_700_000_000_000L
        )
        val newer = PaymentEntity(
            id = 2,
            amount = 250.5,
            note = "Dinner\nwith friends",
            tag = "Friends",
            appName = "GPay",
            timestamp = 1_700_000_100_000L
        )

        val csv = CsvExporter.buildCsvContent(listOf(older, newer))
        val lines = csv.trimEnd('\n')

        assertTrue(lines.startsWith("ID,Date,Time,Amount,Note,Tag,App Name\n"))
        assertTrue(csv.contains("250.50,\"Dinner\nwith friends\",Friends,GPay"))
        assertTrue(csv.contains("10.00,\"Chai, samosa \"\"hot\"\"\",Food,SMS (JX-INDBNK-S)"))
        assertTrue(csv.indexOf("250.50") < csv.indexOf("10.00"))
    }

    @Test
    fun defaultBackupFileNameMatchesExpectedPattern() {
        val name = CsvExporter.defaultBackupFileName()
        assertTrue(name.matches(Regex("upi_tracker_backup_\\d{4}-\\d{2}-\\d{2}\\.csv")))
        assertEquals(true, name.endsWith(".csv"))
    }
}
