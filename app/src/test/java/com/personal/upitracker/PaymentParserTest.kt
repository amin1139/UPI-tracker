package com.personal.upitracker

import com.personal.upitracker.parser.PaymentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PaymentParserTest {

    @Test
    fun parsesIndianBankDebitSmsIgnoringBalance() {
        val sms = "Sent Rs.10.00 from A/c *1165 on 26-12-26 to Mrs NAZNEEN BEGAM.RRN 209701090917.Avl Bal Rs.3241.25.Not you?SMS BLOCK to 9289592895-Indian Bank"
        val parsed = PaymentParser.parse(
            appName = "SMS (VM-INDBNK-S)",
            title = "VM-INDBNK-S",
            body = sms
        )

        assertNotNull(parsed)
        assertEquals(10.0, parsed!!.amount, 0.001)
        assertEquals("Mrs NAZNEEN BEGAM", parsed.recipient)
    }

    @Test
    fun ignoresCreditSms() {
        val sms = "Credited with Rs.500.00 to A/c *1165 on 26-12-26. Avl Bal Rs.3741.25"
        val parsed = PaymentParser.parse(
            appName = "SMS (VM-INDBNK-S)",
            title = "VM-INDBNK-S",
            body = sms
        )

        assertNull(parsed)
    }

    @Test
    fun ignoresOtpSms() {
        val sms = "Your OTP for Rs.500 txn is 123456"
        val parsed = PaymentParser.parse(
            appName = "SMS (VM-BANK-S)",
            title = "VM-BANK-S",
            body = sms
        )

        assertNull(parsed)
    }

    @Test
    fun parsesGenericUpiDebitNotification() {
        val parsed = PaymentParser.parse(
            appName = "PhonePe",
            title = "Payment",
            body = "Paid ₹250.50 to Zomato via UPI"
        )

        assertNotNull(parsed)
        assertEquals(250.50, parsed!!.amount, 0.001)
        assertEquals("Zomato", parsed.recipient)
    }
}
