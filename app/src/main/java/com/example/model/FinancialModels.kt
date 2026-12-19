package com.example.model

enum class AppLanguage {
    AR, EN
}

enum class NumeralSystem {
    WESTERN, ARABIC_INDIC
}

enum class AccountCategory(
    val normalNature: BalanceNature,
    val labelAr: String,
    val labelEn: String,
    val shortAr: String,
    val shortEn: String,
    val isBalanceSheet: Boolean
) {
    CURRENT_ASSETS(
        normalNature = BalanceNature.DEBIT,
        labelAr = "أصول متداولة",
        labelEn = "Current Assets",
        shortAr = "أصول متداولة",
        shortEn = "Curr. Assets",
        isBalanceSheet = true
    ),
    NON_CURRENT_ASSETS(
        normalNature = BalanceNature.DEBIT,
        labelAr = "أصول غير متداولة",
        labelEn = "Non-Current Assets",
        shortAr = "أصول ثابتة",
        shortEn = "Non-Curr. Assets",
        isBalanceSheet = true
    ),
    CURRENT_LIABILITIES(
        normalNature = BalanceNature.CREDIT,
        labelAr = "التزامات متداولة",
        labelEn = "Current Liabilities",
        shortAr = "التزامات متداولة",
        shortEn = "Curr. Liab.",
        isBalanceSheet = true
    ),
    NON_CURRENT_LIABILITIES(
        normalNature = BalanceNature.CREDIT,
        labelAr = "التزامات غير متداولة",
        labelEn = "Non-Current Liabilities",
        shortAr = "التزامات طويلة",
        shortEn = "Non-Curr. Liab.",
        isBalanceSheet = true
    ),
    EQUITY(
        normalNature = BalanceNature.CREDIT,
        labelAr = "حقوق الملكية",
        labelEn = "Equity",
        shortAr = "حقوق ملكية",
        shortEn = "Equity",
        isBalanceSheet = true
    ),
    REVENUE(
        normalNature = BalanceNature.CREDIT,
        labelAr = "الإيرادات",
        labelEn = "Revenue",
        shortAr = "إيرادات",
        shortEn = "Revenue",
        isBalanceSheet = false
    ),
    COST_OF_SALES(
        normalNature = BalanceNature.DEBIT,
        labelAr = "تكلفة المبيعات",
        labelEn = "Cost of Sales",
        shortAr = "تكلفة مبيعات",
        shortEn = "COGS",
        isBalanceSheet = false
    ),
    OPERATING_EXPENSES(
        normalNature = BalanceNature.DEBIT,
        labelAr = "المصروفات التشغيلية",
        labelEn = "Operating Expenses",
        shortAr = "تشغيلية",
        shortEn = "OpEx",
        isBalanceSheet = false
    ),
    OTHER_EXPENSES(
        normalNature = BalanceNature.DEBIT,
        labelAr = "مصروفات أخرى",
        labelEn = "Other Expenses",
        shortAr = "أخرى",
        shortEn = "Other Exp.",
        isBalanceSheet = false
    ),
    UNMAPPED(
        normalNature = BalanceNature.DEBIT,
        labelAr = "غير مصنف",
        labelEn = "Unmapped",
        shortAr = "غير مصنف",
        shortEn = "Unmapped",
        isBalanceSheet = false
    );

    fun label(lang: AppLanguage): String = if (lang == AppLanguage.AR) labelAr else labelEn
    fun shortLabel(lang: AppLanguage): String = if (lang == AppLanguage.AR) shortAr else shortEn
}

enum class BalanceNature {
    DEBIT, CREDIT
}

enum class AlertSeverity {
    ERROR, WARNING, INFO
}

data class TrialBalanceRow(
    val id: String,
    val code: String,
    val name: String,
    val debit: Double,
    val credit: Double,
    val prevDebit: Double = 0.0,
    val prevCredit: Double = 0.0,
    val hasPrevious: Boolean = false,
    val category: AccountCategory = AccountCategory.UNMAPPED,
    val isCashAccount: Boolean = false,
    val isManuallyClassified: Boolean = false
) {
    val netDebit: Double get() = debit - credit
    val netCredit: Double get() = credit - debit
    val prevNetDebit: Double get() = prevDebit - prevCredit
    val prevNetCredit: Double get() = prevCredit - prevDebit

    fun naturalBalance(): Double =
        if (category.normalNature == BalanceNature.DEBIT) netDebit else netCredit

    fun previousNaturalBalance(): Double =
        if (category.normalNature == BalanceNature.DEBIT) prevNetDebit else prevNetCredit
}

data class SmartAlert(
    val id: String,
    val severity: AlertSeverity,
    val titleAr: String,
    val titleEn: String,
    val messageAr: String,
    val messageEn: String,
    val accountCode: String? = null
) {
    fun title(lang: AppLanguage): String = if (lang == AppLanguage.AR) titleAr else titleEn
    fun message(lang: AppLanguage): String = if (lang == AppLanguage.AR) messageAr else messageEn
}

data class VarianceItem(
    val code: String,
    val name: String,
    val category: AccountCategory,
    val currentAmount: Double,
    val previousAmount: Double,
    val changeAmount: Double,
    val changePercent: Double?
)

data class CashFlowEstimate(
    val operatingCashFlow: Double,
    val investingCashFlow: Double,
    val financingCashFlow: Double,
    val netCashChange: Double,
    val openingCash: Double,
    val estimatedClosingCash: Double,
    val actualClosingCash: Double,
    val discrepancy: Double,
    val workingCapitalChange: Double
)

data class ReportSettings(
    val companyName: String = "شركة النور للتجارة والتقنية",
    val reportTitle: String = "التقرير المالي التحليلي",
    val reportDate: String = "2026-12-31",
    val currencyLabel: String = "ر.س",
    val brandColorHex: Long = 0xFF0F5132L,
    val language: AppLanguage = AppLanguage.AR,
    val numeralSystem: NumeralSystem = NumeralSystem.WESTERN,
    val logoUri: String? = null,
    val isDarkMode: Boolean? = null
)

data class FinancialSummary(
    val totalDebit: Double,
    val totalCredit: Double,
    val trialBalanceDiff: Double,
    val isTrialBalanced: Boolean,
    val hasPreviousPeriod: Boolean,
    val hasCashAccounts: Boolean,
    val unmappedCount: Int,

    // Balance Sheet
    val currentAssets: Double,
    val nonCurrentAssets: Double,
    val totalAssets: Double,
    val currentLiabilities: Double,
    val nonCurrentLiabilities: Double,
    val totalLiabilities: Double,
    val baseEquity: Double,
    val totalEquityWithProfit: Double,
    val totalLiabilitiesAndEquity: Double,
    val balanceSheetDiff: Double,
    val isBalanceSheetBalanced: Boolean,

    // Previous Period Comparisons (when hasPreviousPeriod == true)
    val prevCurrentAssets: Double,
    val prevNonCurrentAssets: Double,
    val prevTotalAssets: Double,
    val prevCurrentLiabilities: Double,
    val prevNonCurrentLiabilities: Double,
    val prevTotalLiabilities: Double,
    val prevBaseEquity: Double,
    val prevRevenue: Double,
    val prevCostOfSales: Double,
    val prevOperatingExpenses: Double,
    val prevOtherExpenses: Double,
    val prevNetProfit: Double,

    // Income Statement
    val revenue: Double,
    val costOfSales: Double,
    val grossProfit: Double,
    val operatingExpenses: Double,
    val operatingProfit: Double,
    val otherExpenses: Double,
    val netProfit: Double,

    // KPIs
    val grossProfitMargin: Double?,
    val netProfitMargin: Double?,
    val currentRatio: Double?,
    val debtRatio: Double?,

    // Grouped rows
    val rowsByCategory: Map<AccountCategory, List<TrialBalanceRow>>,
    val cashFlowEstimate: CashFlowEstimate?,
    val varianceItems: List<VarianceItem>,
    val alerts: List<SmartAlert>
)
