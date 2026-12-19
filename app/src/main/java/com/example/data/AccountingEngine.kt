package com.example.data

import com.example.model.AccountCategory
import com.example.model.AlertSeverity
import com.example.model.BalanceNature
import com.example.model.CashFlowEstimate
import com.example.model.FinancialSummary
import com.example.model.SmartAlert
import com.example.model.TrialBalanceRow
import com.example.model.VarianceItem
import java.util.Locale
import kotlin.math.abs

object AccountingEngine {

    private const val BALANCE_TOLERANCE = 0.01

    fun analyze(rows: List<TrialBalanceRow>): FinancialSummary {
        val totalDebit = rows.sumOf { it.debit }
        val totalCredit = rows.sumOf { it.credit }
        val trialBalanceDiff = totalDebit - totalCredit
        val isTrialBalanced = abs(trialBalanceDiff) <= BALANCE_TOLERANCE

        val hasPreviousPeriod = rows.any { it.hasPrevious && (abs(it.prevDebit) > 0.0 || abs(it.prevCredit) > 0.0) }
        val unmappedCount = rows.count { it.category == AccountCategory.UNMAPPED }
        val rowsByCategory = rows.groupBy { it.category }

        fun sumNatural(cat: AccountCategory): Double =
            rowsByCategory[cat]?.sumOf { it.naturalBalance() } ?: 0.0

        fun sumPrevNatural(cat: AccountCategory): Double =
            rowsByCategory[cat]?.sumOf { it.previousNaturalBalance() } ?: 0.0

        val currentAssets = sumNatural(AccountCategory.CURRENT_ASSETS)
        val nonCurrentAssets = sumNatural(AccountCategory.NON_CURRENT_ASSETS)
        val totalAssets = currentAssets + nonCurrentAssets

        val currentLiabilities = sumNatural(AccountCategory.CURRENT_LIABILITIES)
        val nonCurrentLiabilities = sumNatural(AccountCategory.NON_CURRENT_LIABILITIES)
        val totalLiabilities = currentLiabilities + nonCurrentLiabilities

        val baseEquity = sumNatural(AccountCategory.EQUITY)

        val revenue = sumNatural(AccountCategory.REVENUE)
        val costOfSales = sumNatural(AccountCategory.COST_OF_SALES)
        val grossProfit = revenue - costOfSales
        val operatingExpenses = sumNatural(AccountCategory.OPERATING_EXPENSES)
        val operatingProfit = grossProfit - operatingExpenses
        val otherExpenses = sumNatural(AccountCategory.OTHER_EXPENSES)
        val netProfit = operatingProfit - otherExpenses

        val totalEquityWithProfit = baseEquity + netProfit
        val totalLiabilitiesAndEquity = totalLiabilities + totalEquityWithProfit
        val balanceSheetDiff = totalAssets - totalLiabilitiesAndEquity
        val isBalanceSheetBalanced = abs(balanceSheetDiff) <= BALANCE_TOLERANCE

        // Previous period totals
        val prevCurrentAssets = sumPrevNatural(AccountCategory.CURRENT_ASSETS)
        val prevNonCurrentAssets = sumPrevNatural(AccountCategory.NON_CURRENT_ASSETS)
        val prevTotalAssets = prevCurrentAssets + prevNonCurrentAssets
        val prevCurrentLiabilities = sumPrevNatural(AccountCategory.CURRENT_LIABILITIES)
        val prevNonCurrentLiabilities = sumPrevNatural(AccountCategory.NON_CURRENT_LIABILITIES)
        val prevTotalLiabilities = prevCurrentLiabilities + prevNonCurrentLiabilities
        val prevBaseEquity = sumPrevNatural(AccountCategory.EQUITY)
        val prevRevenue = sumPrevNatural(AccountCategory.REVENUE)
        val prevCostOfSales = sumPrevNatural(AccountCategory.COST_OF_SALES)
        val prevOperatingExpenses = sumPrevNatural(AccountCategory.OPERATING_EXPENSES)
        val prevOtherExpenses = sumPrevNatural(AccountCategory.OTHER_EXPENSES)
        val prevNetProfit = prevRevenue - prevCostOfSales - prevOperatingExpenses - prevOtherExpenses

        // KPIs
        val grossMargin = if (revenue > 0.001) (grossProfit / revenue) * 100.0 else null
        val netMargin = if (revenue > 0.001) (netProfit / revenue) * 100.0 else null
        val currentRatio = if (currentLiabilities > 0.001) currentAssets / currentLiabilities else null
        val debtRatio = if (totalAssets > 0.001) (totalLiabilities / totalAssets) * 100.0 else null

        // Estimated Cash Flow (indirect analytical approximation)
        val cashRows = rows.filter { it.isCashAccount && it.category == AccountCategory.CURRENT_ASSETS }
        val hasCashAccounts = cashRows.isNotEmpty()
        val cashFlowEstimate = if (hasPreviousPeriod && hasCashAccounts) {
            val openingCash = cashRows.sumOf { it.prevNetDebit }
            val actualClosingCash = cashRows.sumOf { it.netDebit }

            val nonCashCurrentAssetsCurr = currentAssets - actualClosingCash
            val nonCashCurrentAssetsPrev = prevCurrentAssets - openingCash

            // Increase in non-cash current assets decreases cash; increase in current liabilities increases cash
            val workingCapitalCashEffect =
                (nonCashCurrentAssetsPrev - nonCashCurrentAssetsCurr) +
                    (currentLiabilities - prevCurrentLiabilities)

            // Add back non-cash depreciation if identifiable in accumulated depreciation delta
            val depreciationRows = rows.filter {
                it.category == AccountCategory.NON_CURRENT_ASSETS &&
                    (it.name.contains("إهلاك") || it.name.contains("اهلاك") || it.name.contains("depreciation", ignoreCase = true))
            }
            val accumDepChange = depreciationRows.sumOf { it.netCredit - it.prevNetCredit }.coerceAtLeast(0.0)

            // Operating CF = Net Profit + Non-cash Depr + Working Capital changes
            val operatingCF = netProfit + accumDepChange + workingCapitalCashEffect

            // Investing CF = -(Change in Gross Non-Current Assets excluding accum depr)
            val grossNcaCurr = nonCurrentAssets + depreciationRows.sumOf { it.netCredit }
            val grossNcaPrev = prevNonCurrentAssets + depreciationRows.sumOf { it.prevNetCredit }
            val investingCF = -(grossNcaCurr - grossNcaPrev)

            // Financing CF = Change in Non-Current Liabilities + Change in Base Equity
            val financingCF = (nonCurrentLiabilities - prevNonCurrentLiabilities) + (baseEquity - prevBaseEquity)

            val netChange = operatingCF + investingCF + financingCF
            val estimatedClosing = openingCash + netChange
            CashFlowEstimate(
                operatingCashFlow = operatingCF,
                investingCashFlow = investingCF,
                financingCashFlow = financingCF,
                netCashChange = netChange,
                openingCash = openingCash,
                estimatedClosingCash = estimatedClosing,
                actualClosingCash = actualClosingCash,
                discrepancy = actualClosingCash - estimatedClosing,
                workingCapitalChange = workingCapitalCashEffect
            )
        } else {
            null
        }

        // Variance table
        val varianceItems = if (hasPreviousPeriod) {
            rows.map { row ->
                val curr = row.naturalBalance()
                val prev = row.previousNaturalBalance()
                val diff = curr - prev
                val pct = if (abs(prev) > 0.001) (diff / abs(prev)) * 100.0 else null
                VarianceItem(
                    code = row.code,
                    name = row.name,
                    category = row.category,
                    currentAmount = curr,
                    previousAmount = prev,
                    changeAmount = diff,
                    changePercent = pct
                )
            }.sortedByDescending { abs(it.changeAmount) }
        } else {
            emptyList()
        }

        // Smart Alerts Engine
        val alerts = buildSmartAlerts(
            rows = rows,
            isTrialBalanced = isTrialBalanced,
            trialBalanceDiff = trialBalanceDiff,
            unmappedCount = unmappedCount,
            currentRatio = currentRatio,
            totalEquityWithProfit = totalEquityWithProfit,
            debtRatio = debtRatio,
            varianceItems = varianceItems
        )

        return FinancialSummary(
            totalDebit = totalDebit,
            totalCredit = totalCredit,
            trialBalanceDiff = trialBalanceDiff,
            isTrialBalanced = isTrialBalanced,
            hasPreviousPeriod = hasPreviousPeriod,
            hasCashAccounts = hasCashAccounts,
            unmappedCount = unmappedCount,
            currentAssets = currentAssets,
            nonCurrentAssets = nonCurrentAssets,
            totalAssets = totalAssets,
            currentLiabilities = currentLiabilities,
            nonCurrentLiabilities = nonCurrentLiabilities,
            totalLiabilities = totalLiabilities,
            baseEquity = baseEquity,
            totalEquityWithProfit = totalEquityWithProfit,
            totalLiabilitiesAndEquity = totalLiabilitiesAndEquity,
            balanceSheetDiff = balanceSheetDiff,
            isBalanceSheetBalanced = isBalanceSheetBalanced,
            prevCurrentAssets = prevCurrentAssets,
            prevNonCurrentAssets = prevNonCurrentAssets,
            prevTotalAssets = prevTotalAssets,
            prevCurrentLiabilities = prevCurrentLiabilities,
            prevNonCurrentLiabilities = prevNonCurrentLiabilities,
            prevTotalLiabilities = prevTotalLiabilities,
            prevBaseEquity = prevBaseEquity,
            prevRevenue = prevRevenue,
            prevCostOfSales = prevCostOfSales,
            prevOperatingExpenses = prevOperatingExpenses,
            prevOtherExpenses = prevOtherExpenses,
            prevNetProfit = prevNetProfit,
            revenue = revenue,
            costOfSales = costOfSales,
            grossProfit = grossProfit,
            operatingExpenses = operatingExpenses,
            operatingProfit = operatingProfit,
            otherExpenses = otherExpenses,
            netProfit = netProfit,
            grossProfitMargin = grossMargin,
            netProfitMargin = netMargin,
            currentRatio = currentRatio,
            debtRatio = debtRatio,
            rowsByCategory = rowsByCategory,
            cashFlowEstimate = cashFlowEstimate,
            varianceItems = varianceItems,
            alerts = alerts
        )
    }

    private fun buildSmartAlerts(
        rows: List<TrialBalanceRow>,
        isTrialBalanced: Boolean,
        trialBalanceDiff: Double,
        unmappedCount: Int,
        currentRatio: Double?,
        totalEquityWithProfit: Double,
        debtRatio: Double?,
        varianceItems: List<VarianceItem>
    ): List<SmartAlert> {
        val alerts = mutableListOf<SmartAlert>()

        if (!isTrialBalanced) {
            alerts.add(
                SmartAlert(
                    id = "tb_unbalanced",
                    severity = AlertSeverity.ERROR,
                    titleAr = "ميزان المراجعة غير متوازن",
                    titleEn = "Trial Balance Imbalance",
                    messageAr = "يوجد فرق قدره ${String.format(Locale.US, "%.2f", abs(trialBalanceDiff))} بين إجمالي المدين وإجمالي الدائن. راجع القيود قبل اعتماد القوائم.",
                    messageEn = "There is a difference of ${String.format(Locale.US, "%.2f", abs(trialBalanceDiff))} between total debit and credit. Review entries before finalizing."
                )
            )
        }

        if (unmappedCount > 0) {
            alerts.add(
                SmartAlert(
                    id = "unmapped_accounts",
                    severity = AlertSeverity.WARNING,
                    titleAr = "حسابات غير مصنفة ($unmappedCount)",
                    titleEn = "Unmapped Accounts ($unmappedCount)",
                    messageAr = "توجد $unmappedCount حسابات لم يتم تصنيفها بعد؛ لن تدخل ضمن القوائم المالية حتى يتم تعيينها.",
                    messageEn = "$unmappedCount account(s) are unmapped and excluded from financial statements until classified."
                )
            )
        }

        // Reversed balance nature (ignoring contra-assets such as accumulated depreciation / amortization)
        for (row in rows) {
            if (row.category == AccountCategory.UNMAPPED) continue
            if (isContraAssetAccount(row)) continue

            val natural = row.naturalBalance()
            if (natural < -1.0) {
                val expectedAr = if (row.category.normalNature == BalanceNature.DEBIT) "مدين" else "دائن"
                val expectedEn = if (row.category.normalNature == BalanceNature.DEBIT) "Debit" else "Credit"
                alerts.add(
                    SmartAlert(
                        id = "reversed_${row.code}",
                        severity = AlertSeverity.WARNING,
                        titleAr = "انعكاس طبيعة الرصيد: ${row.name}",
                        titleEn = "Reversed Balance: ${row.name}",
                        messageAr = "طبيعة حساب (${row.code}) يفترض أن تكون ($expectedAr)، لكنه يظهر برصيد معاكس.",
                        messageEn = "Account (${row.code}) normally carries a $expectedEn balance, but shows a reversed balance.",
                        accountCode = row.code
                    )
                )
            }
        }

        if (currentRatio != null && currentRatio < 1.0) {
            alerts.add(
                SmartAlert(
                    id = "low_liquidity",
                    severity = AlertSeverity.WARNING,
                    titleAr = "انخفاض نسبة التداول",
                    titleEn = "Low Liquidity Ratio",
                    messageAr = "نسبة التداول (${String.format(Locale.US, "%.2f", currentRatio)}x) أقل من 1.0، مما قد يشير لضغط على السيولة قصيرة الأجل.",
                    messageEn = "Current ratio (${String.format(Locale.US, "%.2f", currentRatio)}x) is below 1.0x, indicating potential short-term liquidity pressure."
                )
            )
        }

        if (totalEquityWithProfit < 0.0) {
            alerts.add(
                SmartAlert(
                    id = "negative_equity",
                    severity = AlertSeverity.ERROR,
                    titleAr = "حقوق ملكية سالبة",
                    titleEn = "Negative Equity",
                    messageAr = "إجمالي حقوق الملكية بعد احتساب صافي الفترة سالب، مما يستدعي مراجعة الملاءة المالية.",
                    messageEn = "Total equity including net profit/loss is negative, indicating solvency risk."
                )
            )
        }

        if (debtRatio != null && debtRatio > 70.0) {
            alerts.add(
                SmartAlert(
                    id = "high_leverage",
                    severity = AlertSeverity.WARNING,
                    titleAr = "ارتفاع نسبة المديونية",
                    titleEn = "High Debt Ratio",
                    messageAr = "نسبة المديونية (${String.format(Locale.US, "%.1f", debtRatio)}%) تتجاوز 70% من إجمالي الأصول.",
                    messageEn = "Debt ratio (${String.format(Locale.US, "%.1f", debtRatio)}%) exceeds 70% of total assets."
                )
            )
        }

        // Large period jumps (top 3 only to avoid clutter)
        val bigJumps = varianceItems
            .filter { item ->
                val pct = item.changePercent ?: return@filter false
                abs(pct) >= 35.0 && abs(item.changeAmount) >= 20_000.0
            }
            .take(3)

        for (jump in bigJumps) {
            val pct = jump.changePercent ?: 0.0
            val dirAr = if (jump.changeAmount > 0) "ارتفاع" else "انخفاض"
            val dirEn = if (jump.changeAmount > 0) "increased" else "decreased"
            alerts.add(
                SmartAlert(
                    id = "jump_${jump.code}",
                    severity = AlertSeverity.INFO,
                    titleAr = "$dirAr ملحوظ في: ${jump.name}",
                    titleEn = "Notable Swing: ${jump.name}",
                    messageAr = "تغيّر الرصيد بنسبة ${String.format(Locale.US, "%.1f", abs(pct))}% مقارنة بالفترة السابقة.",
                    messageEn = "Balance $dirEn by ${String.format(Locale.US, "%.1f", abs(pct))}% vs the prior period.",
                    accountCode = jump.code
                )
            )
        }

        return alerts
    }

    private fun isContraAssetAccount(row: TrialBalanceRow): Boolean {
        val normName = normalizeArabicForMatch(row.name)
        val normCode = row.code.lowercase(Locale.US)
        val isAssetCategory = row.category == AccountCategory.CURRENT_ASSETS ||
            row.category == AccountCategory.NON_CURRENT_ASSETS

        val alwaysContraAr = listOf(
            "مجمع اهلاك",
            "مجمع استهلاك",
            "مجمع اطفاء",
            "مجمع استنفاذ",
            "مجمع",
            "اهلاك متراكم",
            "استهلاك متراكم",
            "اطفاء متراكم",
            "مخصص"
        )
        val assetOnlyContraAr = listOf(
            "اهلاك",
            "استهلاك",
            "هبوط",
            "م. اهلاك",
            "م.اهلاك"
        )
        val alwaysContraEn = listOf(
            "accumulated depreciation",
            "accum. depr",
            "acc. dep",
            "acc dep",
            "accumulated amortization",
            "accumulated depletion",
            "accum",
            "contra asset",
            "contra-asset",
            "contra_asset",
            "contra",
            "allowance",
            "impairment",
            "depreciation reserve"
        )

        return alwaysContraAr.any { normName.contains(it) } ||
            (isAssetCategory && assetOnlyContraAr.any { normName.contains(it) }) ||
            alwaysContraEn.any { normName.contains(it) || normCode.contains(it) }
    }

    private fun normalizeArabicForMatch(input: String): String {
        val lower = input.lowercase(Locale.US)
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            when (ch) {
                // Remove Arabic diacritics (tashkeel) and tatweel
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> continue
                // Normalize Alef variants
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                // Normalize Teh Marbuta & Alef Maksura lightly for safer matching
                'ى' -> sb.append('ي')
                else -> sb.append(ch)
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }
}
