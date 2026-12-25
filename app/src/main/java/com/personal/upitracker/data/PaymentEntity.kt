package com.personal.upitracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "payments")
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val amount: Double,
    val note: String,
    val tag: String,
    val appName: String,
    val rawText: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
