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

class AccountingValidationException(val issues: List<String>) :
    IllegalArgumentException(issues.joinToString(separator = "\n"))


object AccountingEngine {

    private const val BALANCE_TOLERANCE = 0.01

    fun analyze(rows: List<TrialBalanceRow>): FinancialSummary {
        validateRows(rows)
        val totalDebit = rows.sumOf { it.debit }
        if (!totalDebit.isFinite()) {
            throw AccountingValidationException(listOf("تجاوز إجمالي المدين النطاق العددي المسموح؛ راجع مبالغ الحسابات."))
        }
        val totalCredit = rows.sumOf { it.credit }
        if (!totalCredit.isFinite()) {
            throw AccountingValidationException(listOf("تجاوز إجمالي الدائن النطاق العددي المسموح؛ راجع مبالغ الحسابات."))
        }
        val trialBalanceDiff = totalDebit - totalCredit
        if (!trialBalanceDiff.isFinite()) {
            throw AccountingValidationException(listOf("تعذّر احتساب فرق ميزان المراجعة بسبب تجاوز النطاق العددي."))
        }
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
            varianceItems = varianceItems,
            hasCashFlowEstimate = cashFlowEstimate != null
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
        varianceItems: List<VarianceItem>,
        hasCashFlowEstimate: Boolean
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

        if (hasCashFlowEstimate) {
            alerts.add(
                SmartAlert(
                    id = "cash_flow_estimated_ias7",
                    severity = AlertSeverity.INFO,
                    titleAr = "التدفقات النقدية تقديرية",
                    titleEn = "Estimated Cash Flows",
                    messageAr = "هذه أرقام تحليلية تقديرية مشتقة من أرصدة الميزان وليست قائمة تدفقات نقدية مكتملة وفق IAS 7؛ يلزم تحليل قيود اليومية وحركات النقدية وتصنيفها إلى أنشطة تشغيلية واستثمارية وتمويلية.",
                    messageEn = "These are analytical estimates derived from trial-balance balances, not a complete IAS 7 statement of cash flows. Journal-level cash movements and their operating, investing, and financing classifications are required."
                )
            )
        }

        // Reversed balance nature (ignoring only clearly identified contra-asset accounts).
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
        val isAssetCategory = row.category == AccountCategory.CURRENT_ASSETS ||
            row.category == AccountCategory.NON_CURRENT_ASSETS
        if (!isAssetCategory) return false

        val normName = normalizeArabicForMatch(row.name)
        val normCode = row.code.lowercase(Locale.US)

        // Specific accumulated contra-asset descriptions only. A generic "provision",
        // "allowance", "reserve", or "مجمع" is not sufficient evidence by itself.
        val explicitArabicContraTerms = listOf(
            "مجمع اهلاك",
            "مجمع استهلاك",
            "مجمع اطفاء",
            "مجمع استنفاذ",
            "اهلاك متراكم",
            "استهلاك متراكم",
            "اطفاء متراكم",
            "مخصص هبوط قيمة اصل",
            "مخصص هبوط قيمة الاصول",
            "مخصص انخفاض قيمة اصل",
            "مخصص انخفاض قيمة الاصول",
            "مخصص ديون مشكوك فيها",
            "مخصص ديون مشكوك في تحصيلها",
            "مخصص خسائر ائتمانية متوقعة",
            "مخصص انخفاض قيمة الذمم المدينة"
        )
        val explicitEnglishContraTerms = listOf(
            "accumulated depreciation",
            "accumulated amortization",
            "accumulated depletion",
            "accum. depreciation",
            "accum. depr",
            "acc. dep",
            "acc dep",
            "contra asset",
            "contra-asset",
            "contra_asset",
            "allowance for doubtful accounts",
            "allowance for doubtful debts",
            "expected credit loss allowance",
            "accumulated impairment"
        )
        val assetOnlyArabicTerms = listOf(
            "اهلاك",
            "استهلاك",
            "اطفاء",
            "هبوط قيمة اصل",
            "هبوط قيمة الاصول",
            "انخفاض قيمة اصل",
            "انخفاض قيمة الاصول"
        )
        val explicitEnglishName = explicitEnglishContraTerms.any { normName.contains(it) }
        val explicitEnglishCode = normCode.contains("contra-asset") ||
            normCode.contains("contra_asset") ||
            normCode.startsWith("contra")
        return explicitArabicContraTerms.any { normName.contains(it) } ||
            assetOnlyArabicTerms.any { normName.contains(it) } ||
            explicitEnglishName ||
            explicitEnglishCode
    }

    private fun validateRows(rows: List<TrialBalanceRow>) {
        val issues = mutableListOf<String>()
        val firstRowByCode = mutableMapOf<String, Int>()
        val firstOriginalCodeByCode = mutableMapOf<String, String>()

        rows.forEachIndexed { index, row ->
            val rowNumber = index + 1
            val displayCode = row.code.trim().ifBlank { "بدون رمز" }
            val displayName = row.name.trim().ifBlank { "بدون اسم" }
            val normalizedCode = row.code.trim().lowercase(Locale.US)

            if (normalizedCode.isBlank()) {
                issues += "الصف $rowNumber: الحساب «$displayName» لا يحتوي على رمز حساب."
            } else {
                val previousRow = firstRowByCode.putIfAbsent(normalizedCode, rowNumber)
                val firstOriginalCode = firstOriginalCodeByCode.putIfAbsent(normalizedCode, displayCode)
                if (previousRow != null) {
                    issues += "تكرار رمز الحساب «$displayCode» (مطابق للرمز الأصلي «${firstOriginalCode ?: displayCode}») للحساب «$displayName» في الصف $rowNumber؛ ظهر أولاً في الصف $previousRow."
                }
            }

            val amounts = listOf(
                "مدين الفترة الحالية" to row.debit,
                "دائن الفترة الحالية" to row.credit,
                "مدين الفترة السابقة" to row.prevDebit,
                "دائن الفترة السابقة" to row.prevCredit
            )
            amounts.forEach { (column, value) ->
                when {
                    !value.isFinite() ->
                        issues += "الصف $rowNumber، الحساب «$displayName» ($displayCode)، العمود «$column»: قيمة غير صالحة (NaN أو Infinity)."
                    value < 0.0 ->
                        issues += "الصف $rowNumber، الحساب «$displayName» ($displayCode)، العمود «$column»: الرصيد المدخل سالب؛ أدخل القيمة في عمود الطرف الصحيح."
                }
            }
        }

        if (issues.isNotEmpty()) {
            throw AccountingValidationException(issues.take(50))
        }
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
