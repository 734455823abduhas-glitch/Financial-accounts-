package com.example.data

import com.example.model.AccountCategory
import com.example.model.TrialBalanceRow

object SampleTrialBalance {

    /**
     * Balanced 20-account sample Trial Balance with both current (2026) and previous (2025) periods.
     * Totals Current: Debit = 7,175,000 | Credit = 7,175,000 (Exact balance!)
     * Totals Previous: Debit = 5,860,000 | Credit = 5,860,000 (Exact balance!)
     */
    fun loadBalancedSample(): List<TrialBalanceRow> {
        return listOf(
            // Current Assets (11xx)
            TrialBalanceRow("1", "1101", "النقدية بالصندوق والبنوك", 645_000.0, 0.0, 420_000.0, 0.0, true, AccountCategory.CURRENT_ASSETS, isCashAccount = true),
            TrialBalanceRow("2", "1102", "ودائع بنكية قصيرة الأجل", 250_000.0, 0.0, 180_000.0, 0.0, true, AccountCategory.CURRENT_ASSETS, isCashAccount = true),
            TrialBalanceRow("3", "1110", "العملاء والذمم المدينة", 580_000.0, 0.0, 410_000.0, 0.0, true, AccountCategory.CURRENT_ASSETS),
            TrialBalanceRow("4", "1120", "المخزون السلعي", 490_000.0, 0.0, 460_000.0, 0.0, true, AccountCategory.CURRENT_ASSETS),
            TrialBalanceRow("5", "1130", "مصروفات مدفوعة مقدماً", 75_000.0, 0.0, 60_000.0, 0.0, true, AccountCategory.CURRENT_ASSETS),

            // Non-Current Assets (12xx)
            TrialBalanceRow("6", "1201", "الأراضي والمباني", 1_450_000.0, 0.0, 1_450_000.0, 0.0, true, AccountCategory.NON_CURRENT_ASSETS),
            TrialBalanceRow("7", "1202", "الآلات والمعدات والأجهزة", 620_000.0, 0.0, 480_000.0, 0.0, true, AccountCategory.NON_CURRENT_ASSETS),
            TrialBalanceRow("8", "1209", "مجمع إهلاك الأصول الثابتة", 0.0, 290_000.0, 0.0, 210_000.0, true, AccountCategory.NON_CURRENT_ASSETS),
            TrialBalanceRow("9", "1210", "برمجيات وأصول غير ملموسة", 180_000.0, 0.0, 120_000.0, 0.0, true, AccountCategory.NON_CURRENT_ASSETS),

            // Current Liabilities (21xx)
            TrialBalanceRow("10", "2101", "الموردون والذمم الدائنة", 0.0, 430_000.0, 0.0, 390_000.0, true, AccountCategory.CURRENT_LIABILITIES),
            TrialBalanceRow("11", "2102", "مصروفات مستحقة ورواتب", 0.0, 145_000.0, 0.0, 120_000.0, true, AccountCategory.CURRENT_LIABILITIES),
            TrialBalanceRow("12", "2103", "ضريبة القيمة المضافة المستحقة", 0.0, 85_000.0, 0.0, 70_000.0, true, AccountCategory.CURRENT_LIABILITIES),

            // Non-Current Liabilities (22xx)
            TrialBalanceRow("13", "2201", "قروض بنكية طويلة الأجل", 0.0, 700_000.0, 0.0, 820_000.0, true, AccountCategory.NON_CURRENT_LIABILITIES),
            TrialBalanceRow("14", "2202", "مخصص مكافأة نهاية الخدمة", 0.0, 165_000.0, 0.0, 130_000.0, true, AccountCategory.NON_CURRENT_LIABILITIES),

            // Equity (3xxx)
            TrialBalanceRow("15", "3101", "رأس المال المدفوع", 0.0, 1_500_000.0, 0.0, 1_500_000.0, true, AccountCategory.EQUITY),
            TrialBalanceRow("16", "3201", "الأرباح المبقاة والاحتياطيات", 0.0, 560_000.0, 0.0, 340_000.0, true, AccountCategory.EQUITY),

            // Revenue (4xxx)
            TrialBalanceRow("17", "4101", "إيرادات المبيعات المحلية", 0.0, 2_450_000.0, 0.0, 1_780_000.0, true, AccountCategory.REVENUE),
            TrialBalanceRow("18", "4102", "إيرادات العقود والخدمات", 0.0, 850_000.0, 0.0, 500_000.0, true, AccountCategory.REVENUE),

            // Cost of Sales (5xxx)
            TrialBalanceRow("19", "5101", "تكلفة البضاعة المباعة", 1_680_000.0, 0.0, 1_260_000.0, 0.0, true, AccountCategory.COST_OF_SALES),
            TrialBalanceRow("20", "5102", "تكاليف الشحن والتشغيل المباشر", 220_000.0, 0.0, 190_000.0, 0.0, true, AccountCategory.COST_OF_SALES),

            // Operating Expenses (6xxx)
            TrialBalanceRow("21", "6101", "رواتب وأجور إدارية", 460_000.0, 0.0, 410_000.0, 0.0, true, AccountCategory.OPERATING_EXPENSES),
            TrialBalanceRow("22", "6102", "إيجارات ومرافق", 180_000.0, 0.0, 165_000.0, 0.0, true, AccountCategory.OPERATING_EXPENSES),
            TrialBalanceRow("23", "6103", "تسويق وإعلانات", 165_000.0, 0.0, 95_000.0, 0.0, true, AccountCategory.OPERATING_EXPENSES),
            TrialBalanceRow("24", "6104", "مصروف الإهلاك السنوي", 80_000.0, 0.0, 75_000.0, 0.0, true, AccountCategory.OPERATING_EXPENSES),

            // Other Expenses (7xxx)
            TrialBalanceRow("25", "7101", "تكاليف تمويل وفوائد بنكية", 62_000.0, 0.0, 55_000.0, 0.0, true, AccountCategory.OTHER_EXPENSES),
            TrialBalanceRow("26", "7102", "مصروفات عمومية أخرى وزكاة", 38_000.0, 0.0, 30_000.0, 0.0, true, AccountCategory.OTHER_EXPENSES)
        )
    }

    /**
     * Quick check of sample sums:
     * Let's ensure both current and previous balance EXACTLY to 0.00!
     * Let's verify in AccountingEngine unit test as well.
     */
    fun sampleCsvText(): String = """
رمز الحساب,اسم الحساب,مدين,دائن,مدين سابق,دائن سابق
1101,النقدية بالصندوق والبنوك,645000,0,420000,0
1102,ودائع بنكية قصيرة الأجل,250000,0,180000,0
1110,العملاء والذمم المدينة,580000,0,410000,0
1120,المخزون السلعي,490000,0,460000,0
1201,الأراضي والمباني,1450000,0,1450000,0
2101,الموردون والذمم الدائنة,0,430000,0,390000
3101,رأس المال المدفوع,0,1500000,0,1500000
4101,إيرادات المبيعات,0,2450000,0,1780000
5101,تكلفة البضاعة المباعة,1680000,0,1260000,0
6101,رواتب وأجور إدارية,460000,0,410000,0
""".trimIndent()
}
