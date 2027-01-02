package com.personal.upitracker.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Display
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
import com.personal.upitracker.data.AppDatabase
import com.personal.upitracker.data.PaymentEntity
import com.personal.upitracker.parser.ParsedPayment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

object OverlayPopupManager {

    private const val TAG = "UPITracker"
    private const val DEFAULT_TAG = "Other"
    private val TAGS = listOf("Food", "Travel", "Bills", "Friends", "Shopping", "Other")

    private val COLOR_SURFACE = Color.parseColor("#0F171A")
    private val COLOR_BORDER = Color.parseColor("#26353B")
    private val COLOR_INPUT_BG = Color.parseColor("#182328")
    private val COLOR_INPUT_BORDER = Color.parseColor("#2F4148")
    private val COLOR_ACCENT = Color.parseColor("#22C55E")
    private val COLOR_ACCENT_LIGHT = Color.parseColor("#4ADE80")
    private val COLOR_ACCENT_DARK_BG = Color.parseColor("#163329")
    private val COLOR_TEXT_PRIMARY = Color.parseColor("#F3F6FA")
    private val COLOR_TEXT_SECONDARY = Color.parseColor("#CBD5E1")
    private val COLOR_TEXT_LABEL = Color.parseColor("#9FB0B8")
    private val COLOR_TEXT_HINT = Color.parseColor("#6D8088")

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var currentView: View? = null
    private var currentWindowManager: WindowManager? = null

    fun show(context: Context, payment: ParsedPayment): String {
        val appContext = context.applicationContext
        if (!Settings.canDrawOverlays(appContext)) {
            Log.w(TAG, "Overlay permission not granted — posting fallback notification")
            PaymentFallbackNotifier.showFallbackNotification(appContext, payment)
            return "Overlay OFF -> Fallback notification"
        }

        mainHandler.post {
            attachOverlay(appContext, payment)
        }
        return "Overlay triggered"
    }

    fun dismiss() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dismissOnMain()
        } else {
            mainHandler.post { dismissOnMain() }
        }
    }

    private fun dismissOnMain() {
        val view = currentView
        val wm = currentWindowManager
        currentView = null
        currentWindowManager = null
        if (view != null && wm != null) {
            try {
                wm.removeView(view)
            } catch (e: Exception) {
                Log.w(TAG, "Error removing overlay view", e)
            }
        }
    }

    private fun attachOverlay(appContext: Context, payment: ParsedPayment) {
        dismissOnMain()

        if (!Settings.canDrawOverlays(appContext)) {
            Log.w(TAG, "Overlay permission revoked before attach — posting fallback")
            PaymentFallbackNotifier.showFallbackNotification(appContext, payment)
            return
        }

        val visualContext = createVisualContext(appContext)
        val themedContext = ContextThemeWrapper(
            visualContext,
            android.R.style.Theme_DeviceDefault_NoActionBar
        )
        val windowManager = visualContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = themedContext.resources.displayMetrics.density

        fun Int.dp(): Int = (this * density).toInt()

        var selectedTag = DEFAULT_TAG

        val card = LinearLayout(themedContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20.dp(), 18.dp(), 20.dp(), 18.dp())
            background = roundedRect(
                fillColor = COLOR_SURFACE,
                cornerRadiusPx = 20.dp().toFloat(),
                strokeColor = COLOR_BORDER,
                strokeWidthPx = 1.dp()
            )
            elevation = 12.dp().toFloat()
        }

        // 1. Header row
        val headerRow = LinearLayout(themedContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val titleView = TextView(themedContext).apply {
            text = "UPI Payment Detected"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(COLOR_TEXT_PRIMARY)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val badgeView = TextView(themedContext).apply {
            text = payment.appName
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(COLOR_ACCENT_LIGHT)
            setPadding(10.dp(), 4.dp(), 10.dp(), 4.dp())
            background = roundedRect(
                fillColor = COLOR_ACCENT_DARK_BG,
                cornerRadiusPx = 12.dp().toFloat()
            )
        }

        headerRow.addView(titleView)
        headerRow.addView(badgeView)
        card.addView(headerRow)

        // 2. Editable Amount (₹)
        card.addView(sectionLabel(themedContext, "Amount (₹)", topMarginPx = 14.dp()))
        val amountInput = EditText(themedContext).apply {
            setText(String.format(Locale.US, "%.2f", payment.amount))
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
                cornerRadiusPx = 12.dp().toFloat(),
                strokeColor = COLOR_INPUT_BORDER,
                strokeWidthPx = 1.dp()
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
        card.addView(sectionLabel(themedContext, "Kisko diya / Kisliye?", topMarginPx = 12.dp()))
        val noteInput = EditText(themedContext).apply {
            if (payment.recipient.isNotBlank()) {
                setText(payment.recipient)
                setSelection(payment.recipient.length)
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
                cornerRadiusPx = 12.dp().toFloat(),
                strokeColor = COLOR_INPUT_BORDER,
                strokeWidthPx = 1.dp()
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
        card.addView(sectionLabel(themedContext, "Category", topMarginPx = 12.dp()))
        val tagScroll = HorizontalScrollView(themedContext).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 6.dp()
            }
        }
        val tagRow = LinearLayout(themedContext).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val tagViews = mutableMapOf<String, TextView>()
        fun updateTagStyles() {
            tagViews.forEach { (tag, view) ->
                val isSelected = tag == selectedTag
                view.setTextColor(if (isSelected) Color.parseColor("#0F171A") else COLOR_TEXT_SECONDARY)
                view.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                view.background = if (isSelected) {
                    roundedRect(fillColor = COLOR_ACCENT, cornerRadiusPx = 18.dp().toFloat())
                } else {
                    roundedRect(
                        fillColor = COLOR_INPUT_BG,
                        cornerRadiusPx = 18.dp().toFloat(),
                        strokeColor = COLOR_INPUT_BORDER,
                        strokeWidthPx = 1.dp()
                    )
                }
            }
        }

        TAGS.forEachIndexed { index, tag ->
            val pill = TextView(themedContext).apply {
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
        val buttonRow = LinearLayout(themedContext).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 18.dp()
            }
        }

        val skipButton = Button(themedContext).apply {
            text = "Skip"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(COLOR_TEXT_SECONDARY)
            stateListAnimator = null
            background = roundedRect(
                fillColor = COLOR_INPUT_BG,
                cornerRadiusPx = 12.dp().toFloat(),
                strokeColor = COLOR_INPUT_BORDER,
                strokeWidthPx = 1.dp()
            )
            layoutParams = LinearLayout.LayoutParams(0, 44.dp(), 1f)
            setOnClickListener { dismissOnMain() }
        }

        val buttonSpacer = View(themedContext).apply {
            layoutParams = LinearLayout.LayoutParams(12.dp(), 1)
        }

        val saveButton = Button(themedContext).apply {
            text = "Save"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F171A"))
            stateListAnimator = null
            background = roundedRect(
                fillColor = COLOR_ACCENT,
                cornerRadiusPx = 12.dp().toFloat()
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
                appName = payment.appName,
                rawText = payment.rawText,
                timestamp = System.currentTimeMillis()
            )

            ioScope.launch {
                try {
                    AppDatabase.getDatabase(appContext)
                        .paymentDao()
                        .insert(entity)

                    withContext(Dispatchers.Main) {
                        Toast.makeText(appContext, "Payment saved!", Toast.LENGTH_SHORT).show()
                        dismissOnMain()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to save payment from overlay", e)
                    withContext(Dispatchers.Main) {
                        saveButton.isEnabled = true
                        Toast.makeText(
                            appContext,
                            "Save failed: ${e.message ?: "Unknown error"}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }

        buttonRow.addView(skipButton)
        buttonRow.addView(buttonSpacer)
        buttonRow.addView(saveButton)
        card.addView(buttonRow)

        @Suppress("DEPRECATION")
        val params = WindowManager.LayoutParams(
            (appContext.resources.displayMetrics.widthPixels * 0.90).toInt(),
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
            currentView = card
            currentWindowManager = windowManager

            noteInput.requestFocus()
            noteInput.postDelayed({
                val imm = visualContext.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(noteInput, InputMethodManager.SHOW_IMPLICIT)
            }, 120L)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach overlay view — posting fallback notification", e)
            currentView = null
            currentWindowManager = null
            PaymentFallbackNotifier.showFallbackNotification(appContext, payment)
        }
    }

    private fun createVisualContext(appContext: Context): Context {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val displayManager = appContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val defaultDisplay = displayManager.getDisplay(Display.DEFAULT_DISPLAY)
            if (defaultDisplay != null) {
                val displayCtx = appContext.createDisplayContext(defaultDisplay)
                displayCtx.createWindowContext(
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    null
                )
            } else {
                appContext
            }
        } else {
            appContext
        }
    }

    private fun sectionLabel(context: Context, label: String, topMarginPx: Int): TextView {
        return TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(COLOR_TEXT_LABEL)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = topMarginPx
            }
        }
    }

    private fun roundedRect(
        fillColor: Int,
        cornerRadiusPx: Float,
        strokeColor: Int? = null,
        strokeWidthPx: Int = 0
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = cornerRadiusPx
            if (strokeColor != null && strokeWidthPx > 0) {
                setStroke(strokeWidthPx, strokeColor)
            }
        }
    }
}
