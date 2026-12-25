package com.personal.upitracker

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModelProvider
import com.personal.upitracker.data.AppDatabase
import com.personal.upitracker.data.PaymentRepository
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val database = AppDatabase.getDatabase(applicationContext)
        val repository = PaymentRepository(database.paymentDao())
        val viewModel = ViewModelProvider(
            this,
            PaymentViewModelFactory(repository)
        )[PaymentViewModel::class.java]

        enableEdgeToEdge()
        setContent {
            UPITrackerTheme {
                MainNavigationShell(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun MainNavigationShell(viewModel: PaymentViewModel) {
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.HOME) }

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
            AppTab.HOME -> HomeScreen(viewModel = viewModel, modifier = contentModifier)
            AppTab.SETUP -> SetupScreen(modifier = contentModifier)
        }
    }
}
