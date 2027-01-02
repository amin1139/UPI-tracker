package com.personal.upitracker.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.personal.upitracker.data.AppDatabase
import com.personal.upitracker.data.CsvExporter
import com.personal.upitracker.parser.DuplicatePaymentGuard
import com.personal.upitracker.service.CapturedNotificationLog
import com.personal.upitracker.service.NotificationLogStore
import com.personal.upitracker.service.PaymentEventProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun isNotificationListenerEnabled(context: Context): Boolean {
    val enabledListeners = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners"
    ) ?: return false

    return enabledListeners.split(":").any { flattened ->
        val component = ComponentName.unflattenFromString(flattened)
        component?.packageName == context.packageName || flattened.contains(context.packageName)
    }
}

fun isSmsPermissionGranted(context: Context): Boolean {
    val receiveGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECEIVE_SMS
    ) == PackageManager.PERMISSION_GRANTED
    val readGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_SMS
    ) == PackageManager.PERMISSION_GRANTED
    return receiveGranted && readGranted
}

fun isOverlayPermissionGranted(context: Context): Boolean {
    return Settings.canDrawOverlays(context)
}

fun isPostNotificationsGranted(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

@Composable
fun SetupScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var listenerEnabled by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var smsPermissionGranted by remember { mutableStateOf(isSmsPermissionGranted(context)) }
    var overlayPermissionGranted by remember { mutableStateOf(isOverlayPermissionGranted(context)) }
    var postNotificationsGranted by remember { mutableStateOf(isPostNotificationsGranted(context)) }
    var showSmsRestrictedHint by remember { mutableStateOf(false) }
    var isExportingCsv by remember { mutableStateOf(false) }
    var showDevTools by remember { mutableStateOf(false) }
    var logs by remember { mutableStateOf(NotificationLogStore.getLogs(context)) }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = (results[Manifest.permission.RECEIVE_SMS] == true &&
            results[Manifest.permission.READ_SMS] == true) || isSmsPermissionGranted(context)
        smsPermissionGranted = granted
        showSmsRestrictedHint = !granted
    }

    val postNotificationsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        postNotificationsGranted = granted || isPostNotificationsGranted(context)
    }

    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isExportingCsv = true
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val payments = AppDatabase.getDatabase(context.applicationContext)
                    .paymentDao()
                    .getAllPayments()
                    .first()

                if (payments.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "No payments to export", Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }

                val csvContent = CsvExporter.buildCsvContent(payments)
                val outputStream = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Unable to open destination file")

                outputStream.use { stream ->
                    stream.write(csvContent.toByteArray(Charsets.UTF_8))
                }

                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        "Exported ${payments.size} payments to CSV!",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        "Export failed: ${e.message ?: "Unknown error"}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isExportingCsv = false
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = isNotificationListenerEnabled(context)
                val smsGranted = isSmsPermissionGranted(context)
                smsPermissionGranted = smsGranted
                if (smsGranted) {
                    showSmsRestrictedHint = false
                }
                overlayPermissionGranted = isOverlayPermissionGranted(context)
                postNotificationsGranted = isPostNotificationsGranted(context)
                logs = NotificationLogStore.getLogs(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Setup",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        item {
            SmsPermissionCard(
                isEnabled = smsPermissionGranted,
                showRestrictedHint = showSmsRestrictedHint && !smsPermissionGranted,
                onRequestPermission = {
                    smsPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.RECEIVE_SMS,
                            Manifest.permission.READ_SMS
                        )
                    )
                }
            )
        }

        item {
            OverlayPermissionCard(
                isEnabled = overlayPermissionGranted,
                onOpenSettings = {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    )
                    context.startActivity(intent)
                }
            )
        }

        item {
            NotificationAccessCard(
                isEnabled = listenerEnabled,
                onOpenSettings = {
                    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    context.startActivity(intent)
                }
            )
        }

        item {
            PostNotificationsCard(
                isEnabled = postNotificationsGranted,
                onRequestPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        postNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
        }

        item {
            DataBackupCard(
                isExporting = isExportingCsv,
                onExportClick = {
                    createCsvLauncher.launch(CsvExporter.defaultBackupFileName())
                }
            )
        }

        item {
            DeviceSettingsHelperCard(
                onOpenAppInfo = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    context.startActivity(intent)
                }
            )
        }

        item {
            DeveloperToolsToggleCard(
                expanded = showDevTools,
                onToggle = { showDevTools = !showDevTools }
            )
        }

        if (showDevTools) {
            item {
                TestSimulatorCard(
                    onRunSimulation = { appName, title, body ->
                        PaymentEventProcessor.processIncomingEvent(
                            context = context,
                            appName = appName,
                            packageName = "TEST_SIM",
                            title = title,
                            body = body
                        )
                        logs = NotificationLogStore.getLogs(context)
                    },
                    onResetDuplicateTimer = {
                        DuplicatePaymentGuard.reset(context)
                        Toast.makeText(context, "Duplicate timer reset", Toast.LENGTH_SHORT).show()
                    }
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Captured Notifications (Last 25)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            listenerEnabled = isNotificationListenerEnabled(context)
                            val smsGranted = isSmsPermissionGranted(context)
                            smsPermissionGranted = smsGranted
                            if (smsGranted) {
                                showSmsRestrictedHint = false
                            }
                            overlayPermissionGranted = isOverlayPermissionGranted(context)
                            postNotificationsGranted = isPostNotificationsGranted(context)
                            logs = NotificationLogStore.getLogs(context)
                        }) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh"
                            )
                        }
                        IconButton(onClick = {
                            NotificationLogStore.clearLogs(context)
                            logs = emptyList()
                        }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Clear"
                            )
                        }
                    }
                }
            }

            if (logs.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Text(
                            text = "Koi notification ya bank SMS abhi capture nahi hua hai. SMS Permission ON karke ₹1 payment test karo.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = logs,
                    key = { index, log -> "${index}_${log.timestamp}_${log.packageName}" }
                ) { _, log ->
                    NotificationLogCard(log = log)
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(isEnabled: Boolean) {
    val isDark = isSystemInDarkTheme()
    val badgeBg = if (isEnabled) {
        if (isDark) Color(0xFF1B3B24) else Color(0xFFE8F5E9)
    } else {
        if (isDark) Color(0xFF421C1C) else Color(0xFFFFEBEE)
    }
    val badgeContent = if (isEnabled) {
        if (isDark) Color(0xFF81C784) else Color(0xFF1B5E20)
    } else {
        if (isDark) Color(0xFFEF9A9A) else Color(0xFFC62828)
    }
    val badgeDot = if (isEnabled) {
        if (isDark) Color(0xFF66BB6A) else Color(0xFF2E7D32)
    } else {
        if (isDark) Color(0xFFE57373) else Color(0xFFD32F2F)
    }

    Surface(
        shape = RoundedCornerShape(50),
        color = badgeBg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(badgeDot)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isEnabled) "Enabled" else "Not Enabled",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = badgeContent
            )
        }
    }
}

@Composable
private fun NotificationAccessCard(
    isEnabled: Boolean,
    onOpenSettings: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Notification Access",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                StatusBadge(isEnabled = isEnabled)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Allows UPI Tracker to detect GPay, PhonePe, Paytm, and BHIM payment notifications in the background.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "Open Notification Access")
            }
        }
    }
}

@Composable
private fun SmsPermissionCard(
    isEnabled: Boolean,
    showRestrictedHint: Boolean,
    onRequestPermission: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "SMS Permission",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                StatusBadge(isEnabled = isEnabled)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Captures bank debit SMS when apps like GPay do not post outgoing payment notifications.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (showRestrictedHint) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Android 13+/MIUI pe pehle App Info → 3 dots → Allow restricted settings ON karein.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onRequestPermission,
                modifier = Modifier.fillMaxWidth(),
                enabled = !isEnabled
            ) {
                Text(text = if (isEnabled) "SMS Permission Granted" else "Grant SMS Permission")
            }
        }
    }
}

@Composable
private fun OverlayPermissionCard(
    isEnabled: Boolean,
    onOpenSettings: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Overlay Permission",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                StatusBadge(isEnabled = isEnabled)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Allows \"Display over other apps\" so the floating payment note popup can appear after a detected UPI debit.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "Open Overlay Settings")
            }
        }
    }
}

@Composable
private fun PostNotificationsCard(
    isEnabled: Boolean,
    onRequestPermission: () -> Unit
) {
    val requiresRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Post Notifications (Android 13+)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )

                StatusBadge(isEnabled = isEnabled)
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (requiresRuntimePermission) {
                    "Enables clickable fallback payment alerts if MIUI/Android blocks the floating popup when the app is closed."
                } else {
                    "Not required on Android 12 or below — fallback alerts are enabled automatically."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (requiresRuntimePermission) {
                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onRequestPermission,
                    enabled = !isEnabled,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isEnabled) "Notifications Enabled" else "Grant Notification Permission"
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceSettingsHelperCard(
    onOpenAppInfo: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Device Settings Helper",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "On MIUI / HyperOS, open App Info and enable all 3:\n" +
                    "1. Other permissions → Service SMS (Always allow)\n" +
                    "2. Other permissions → Display pop-up windows while running in the background (Always allow)\n" +
                    "3. Autostart (ON) & Battery saver (No restrictions)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = onOpenAppInfo,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "Open App Info")
            }
        }
    }
}

@Composable
private fun DataBackupCard(
    isExporting: Boolean,
    onExportClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Data Backup (CSV)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Local database ka backup .csv file mein save karein (Excel / Google Sheets compatible).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onExportClick,
                enabled = !isExporting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = if (isExporting) "Exporting..." else "Export Payments to CSV")
            }
        }
    }
}

@Composable
private fun DeveloperToolsToggleCard(
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Developer & Debug Tools",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (expanded) "Tap to hide simulator and logs" else "Test simulator & captured notification logs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TestSimulatorCard(
    onRunSimulation: (appName: String, title: String, body: String) -> Unit,
    onResetDuplicateTimer: () -> Unit
) {
    var customSmsText by remember { mutableStateOf("") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Test Simulator (Temporary)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Test parsing and deduplication with 1 tap without making real UPI payments.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        onRunSimulation(
                            "SMS (TEST-INDBNK)",
                            "TEST-INDBNK",
                            "Sent Rs.10.00 from A/c *1165 on 26-12-26 to Mrs NAZNEEN BEGAM.RRN 209701090917.Avl Bal Rs.3241.25.Not you?SMS BLOCK to 9289592895-Indian Bank"
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(text = "Debit ₹10")
                }

                FilledTonalButton(
                    onClick = {
                        onRunSimulation(
                            "GPay (Test)",
                            "Google Pay",
                            "Paid ₹250.50 to Zomato via UPI"
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(text = "UPI ₹250.50")
                }

                FilledTonalButton(
                    onClick = {
                        onRunSimulation(
                            "SMS (TEST-BANK)",
                            "TEST-BANK",
                            "Credited Rs.500.00 to A/c *1165. Avl Bal Rs.3741.25"
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(text = "Credit/Spam")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = customSmsText,
                onValueChange = { customSmsText = it },
                placeholder = { Text("Paste any custom SMS text to test...") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onResetDuplicateTimer) {
                    Text(text = "Reset Duplicate Timer")
                }

                Button(
                    onClick = {
                        onRunSimulation(
                            "SMS (CUSTOM-TEST)",
                            "CUSTOM-TEST",
                            customSmsText.trim()
                        )
                    },
                    enabled = customSmsText.isNotBlank()
                ) {
                    Text(text = "Run Custom Test")
                }
            }
        }
    }
}

@Composable
private fun NotificationLogCard(log: CapturedNotificationLog) {
    val formattedTime = remember(log.timestamp) {
        if (log.timestamp > 0L) {
            SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault()).format(Date(log.timestamp))
        } else {
            "Unknown time"
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = log.appName.ifBlank { log.packageName },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (log.title.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = log.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (log.text.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = log.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (log.bigText.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "BigText: ${log.bigText}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (log.parseStatus.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                ParseStatusBadge(status = log.parseStatus)
            }
        }
    }
}

@Composable
private fun ParseStatusBadge(status: String) {
    val isDark = isSystemInDarkTheme()
    val (bgColor, contentColor) = when {
        status.startsWith("PARSED DEBIT") -> {
            if (isDark) Color(0xFF1B3B24) to Color(0xFF81C784)
            else Color(0xFFE8F5E9) to Color(0xFF1B5E20)
        }
        status.startsWith("DUPLICATE BLOCKED") -> {
            if (isDark) Color(0xFF3E2723) to Color(0xFFFFB74D)
            else Color(0xFFFFF3E0) to Color(0xFFE65100)
        }
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bgColor
    ) {
        Text(
            text = status,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
