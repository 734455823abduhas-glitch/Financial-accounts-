package com.example

import com.example.data.AccountingEngine
import com.example.data.SampleTrialBalance
import com.example.data.TrialBalanceParser
import com.example.localization.NumberFormatters
import com.example.model.NumeralSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountingEngineTest {

    @Test
    fun sampleTrialBalance_isExactlyBalancedAndComputesStatements() {
        val sample = SampleTrialBalance.loadBalancedSample()
        val summary = AccountingEngine.analyze(sample)

        assertTrue("Trial balance must be balanced", summary.isTrialBalanced)
        assertEquals(7_175_000.0, summary.totalDebit, 0.01)
        assertEquals(7_175_000.0, summary.totalCredit, 0.01)
        assertEquals(0.0, summary.trialBalanceDiff, 0.01)

        assertTrue("Balance sheet must balance", summary.isBalanceSheetBalanced)
        assertEquals(summary.totalAssets, summary.totalLiabilitiesAndEquity, 0.01)

        assertEquals(3_300_000.0, summary.revenue, 0.01)
        assertEquals(1_900_000.0, summary.costOfSales, 0.01)
        assertEquals(1_400_000.0, summary.grossProfit, 0.01)
        assertEquals(415_000.0, summary.netProfit, 0.01)

        assertTrue("Sample must include previous period", summary.hasPreviousPeriod)
        assertNotNull("Cash flow estimate should be generated", summary.cashFlowEstimate)
        val cf = summary.cashFlowEstimate!!
        assertEquals(0.0, cf.discrepancy, 0.01)
        assertEquals(895_000.0, cf.actualClosingCash, 0.01)
    }

    @Test
    fun numberParser_handlesArabicDigitsAndParentheses() {
        assertEquals(1234.56, TrialBalanceParser.parseNumber("١٬٢٣٤٫٥٦"), 0.001)
        assertEquals(-5000.0, TrialBalanceParser.parseNumber("(5,000.00)"), 0.001)
        assertEquals(25000.0, TrialBalanceParser.parseNumber("25,000 ر.س"), 0.001)
    }

    @Test
    fun formatter_supportsWesternAndArabicIndicNumerals() {
        assertEquals("1,234.56", NumberFormatters.formatMoney(1234.56, NumeralSystem.WESTERN))
        assertEquals("١٬٢٣٤٫٥٦", NumberFormatters.formatMoney(1234.56, NumeralSystem.ARABIC_INDIC))
    }
}
