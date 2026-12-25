package com.personal.upitracker.data

import kotlinx.coroutines.flow.Flow

class PaymentRepository(private val paymentDao: PaymentDao) {

    val allPayments: Flow<List<PaymentEntity>> = paymentDao.getAllPayments()

    suspend fun insert(payment: PaymentEntity): Long {
        return paymentDao.insert(payment)
    }

    suspend fun update(payment: PaymentEntity) {
        paymentDao.update(payment)
    }

    suspend fun delete(payment: PaymentEntity) {
        paymentDao.delete(payment)
    }

    fun getPaymentsByApp(appName: String): Flow<List<PaymentEntity>> {
        return paymentDao.getPaymentsByApp(appName)
    }

    fun getTotalSince(startTimeMillis: Long): Flow<Double> {
        return paymentDao.getTotalSince(startTimeMillis)
    }

    fun searchPayments(query: String): Flow<List<PaymentEntity>> {
        return paymentDao.searchPayments(query)
    }
}
