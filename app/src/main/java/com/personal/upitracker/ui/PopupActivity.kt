package com.personal.upitracker.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.personal.upitracker.data.AppDatabase
import com.personal.upitracker.data.PaymentEntity
import com.personal.upitracker.parser.ParsedPayment
import com.personal.upitracker.ui.theme.UPITrackerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val POPUP_TAGS = listOf("Food", "Travel", "Bills", "Friends", "Shopping", "Other")

class PopupActivity : ComponentActivity() {

    private var currentPayment by mutableStateOf<ParsedPayment?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val payment = extractPayment(intent)
        if (payment == null) {
            finish()
            return
        }
        currentPayment = payment

        setContent {
            UPITrackerTheme {
                val activePayment = currentPayment
                if (activePayment != null) {
                    PaymentPopupOverlay(
                        payment = activePayment,
                        onSkip = { finish() },
                        onSave = { amount, note, tag ->
                            savePaymentAndFinish(
                                amount = amount,
                                note = note,
                                tag = tag,
                                appName = activePayment.appName,
                                rawText = activePayment.rawText
                            )
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractPayment(intent)?.let { payment ->
            currentPayment = payment
        }
    }

    private fun extractPayment(intent: Intent?): ParsedPayment? {
        if (intent == null) return null
        val amount = intent.getDoubleExtra(EXTRA_AMOUNT, 0.0)
        if (amount <= 0.0) return null

        return ParsedPayment(
            amount = amount,
            recipient = intent.getStringExtra(EXTRA_RECIPIENT).orEmpty(),
            appName = intent.getStringExtra(EXTRA_APP_NAME).orEmpty().ifBlank { "UPI" },
            rawText = intent.getStringExtra(EXTRA_RAW_TEXT).orEmpty()
        )
    }

    private fun savePaymentAndFinish(
        amount: Double,
        note: String,
        tag: String,
        appName: String,
        rawText: String
    ) {
        lifecycleScope.launch(Dispatchers.IO) {
            AppDatabase.getDatabase(applicationContext)
                .paymentDao()
                .insert(
                    PaymentEntity(
                        amount = amount,
                        note = note.trim(),
                        tag = tag,
                        appName = appName,
                        rawText = rawText,
                        timestamp = System.currentTimeMillis()
                    )
                )

            withContext(Dispatchers.Main) {
                Toast.makeText(applicationContext, "Payment saved!", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    companion object {
        private const val TAG = "UPITracker"

        const val EXTRA_AMOUNT = "extra_popup_amount"
        const val EXTRA_RECIPIENT = "extra_popup_recipient"
        const val EXTRA_APP_NAME = "extra_popup_app_name"
        const val EXTRA_RAW_TEXT = "extra_popup_raw_text"

        fun launch(context: Context, payment: ParsedPayment): Boolean {
            if (!Settings.canDrawOverlays(context)) {
                Log.w(TAG, "Cannot launch PopupActivity: overlay permission not granted")
                return false
            }

            val intent = Intent(context, PopupActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
                putExtra(EXTRA_AMOUNT, payment.amount)
                putExtra(EXTRA_RECIPIENT, payment.recipient)
                putExtra(EXTRA_APP_NAME, payment.appName)
                putExtra(EXTRA_RAW_TEXT, payment.rawText)
            }

            return try {
                context.startActivity(intent)
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to launch PopupActivity", e)
                false
            }
        }
    }
}

@Composable
private fun PaymentPopupOverlay(
    payment: ParsedPayment,
    onSkip: () -> Unit,
    onSave: (amount: Double, note: String, tag: String) -> Unit
) {
    val initialAmount = remember(payment) {
        String.format(Locale.US, "%.2f", payment.amount)
    }

    var amountText by remember(payment) { mutableStateOf(initialAmount) }
    var noteText by remember(payment) { mutableStateOf(payment.recipient) }
    var selectedTag by remember(payment) { mutableStateOf("Other") }
    var amountError by remember(payment) { mutableStateOf(false) }
    var isSaving by remember(payment) { mutableStateOf(false) }

    val noteFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(payment) {
        noteFocusRequester.requestFocus()
        keyboardController?.show()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "UPI Payment Detected",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = payment.appName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        amountError = false
                    },
                    label = { Text("Amount (₹)") },
                    isError = amountError,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Kisko diya / Kisliye?") },
                    placeholder = { Text("e.g., Chai, Auto, Rahul...") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(noteFocusRequester)
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    POPUP_TAGS.forEach { tag ->
                        FilterChip(
                            selected = selectedTag == tag,
                            onClick = { selectedTag = tag },
                            label = { Text(tag) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onSkip,
                        enabled = !isSaving,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = "Skip")
                    }

                    Button(
                        onClick = {
                            val parsedAmount = amountText.trim().toDoubleOrNull()
                            if (parsedAmount == null || parsedAmount <= 0.0) {
                                amountError = true
                            } else {
                                isSaving = true
                                onSave(parsedAmount, noteText, selectedTag)
                            }
                        },
                        enabled = !isSaving,
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text(text = if (isSaving) "Saving..." else "Save")
                    }
                }
            }
        }
    }
}
