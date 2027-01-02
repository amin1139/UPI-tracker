package com.personal.upitracker.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.personal.upitracker.data.AppDatabase
import com.personal.upitracker.data.PaymentEntity
import com.personal.upitracker.parser.ParsedPayment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class PopupOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var overlayView: View? = null
    private var pendingShowRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotification()

        if (intent == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val amount = intent.getDoubleExtra(EXTRA_AMOUNT, 0.0)
        val recipient = intent.getStringExtra(EXTRA_RECIPIENT).orEmpty()
        val appName = intent.getStringExtra(EXTRA_APP_NAME).orEmpty().ifBlank { "UPI" }
        val rawText = intent.getStringExtra(EXTRA_RAW_TEXT).orEmpty()

        if (amount <= 0.0) {
            Log.w(TAG, "Ignoring overlay start with invalid amount: $amount")
            stopSelf(startId)
            return START_NOT_STICKY
        }

        // Cancel any queued popup and remove an existing overlay before attaching the new one
        pendingShowRunnable?.let { mainHandler.removeCallbacks(it) }
        removeOverlayView()

        val runnable = Runnable {
            showOverlay(
                amount = amount,
                recipient = recipient,
                appName = appName,
                rawText = rawText
            )
        }
        pendingShowRunnable = runnable
        mainHandler.postDelayed(runnable, SHOW_DELAY_MS)

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        pendingShowRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingShowRunnable = null
        removeOverlayView()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager != null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "UPI Payment Popup",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows while the UPI payment note popup is active"
            }
            manager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("UPI Payment Detected")
            .setContentText("Waiting to save payment note and category")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()

        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)
    }

    private fun showOverlay(
        amount: Double,
        recipient: String,
        appName: String,
        rawText: String
    ) {
        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission revoked before showing popup — posting fallback")
            PaymentFallbackNotifier.showFallbackNotification(
                applicationContext,
                ParsedPayment(amount, recipient, appName, rawText)
            )
            stopSelf()
            return
        }

        removeOverlayView()

        var selectedTag = DEFAULT_TAG

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp(), 18.dp(), 20.dp(), 18.dp())
            background = roundedRect(
                fillColor = COLOR_SURFACE,
                cornerRadiusDp = 20,
                strokeColor = COLOR_BORDER,
                strokeWidthDp = 1
            )
            elevation = 12.dp().toFloat()
        }

        // 1. Header row
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val titleView = TextView(this).apply {
            text = "UPI Payment Detected"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(COLOR_TEXT_PRIMARY)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val badgeView = TextView(this).apply {
            text = appName
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(COLOR_ACCENT_LIGHT)
            setPadding(10.dp(), 4.dp(), 10.dp(), 4.dp())
            background = roundedRect(
                fillColor = COLOR_ACCENT_DARK_BG,
                cornerRadiusDp = 12
            )
        }

        headerRow.addView(titleView)
        headerRow.addView(badgeView)
        card.addView(headerRow)

        // 2. Editable Amount (₹)
        card.addView(sectionLabel("Amount (₹)", topMarginDp = 14))
        val amountInput = EditText(this).apply {
            setText(String.format(Locale.US, "%.2f", amount))
            setSelection(text.length)
            hint = "0.00"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(COLOR_TEXT_PRIMARY)
            setHintTextColor(COLOR_TEXT_HINT)
            setPadding(14.dp(), 11.dp(), 14.dp(), 11.dp())
            background = roundedRect(
                fillColor = COLOR_INPUT_BG,
                cornerRadiusDp = 12,
                strokeColor = COLOR_INPUT_BORDER,
                strokeWidthDp = 1
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 6.dp()
            }
        }
        card.addView(amountInput)

        // 3. Note ("Kisko diya / Kisliye?")
        card.addView(sectionLabel("Kisko diya / Kisliye?", topMarginDp = 12))
        val noteInput = EditText(this).apply {
            if (recipient.isNotBlank()) {
                setText(recipient)
                setSelection(recipient.length)
            }
            hint = "e.g., Chai, Auto, Rahul..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(COLOR_TEXT_PRIMARY)
            setHintTextColor(COLOR_TEXT_HINT)
            setPadding(14.dp(), 11.dp(), 14.dp(), 11.dp())
            background = roundedRect(
                fillColor = COLOR_INPUT_BG,
                cornerRadiusDp = 12,
                strokeColor = COLOR_INPUT_BORDER,
                strokeWidthDp = 1
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 6.dp()
            }
        }
        card.addView(noteInput)

        // 4. Quick Tag Pills
        card.addView(sectionLabel("Category", topMarginDp = 12))
        val tagScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 6.dp()
            }
        }
        val tagRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val tagViews = mutableMapOf<String, TextView>()
        fun updateTagStyles() {
            tagViews.forEach { (tag, view) ->
                val isSelected = tag == selectedTag
                view.setTextColor(if (isSelected) Color.WHITE else COLOR_TEXT_SECONDARY)
                view.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                view.background = if (isSelected) {
                    roundedRect(fillColor = COLOR_ACCENT, cornerRadiusDp = 18)
                } else {
                    roundedRect(
                        fillColor = COLOR_INPUT_BG,
                        cornerRadiusDp = 18,
                        strokeColor = COLOR_INPUT_BORDER,
                        strokeWidthDp = 1
                    )
                }
            }
        }

        TAGS.forEachIndexed { index, tag ->
            val pill = TextView(this).apply {
                text = tag
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(14.dp(), 7.dp(), 14.dp(), 7.dp())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index > 0) leftMargin = 8.dp()
                }
                setOnClickListener {
                    selectedTag = tag
                    updateTagStyles()
                }
            }
            tagViews[tag] = pill
            tagRow.addView(pill)
        }
        updateTagStyles()
        tagScroll.addView(tagRow)
        card.addView(tagScroll)

        // 5. Bottom button row
        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 18.dp()
            }
        }

        val skipButton = Button(this).apply {
            text = "Skip"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(COLOR_TEXT_SECONDARY)
            stateListAnimator = null
            background = roundedRect(
                fillColor = COLOR_INPUT_BG,
                cornerRadiusDp = 12,
                strokeColor = COLOR_INPUT_BORDER,
                strokeWidthDp = 1
            )
            layoutParams = LinearLayout.LayoutParams(0, 44.dp(), 1f)
            setOnClickListener { dismissAndStop() }
        }

        val buttonSpacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(12.dp(), 1)
        }

        val saveButton = Button(this).apply {
            text = "Save"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            stateListAnimator = null
            background = roundedRect(
                fillColor = COLOR_ACCENT,
                cornerRadiusDp = 12
            )
            layoutParams = LinearLayout.LayoutParams(0, 44.dp(), 1.3f)
        }

        saveButton.setOnClickListener {
            val enteredAmount = amountInput.text.toString().trim().toDoubleOrNull()
            if (enteredAmount == null || enteredAmount <= 0.0) {
                amountInput.error = "Enter a valid amount"
                return@setOnClickListener
            }

            saveButton.isEnabled = false
            val entity = PaymentEntity(
                amount = enteredAmount,
                note = noteInput.text.toString().trim(),
                tag = selectedTag,
                appName = appName,
                rawText = rawText,
                timestamp = System.currentTimeMillis()
            )

            serviceScope.launch {
                AppDatabase.getDatabase(applicationContext)
                    .paymentDao()
                    .insert(entity)

                withContext(Dispatchers.Main) {
                    Toast.makeText(applicationContext, "Payment saved!", Toast.LENGTH_SHORT).show()
                    dismissAndStop()
                }
            }
        }

        buttonRow.addView(skipButton)
        buttonRow.addView(buttonSpacer)
        buttonRow.addView(saveButton)
        card.addView(buttonRow)

        @Suppress("DEPRECATION")
        val params = WindowManager.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.90).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_DIM_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            dimAmount = 0.45f
            gravity = Gravity.CENTER
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        }

        try {
            windowManager.addView(card, params)
            overlayView = card

            noteInput.requestFocus()
            noteInput.postDelayed({
                val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(noteInput, InputMethodManager.SHOW_IMPLICIT)
            }, 120L)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach overlay view — posting fallback notification", e)
            PaymentFallbackNotifier.showFallbackNotification(
                applicationContext,
                ParsedPayment(amount, recipient, appName, rawText)
            )
            overlayView = null
            stopSelf()
        }
    }

    private fun sectionLabel(label: String, topMarginDp: Int): TextView {
        return TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(COLOR_TEXT_LABEL)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = topMarginDp.dp()
            }
        }
    }

    private fun roundedRect(
        fillColor: Int,
        cornerRadiusDp: Int,
        strokeColor: Int? = null,
        strokeWidthDp: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = cornerRadiusDp.dp().toFloat()
            if (strokeColor != null && strokeWidthDp > 0) {
                setStroke(strokeWidthDp.dp(), strokeColor)
            }
        }
    }

    private fun removeOverlayView() {
        val view = overlayView ?: return
        try {
            windowManager.removeView(view)
        } catch (e: Exception) {
            Log.w(TAG, "Error removing overlay view", e)
        } finally {
            overlayView = null
        }
    }

    private fun dismissAndStop() {
        removeOverlayView()
        stopSelf()
    }

    private fun Int.dp(): Int = (this * resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "UPITracker"
        private const val CHANNEL_ID = "upi_popup_channel"
        private const val NOTIFICATION_ID = 1001
        private const val SHOW_DELAY_MS = 800L
        private const val DEFAULT_TAG = "Other"

        private const val EXTRA_AMOUNT = "extra_amount"
        private const val EXTRA_RECIPIENT = "extra_recipient"
        private const val EXTRA_APP_NAME = "extra_app_name"
        private const val EXTRA_RAW_TEXT = "extra_raw_text"

        private val TAGS = listOf("Food", "Travel", "Bills", "Friends", "Shopping", "Other")

        private val COLOR_SURFACE = Color.parseColor("#1E242B")
        private val COLOR_BORDER = Color.parseColor("#323C47")
        private val COLOR_INPUT_BG = Color.parseColor("#2A323B")
        private val COLOR_INPUT_BORDER = Color.parseColor("#3F4B57")
        private val COLOR_ACCENT = Color.parseColor("#2E7D32")
        private val COLOR_ACCENT_LIGHT = Color.parseColor("#A5D6A7")
        private val COLOR_ACCENT_DARK_BG = Color.parseColor("#1B3B24")
        private val COLOR_TEXT_PRIMARY = Color.parseColor("#F3F6FA")
        private val COLOR_TEXT_SECONDARY = Color.parseColor("#CBD5E1")
        private val COLOR_TEXT_LABEL = Color.parseColor("#A9B4C0")
        private val COLOR_TEXT_HINT = Color.parseColor("#7E8A97")

        fun start(context: Context, payment: ParsedPayment): String {
            if (!Settings.canDrawOverlays(context)) {
                Log.w(TAG, "Cannot start PopupOverlayService: overlay permission not granted")
                PaymentFallbackNotifier.showFallbackNotification(context, payment)
                return "Overlay OFF -> Fallback notification"
            }

            val intent = Intent(context, PopupOverlayService::class.java).apply {
                putExtra(EXTRA_AMOUNT, payment.amount)
                putExtra(EXTRA_RECIPIENT, payment.recipient)
                putExtra(EXTRA_APP_NAME, payment.appName)
                putExtra(EXTRA_RAW_TEXT, payment.rawText)
            }

            return try {
                ContextCompat.startForegroundService(context, intent)
                "Popup launched"
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start PopupOverlayService", e)
                PaymentFallbackNotifier.showFallbackNotification(context, payment)
                "Background launch blocked (${e.javaClass.simpleName}) -> Fallback notification"
            }
        }
    }
}
