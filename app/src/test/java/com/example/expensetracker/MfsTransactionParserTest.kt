package com.example.expensetracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MfsTransactionParserTest {

    @Test
    fun parsesBkashCashOutWithFeeAndTrxId() {
        val sms = "Cash Out Tk 1,500.00 from 01711000000 successful. Fee Tk 27.75. Balance Tk 4,200.00. TrxID AB12CD34EF"
        val parsed = MfsTransactionParser.parseLocal(sms)

        assertNotNull(parsed)
        assertEquals(1500L, parsed!!.amount)
        assertEquals(28L, parsed.fee)
        assertFalse(parsed.isIncome)
        assertEquals("AB12CD34EF", parsed.trxId)
    }

    @Test
    fun parsesNagadCashInAsIncome() {
        val sms = "Nagad: Cash In Tk 5000 from 01811000000 successful. TxnID: 71ABCD99"
        val parsed = MfsTransactionParser.parseLocal(sms)

        assertNotNull(parsed)
        assertEquals("Nagad", parsed!!.provider)
        assertEquals(5000L, parsed.amount)
        assertTrue(parsed.isIncome)
        assertEquals("71ABCD99", parsed.trxId)
    }

    @Test
    fun ignoresNonFinancialText() {
        val text = "Hey bro, let's meet at 5pm near Dhanmondi!"
        assertFalse(MfsTransactionParser.looksLikeFinancialAlert(text))
        assertNull(MfsTransactionParser.parseLocal(text))
    }
}
