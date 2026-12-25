package com.personal.upitracker.parser

import java.util.Locale

data class ParsedPayment(
    val amount: Double,
    val recipient: String,
    val appName: String,
    val rawText: String
)

object PaymentParser {

    private val REJECT_KEYWORDS = listOf(
        // OTP / verification
        "otp",
        "one time password",
        "verification code",
        "do not share",
        // Credit / incoming money
        "credited",
        "received",
        "deposited",
        "refund",
        "cashback",
        "reward",
        "won ",
        "salary",
        // Failed / declined / pending / mandate / request
        "failed",
        "declined",
        "unsuccessful",
        "reversed",
        "requested",
        "collect request",
        "autopay",
        "due",
        "bill generated",
        "minimum due"
    )

    private val DEBIT_KEYWORDS = listOf(
        "sent",
        "debited",
        "debit",
        "paid",
        "spent",
        "transferred",
        "withdrawn",
        "payment of",
        "txn of"
    )

    private val BALANCE_CUT_REGEX = Regex(
        "(?i)(avl\\.?\\s*bal|avail\\.?\\s*bal|available\\s*bal|bal\\s*:|balance\\s*(is|:)?)"
    )

    private val AMOUNT_REGEX = Regex(
        "(?i)(?:(?<![a-z])(?:rs\\.?|inr)|₹)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)"
    )

    private val RECIPIENT_REGEX = Regex(
        "(?i)\\bto\\s+([A-Za-z0-9@._\\- ]{2,40}?)(?=\\s*(?:\\.?\\s*rrn|\\bref\\b|\\bupi\\b|\\bvia\\b|\\bon\\b|\\bavl|\\bbal|\\.|$))"
    )

    private val IGNORED_RECIPIENTS = setOf("block", "stop", "sms")

    fun parse(appName: String, title: String, body: String): ParsedPayment? {
        val fullText = listOf(title.trim(), body.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()

        if (fullText.isBlank()) return null

        val lower = fullText.lowercase(Locale.ROOT)

        // 1. Reject non-debit / spam messages first
        if (REJECT_KEYWORDS.any { keyword -> lower.contains(keyword) }) {
            return null
        }

        // 2. Require at least one debit indicator
        if (DEBIT_KEYWORDS.none { keyword -> lower.contains(keyword) }) {
            return null
        }

        // 3. Strip trailing balance text so Avl Bal Rs.X is never matched
        val balanceMatch = BALANCE_CUT_REGEX.find(fullText)
        val cleanedText = if (balanceMatch != null) {
            fullText.substring(0, balanceMatch.range.first)
        } else {
            fullText
        }

        // 4. Extract debit amount
        val amountMatch = AMOUNT_REGEX.find(cleanedText) ?: return null
        val amountStr = amountMatch.groupValues[1].replace(",", "")
        val amount = amountStr.toDoubleOrNull() ?: return null
        if (amount <= 0.0) return null

        // 5. Extract optional recipient name
        val recipient = extractRecipient(cleanedText)

        return ParsedPayment(
            amount = amount,
            recipient = recipient,
            appName = appName,
            rawText = fullText
        )
    }

    private fun extractRecipient(cleanedText: String): String {
        val match = RECIPIENT_REGEX.find(cleanedText) ?: return ""
        val candidate = match.groupValues[1]
            .trim()
            .trimEnd('.', ',', '-', ':', ';')
            .trim()

        if (candidate.length < 2) return ""
        if (candidate.lowercase(Locale.ROOT) in IGNORED_RECIPIENTS) return ""

        val looksLikePhoneNumber = candidate.all { it.isDigit() || it == '+' || it == '-' || it == ' ' }
        if (looksLikePhoneNumber) return ""

        return candidate
    }
}
