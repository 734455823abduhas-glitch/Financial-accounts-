package com.example

import com.example.data.AccountingEngine
import com.example.data.SampleTrialBalance
import com.example.data.TrialBalanceParser
import com.example.localization.NumberFormatters
import com.example.model.AccountCategory
import com.example.model.AlertSeverity
import com.example.model.NumeralSystem
import com.example.model.TrialBalanceRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountingEngineTest {

    @Test
    fun sampleTrialBalance_isExactlyBalancedAndComputesStatements() {
        val sample = SampleTrialBalance.loadBalancedSample()
        val summary = AccountingEngine.analyze(sample)

        assertTrue("Trial balance must be balanced", summary.isTrialBalanced)
        assertEquals(7_175_000.0, summary.totalDebit, 0.001)
        assertEquals(7_175_000.0, summary.totalCredit, 0.001)
        assertEquals(0.0, summary.trialBalanceDiff, 0.001)

        assertTrue("Balance sheet must balance", summary.isBalanceSheetBalanced)
        assertEquals(summary.totalAssets, summary.totalLiabilitiesAndEquity, 0.001)

        assertEquals(3_300_000.0, summary.revenue, 0.001)
        assertEquals(1_900_000.0, summary.costOfSales, 0.001)
        assertEquals(1_400_000.0, summary.grossProfit, 0.001)
        assertEquals(415_000.0, summary.netProfit, 0.001)

        assertTrue("Sample must include previous period", summary.hasPreviousPeriod)
        assertNotNull("Cash flow estimate should be generated", summary.cashFlowEstimate)
        val cf = summary.cashFlowEstimate!!
        assertEquals(0.0, cf.discrepancy, 0.001)
        assertEquals(895_000.0, cf.actualClosingCash, 0.001)
    }

    @Test
    fun unbalancedTrialBalance_reportsExactDifferenceAndErrorAlert() {
        val rows = listOf(
            TrialBalanceRow("1", "1101", "Cash", 15_250.75, 0.0, category = AccountCategory.CURRENT_ASSETS, isCashAccount = true),
            TrialBalanceRow("2", "3101", "Capital", 0.0, 12_000.25, category = AccountCategory.EQUITY)
        )
        val summary = AccountingEngine.analyze(rows)

        assertFalse("Trial balance must be marked unbalanced", summary.isTrialBalanced)
        assertEquals(3_250.50, summary.trialBalanceDiff, 0.001)
        val tbAlert = summary.alerts.find { it.id == "tb_unbalanced" }
        assertNotNull("Must emit tb_unbalanced alert", tbAlert)
        assertEquals(AlertSeverity.ERROR, tbAlert!!.severity)
        assertTrue("Alert message must use dot decimal", tbAlert.messageEn.contains("3250.50"))
    }

    @Test
    fun unmappedAccounts_areExcludedFromStatementsAndRaiseWarning() {
        val rows = listOf(
            TrialBalanceRow("1", "1101", "Bank", 50_000.0, 0.0, category = AccountCategory.CURRENT_ASSETS, isCashAccount = true),
            TrialBalanceRow("2", "9999", "Suspense Account", 5_000.0, 0.0, category = AccountCategory.UNMAPPED),
            TrialBalanceRow("3", "3101", "Capital", 0.0, 55_000.0, category = AccountCategory.EQUITY)
        )
        val summary = AccountingEngine.analyze(rows)

        assertTrue("Raw debit equals raw credit", summary.isTrialBalanced)
        assertEquals(1, summary.unmappedCount)
        assertEquals(50_000.0, summary.totalAssets, 0.001)
        assertFalse("Balance sheet must reflect unmapped gap", summary.isBalanceSheetBalanced)
        assertNotNull("Must emit unmapped_accounts warning", summary.alerts.find { it.id == "unmapped_accounts" })
    }

    @Test
    fun negativeAndReversedBalances_triggerProperAlertsAndRatios() {
        val rows = listOf(
            // Reversed cash (credit balance)
            TrialBalanceRow("1", "1101", "Cash", 0.0, 20_000.0, category = AccountCategory.CURRENT_ASSETS, isCashAccount = true),
            // Current liabilities > current assets => low current ratio & high leverage
            TrialBalanceRow("2", "2101", "Suppliers", 0.0, 120_000.0, category = AccountCategory.CURRENT_LIABILITIES),
            // Small positive fixed asset so totalAssets is positive for debt ratio check
            TrialBalanceRow("3", "1201", "Equipment", 100_000.0, 0.0, category = AccountCategory.NON_CURRENT_ASSETS),
            // Heavy loss causing negative equity
            TrialBalanceRow("4", "3101", "Capital", 0.0, 20_000.0, category = AccountCategory.EQUITY),
            TrialBalanceRow("5", "4101", "Sales", 0.0, 10_000.0, category = AccountCategory.REVENUE),
            TrialBalanceRow("6", "6101", "Rent", 70_000.0, 0.0, category = AccountCategory.OPERATING_EXPENSES)
        )
        val summary = AccountingEngine.analyze(rows)

        assertTrue("Total debit/credit balanced", summary.isTrialBalanced)
        assertEquals(-60_000.0, summary.netProfit, 0.001)
        assertEquals(-40_000.0, summary.totalEquityWithProfit, 0.001)
        assertNotNull("Reversed balance alert required for Cash", summary.alerts.find { it.id == "reversed_1101" })
        assertNotNull("Low liquidity alert required", summary.alerts.find { it.id == "low_liquidity" })
        assertNotNull("Negative equity alert required", summary.alerts.find { it.id == "negative_equity" })
        assertNotNull("High debt ratio alert required", summary.alerts.find { it.id == "high_leverage" })
        assertNull("Without previous period, cash flow estimate must be null", summary.cashFlowEstimate)
    }

    @Test
    fun internalPrecision_isPreservedBeforeDisplayRounding() {
        val rows = listOf(
            TrialBalanceRow("1", "4101", "Rev A", 0.0, 0.1, category = AccountCategory.REVENUE),
            TrialBalanceRow("2", "4102", "Rev B", 0.0, 0.2, category = AccountCategory.REVENUE),
            TrialBalanceRow("3", "1101", "Cash", 0.3, 0.0, category = AccountCategory.CURRENT_ASSETS)
        )
        val summary = AccountingEngine.analyze(rows)
        assertTrue("Tolerance handles binary float sum 0.1 + 0.2", summary.isTrialBalanced)
        assertEquals(0.3, summary.revenue, 1e-9)
        assertEquals("0.30", NumberFormatters.formatMoney(summary.revenue, NumeralSystem.WESTERN))
    }

    @Test
    fun numberParser_handlesArabicDigitsAndParentheses() {
        assertEquals(1234.56, TrialBalanceParser.parseNumber("١٬٢٣٤٫٥٦")!!, 0.001)
        assertEquals(-5000.0, TrialBalanceParser.parseNumber("(5,000.00)")!!, 0.001)
        assertEquals(25000.0, TrialBalanceParser.parseNumber("25,000 ر.س")!!, 0.001)
    }

    @Test
    fun formatter_supportsWesternAndArabicIndicNumeralsAcrossFormats() {
        assertEquals("1,234.56", NumberFormatters.formatMoney(1234.56, NumeralSystem.WESTERN))
        assertEquals("١٬٢٣٤٫٥٦", NumberFormatters.formatMoney(1234.56, NumeralSystem.ARABIC_INDIC))
        assertEquals("-45.50", NumberFormatters.formatMoney(-45.5, NumeralSystem.WESTERN))
        assertEquals("-٤٥٫٥٠", NumberFormatters.formatMoney(-45.5, NumeralSystem.ARABIC_INDIC))
        assertEquals("+12.3%", NumberFormatters.formatPercent(12.34, NumeralSystem.WESTERN, showSign = true))
        assertEquals("+١٢٫٣%", NumberFormatters.formatPercent(12.34, NumeralSystem.ARABIC_INDIC, showSign = true))
        assertEquals("2.50x", NumberFormatters.formatRatio(2.5, NumeralSystem.WESTERN))
        assertEquals("٢٫٥٠x", NumberFormatters.formatRatio(2.5, NumeralSystem.ARABIC_INDIC))
        assertEquals("—", NumberFormatters.formatPercent(null, NumeralSystem.WESTERN))
        assertEquals("—", NumberFormatters.formatRatio(null, NumeralSystem.ARABIC_INDIC))
    }

    @Test
    fun contraAssetAccounts_doNotTriggerReversedBalanceAlert() {
        val rows = listOf(
            TrialBalanceRow("1", "1201", "المباني والمعدات", 500_000.0, 0.0, category = AccountCategory.NON_CURRENT_ASSETS),
            TrialBalanceRow("2", "1202", "مجمع إهلاك المعدات", 0.0, 120_000.0, category = AccountCategory.NON_CURRENT_ASSETS),
            TrialBalanceRow("3", "1203", "مجمّع الإهلاك المتراكم للمباني", 0.0, 80_000.0, category = AccountCategory.NON_CURRENT_ASSETS),
            TrialBalanceRow("4", "1204", "Accumulated Depreciation - Vehicles", 0.0, 45_000.0, category = AccountCategory.NON_CURRENT_ASSETS),
            TrialBalanceRow("5", "1205", "مجمع إطفاء أصول غير ملموسة", 0.0, 15_000.0, category = AccountCategory.NON_CURRENT_ASSETS),
            TrialBalanceRow("6", "CONTRA-1", "Contra Asset - Equipment", 0.0, 10_000.0, category = AccountCategory.NON_CURRENT_ASSETS),
            // Regular non-contra asset with unexpected credit balance must STILL raise alert
            TrialBalanceRow("7", "1209", "معدات مكتبية", 0.0, 5_000.0, category = AccountCategory.NON_CURRENT_ASSETS),
            TrialBalanceRow("8", "3101", "رأس المال", 0.0, 225_000.0, category = AccountCategory.EQUITY)
        )
        val summary = AccountingEngine.analyze(rows)

        assertTrue("Trial balance balanced", summary.isTrialBalanced)
        assertNull("Accumulated depreciation Arabic must be ignored", summary.alerts.find { it.id == "reversed_1202" })
        assertNull("Accumulated depreciation with shadda must be ignored", summary.alerts.find { it.id == "reversed_1203" })
        assertNull("Accumulated depreciation English must be ignored", summary.alerts.find { it.id == "reversed_1204" })
        assertNull("Accumulated amortization Arabic must be ignored", summary.alerts.find { it.id == "reversed_1205" })
        assertNull("Contra Asset label/code must be ignored", summary.alerts.find { it.id == "reversed_CONTRA-1" })
        assertNotNull("Regular reversed asset must still trigger alert", summary.alerts.find { it.id == "reversed_1209" })
    }

    @Test
    fun invalidImportedNumber_isRejectedWithRowAccountAndColumnDetails() {
        val result = TrialBalanceParser.parseCsvOrText(
            "رمز الحساب,اسم الحساب,مدين,دائن\n1101,النقدية بالصندوق,12O.50,0",
            "invalid.csv"
        )

        assertTrue("Invalid numeric data must reject the whole import", result is com.example.data.ParseResult.Error)
        val error = result as com.example.data.ParseResult.Error
        assertEquals(1, error.issues.size)
        assertEquals(2, error.issues.single().rowNumber)
        assertEquals("النقدية بالصندوق", error.issues.single().accountName)
        assertEquals("مدين", error.issues.single().columnName)
        assertTrue(error.messageAr.contains("الصف 2"))
    }

    @Test
    fun numberParser_supportsYemeniRiyalAndRejectsMalformedGrouping() {
        assertEquals(1_200.0, TrialBalanceParser.parseNumber("1,200 YER")!!, 0.001)
        assertEquals(1_200.0, TrialBalanceParser.parseNumber("1,200 ر.ي")!!, 0.001)
        assertEquals(1_200.0, TrialBalanceParser.parseNumber("١٬٢٠٠ ريال يمني")!!, 0.001)
        assertNull("Letters inside a number must not silently become zero", TrialBalanceParser.parseNumber("12O.50"))
        assertNull("Malformed thousands separators must be rejected", TrialBalanceParser.parseNumber("1,2,3"))
    }

    @Test
    fun parser_refusesUnrecognizedColumnLayoutInsteadOfGuessing() {
        val result = TrialBalanceParser.parseCsvOrText(
            "Account,Amount,Dr/Cr\nCash,100,0",
            "ambiguous.csv"
        )
        assertTrue(result is com.example.data.ParseResult.Error)
    }

    @Test
    fun parser_rejectsAccountCodeHeaderWhenAccountNameColumnIsMissing() {
        val result = TrialBalanceParser.parseCsvOrText(
            "رقم الحساب,مدين,دائن\n1101,100,0",
            "missing-name.csv"
        )
        assertTrue(result is com.example.data.ParseResult.Error)
    }

    @Test
    fun parser_reportsSuccessfulAccountCountReconciliation() {
        val result = TrialBalanceParser.parseCsvOrText(SampleTrialBalance.sampleCsvText(), "sample.csv")
        assertTrue(result is com.example.data.ParseResult.Success)
        val success = result as com.example.data.ParseResult.Success
        assertEquals(success.sourceAccountCount, success.importedAccountCount)
        assertEquals(success.rows.size, success.importedAccountCount)
    }

    @Test
    fun autoMapping_specificExceptionsPrecedeGenericKeywords() {
        assertEquals(
            AccountCategory.CURRENT_LIABILITIES,
            TrialBalanceParser.autoMapCategory("2101", "Bank Overdraft")
        )
        assertEquals(
            AccountCategory.CURRENT_LIABILITIES,
            TrialBalanceParser.autoMapCategory("2102", "Short-term Loan")
        )
        assertEquals(
            AccountCategory.OTHER_EXPENSES,
            TrialBalanceParser.autoMapCategory("7101", "Income Tax Expense")
        )
        assertEquals(
            AccountCategory.OTHER_EXPENSES,
            TrialBalanceParser.autoMapCategory("7102", "مصروف ضريبة الدخل")
        )
        assertEquals(
            AccountCategory.UNMAPPED,
            TrialBalanceParser.autoMapCategory("9999", "Miscellaneous account")
        )
    }

 
    @Test
    fun accountingEngine_rejectsNaNAndInfinityWithAccountAndColumnDetails() {
        val rows = listOf(
            TrialBalanceRow("1", "1101", "نقدية الصندوق", Double.NaN, 0.0, category = AccountCategory.CURRENT_ASSETS),
            TrialBalanceRow("2", "1102", "البنك", 0.0, Double.POSITIVE_INFINITY, category = AccountCategory.CURRENT_ASSETS)
        )
        val error = try {
            AccountingEngine.analyze(rows)
            null
        } catch (e: com.example.data.AccountingValidationException) {
            e
        }
        assertNotNull("Non-finite amounts must be rejected before calculation", error)
        assertTrue(error!!.issues.any { it.contains("1101") && it.contains("مدين الفترة الحالية") && it.contains("NaN") })
        assertTrue(error.issues.any { it.contains("1102") && it.contains("دائن الفترة الحالية") && it.contains("Infinity") })
    }

    @Test
    fun accountingEngine_rejectsNegativeAmountsInsteadOfTreatingThemAsOppositeSide() {
        val rows = listOf(
            TrialBalanceRow("1", "1101", "Cash", -10.0, 0.0, category = AccountCategory.CURRENT_ASSETS)
        )
        val error = try {
            AccountingEngine.analyze(rows)
            null
        } catch (e: com.example.data.AccountingValidationException) {
            e
        }
        assertNotNull(error)
        assertTrue(error!!.issues.single().contains("الصف 1"))
        assertTrue(error.issues.single().contains("1101"))
        assertTrue(error.issues.single().contains("مدين الفترة الحالية"))
    }

    @Test
    fun accountingEngine_rejectsDuplicateAccountCodesCaseInsensitively() {
        val rows = listOf(
            TrialBalanceRow("1", "ABC", "Cash", 1.0, 0.0, category = AccountCategory.CURRENT_ASSETS),
            TrialBalanceRow("2", " abc ", "Bank", 0.0, 1.0, category = AccountCategory.CURRENT_ASSETS)
        )
        val error = try {
            AccountingEngine.analyze(rows)
            null
        } catch (e: com.example.data.AccountingValidationException) {
            e
        }
        assertNotNull(error)
        assertTrue(error!!.issues.any { it.contains("ABC") && it.contains("الصف 2") && it.contains("الصف 1") })
    }

    @Test
    fun endOfServiceProvisionIsNotMistakenForContraAsset() {
        val rows = listOf(
            TrialBalanceRow("1", "2101", "مخصص مكافأة نهاية الخدمة", 25_000.0, 0.0, category = AccountCategory.NON_CURRENT_LIABILITIES),
            TrialBalanceRow("2", "3101", "رأس المال", 0.0, 25_000.0, category = AccountCategory.EQUITY)
        )
        val summary = AccountingEngine.analyze(rows)
        assertNotNull(
            "A debit balance in an end-of-service liability must be reviewed",
            summary.alerts.find { it.id == "reversed_2101" }
        )
    }

    @Test
    fun contraAssetDetectionRequiresAnAssetCategoryAndSpecificDescription() {
        val rows = listOf(
            TrialBalanceRow("1", "1201", "مجمع إهلاك المعدات", 0.0, 20_000.0, category = AccountCategory.NON_CURRENT_ASSETS),
            TrialBalanceRow("2", "2101", "مخصص هبوط قيمة التزام", 10_000.0, 0.0, category = AccountCategory.CURRENT_LIABILITIES)
        )
        val summary = AccountingEngine.analyze(rows)
        assertNull(summary.alerts.find { it.id == "reversed_1201" })
        assertNotNull(summary.alerts.find { it.id == "reversed_2101" })
    }

    @Test
    fun cashDetectionRequiresAnExplicitCashOrQualifiedDepositDescription() {
        assertTrue(TrialBalanceParser.detectCashAccount("1101", "نقدية بالصندوق", AccountCategory.CURRENT_ASSETS))
        assertTrue(TrialBalanceParser.detectCashAccount("1102", "Current Bank Account", AccountCategory.CURRENT_ASSETS))
        assertTrue(TrialBalanceParser.detectCashAccount("1103", "وديعة تحت الطلب", AccountCategory.CURRENT_ASSETS))
        assertFalse(TrialBalanceParser.detectCashAccount("1104", "ودائع", AccountCategory.CURRENT_ASSETS))
        assertFalse(TrialBalanceParser.detectCashAccount("1105", "البنك", AccountCategory.CURRENT_ASSETS))
        assertFalse(TrialBalanceParser.detectCashAccount("2101", "نقدية بالصندوق", AccountCategory.CURRENT_LIABILITIES))
    }

    @Test
    fun estimatedCashFlowIsExplicitlyDisclosedAsNotACompleteIas7Statement() {
        val summary = AccountingEngine.analyze(SampleTrialBalance.loadBalancedSample())
        val alert = summary.alerts.find { it.id == "cash_flow_estimated_ias7" }
        assertNotNull(alert)
        assertTrue(alert!!.messageAr.contains("IAS 7"))
        assertTrue(alert.messageAr.contains("قيود اليومية"))
    }


}
