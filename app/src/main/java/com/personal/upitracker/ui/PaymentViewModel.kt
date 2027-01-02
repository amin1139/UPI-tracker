package com.personal.upitracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.personal.upitracker.data.PaymentEntity
import com.personal.upitracker.data.PaymentRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PaymentViewModel(private val repository: PaymentRepository) : ViewModel() {

    val allPayments: StateFlow<List<PaymentEntity>> = repository.allPayments
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    private val _selectedAppFilter = MutableStateFlow(FILTER_ALL)
    val selectedAppFilter: StateFlow<String> = _selectedAppFilter.asStateFlow()

    val filteredPayments: StateFlow<List<PaymentEntity>> = combine(
        allPayments,
        _selectedAppFilter
    ) { payments, filter ->
        when (filter) {
            FILTER_ALL -> payments
            FILTER_SMS -> payments.filter { it.appName.startsWith("SMS", ignoreCase = true) }
            else -> payments.filter { it.appName.contains(filter, ignoreCase = true) }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = emptyList()
    )

    val totalSpent: StateFlow<Double> = repository.getTotalSince(0L)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = 0.0
        )

    fun selectAppFilter(filter: String) {
        _selectedAppFilter.value = filter
    }

    fun addPayment(
        amount: Double,
        note: String,
        tag: String,
        appName: String = "Manual",
        rawText: String = ""
    ) {
        viewModelScope.launch {
            repository.insert(
                PaymentEntity(
                    amount = amount,
                    note = note.trim(),
                    tag = tag,
                    appName = appName,
                    rawText = rawText
                )
            )
        }
    }

    fun deletePayment(payment: PaymentEntity) {
        viewModelScope.launch {
            repository.delete(payment)
        }
    }

    companion object {
        const val FILTER_ALL = "All"
        const val FILTER_SMS = "SMS"
        val APP_FILTERS = listOf("All", "SMS", "GPay", "PhonePe", "Paytm", "Manual")
    }
}

class PaymentViewModelFactory(
    private val repository: PaymentRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(PaymentViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return PaymentViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
