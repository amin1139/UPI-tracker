package com.personal.upitracker.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PaymentDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(payment: PaymentEntity): Long

    @Update
    suspend fun update(payment: PaymentEntity)

    @Delete
    suspend fun delete(payment: PaymentEntity)

    @Query("SELECT * FROM payments ORDER BY timestamp DESC")
    fun getAllPayments(): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payments WHERE appName = :appName ORDER BY timestamp DESC")
    fun getPaymentsByApp(appName: String): Flow<List<PaymentEntity>>

    @Query("SELECT COALESCE(SUM(amount), 0.0) FROM payments WHERE timestamp >= :startTimeMillis")
    fun getTotalSince(startTimeMillis: Long): Flow<Double>

    @Query("SELECT * FROM payments WHERE note LIKE '%' || :query || '%' OR tag LIKE '%' || :query || '%' ORDER BY timestamp DESC")
    fun searchPayments(query: String): Flow<List<PaymentEntity>>
}
