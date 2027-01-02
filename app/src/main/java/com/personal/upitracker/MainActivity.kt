package com.personal.upitracker

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModelProvider
import com.personal.upitracker.data.AppDatabase
import com.personal.upitracker.data.PaymentRepository
import com.personal.upitracker.parser.ParsedPayment
import com.personal.upitracker.service.PaymentFallbackNotifier
import com.personal.upitracker.ui.HomeScreen
import com.personal.upitracker.ui.PaymentViewModel
import com.personal.upitracker.ui.PaymentViewModelFactory
import com.personal.upitracker.ui.SetupScreen
import com.personal.upitracker.ui.theme.UPITrackerTheme

private enum class AppTab(val label: String, val icon: ImageVector) {
    HOME(label = "Home", icon = Icons.Default.Home),
    SETUP(label = "Setup", icon = Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    private var pendingPayment by mutableStateOf<ParsedPayment?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val database = AppDatabase.getDatabase(applicationContext)
        val repository = PaymentRepository(database.paymentDao())
        val viewModel = ViewModelProvider(
            this,
            PaymentViewModelFactory(repository)
        )[PaymentViewModel::class.java]

        pendingPayment = extractPendingPayment(intent)

        enableEdgeToEdge()
        setContent {
            UPITrackerTheme {
                MainNavigationShell(
                    viewModel = viewModel,
                    pendingPayment = pendingPayment,
                    onPendingPaymentConsumed = { pendingPayment = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractPendingPayment(intent)?.let { payment ->
            pendingPayment = payment
        }
    }

    private fun extractPendingPayment(intent: Intent?): ParsedPayment? {
        if (intent == null) return null
        val amount = intent.getDoubleExtra(PaymentFallbackNotifier.EXTRA_PENDING_AMOUNT, 0.0)
        if (amount <= 0.0) return null

        val recipient = intent.getStringExtra(PaymentFallbackNotifier.EXTRA_PENDING_RECIPIENT).orEmpty()
        val appName = intent.getStringExtra(PaymentFallbackNotifier.EXTRA_PENDING_APP)
            .orEmpty()
            .ifBlank { "UPI" }
        val rawText = intent.getStringExtra(PaymentFallbackNotifier.EXTRA_PENDING_RAW).orEmpty()

        // Consume extras so config changes do not re-open the dialog
        intent.removeExtra(PaymentFallbackNotifier.EXTRA_PENDING_AMOUNT)
        intent.removeExtra(PaymentFallbackNotifier.EXTRA_PENDING_RECIPIENT)
        intent.removeExtra(PaymentFallbackNotifier.EXTRA_PENDING_APP)
        intent.removeExtra(PaymentFallbackNotifier.EXTRA_PENDING_RAW)

        return ParsedPayment(
            amount = amount,
            recipient = recipient,
            appName = appName,
            rawText = rawText
        )
    }
}

@Composable
private fun MainNavigationShell(
    viewModel: PaymentViewModel,
    pendingPayment: ParsedPayment?,
    onPendingPaymentConsumed: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.HOME) }

    LaunchedEffect(pendingPayment) {
        if (pendingPayment != null) {
            selectedTab = AppTab.HOME
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label
                            )
                        },
                        label = { Text(text = tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)

        when (selectedTab) {
            AppTab.HOME -> HomeScreen(
                viewModel = viewModel,
                pendingPayment = pendingPayment,
                onPendingPaymentConsumed = onPendingPaymentConsumed,
                modifier = contentModifier
            )
            AppTab.SETUP -> SetupScreen(modifier = contentModifier)
        }
    }
}
