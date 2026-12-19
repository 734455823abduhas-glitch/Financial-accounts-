package com.example.localization

import com.example.model.AppLanguage
import com.example.model.NumeralSystem
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

object NumberFormatters {

    private val arabicDigits = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')

    fun toArabicIndicDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when {
                ch in '0'..'9' -> sb.append(arabicDigits[ch - '0'])
                ch == ',' -> sb.append('٬')
                ch == '.' -> sb.append('٫')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when {
                ch in '٠'..'٩' -> sb.append(('0' + (ch - '٠')))
                ch in '۰'..'۹' -> sb.append(('0' + (ch - '۰')))
                ch == '٬' || ch == '،' -> sb.append(',')
                ch == '٫' -> sb.append('.')
                ch == '−' || ch == '–' || ch == '—' -> sb.append('-')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun formatMoney(
        value: Double,
        numerals: NumeralSystem,
        currency: String = "",
        decimals: Int = 2,
        showSign: Boolean = false
    ): String {
        val safeVal = if (value.isNaN() || value.isInfinite()) 0.0 else if (abs(value) < 0.005) 0.0 else value
        val symbols = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = ','
            decimalSeparator = '.'
        }
        val pattern = if (decimals > 0) "#,##0.${"0".repeat(decimals)}" else "#,##0"
        val df = DecimalFormat(pattern, symbols)
        val absFormatted = df.format(abs(safeVal))
        val signPrefix = when {
            safeVal < 0 -> "-"
            showSign && safeVal > 0 -> "+"
            else -> ""
        }
        val core = "$signPrefix$absFormatted"
        val localized = if (numerals == NumeralSystem.ARABIC_INDIC) toArabicIndicDigits(core) else core
        return if (currency.isNotBlank()) "$localized $currency" else localized
    }

    fun formatCompact(
        value: Double,
        numerals: NumeralSystem,
        currency: String = ""
    ): String {
        val safe = if (value.isNaN() || value.isInfinite()) 0.0 else value
        val absVal = abs(safe)
        val sign = if (safe < 0) "-" else ""
        val formatted = when {
            absVal >= 1_000_000_000 -> "${String.format(Locale.US, "%.2f", absVal / 1_000_000_000)}B"
            absVal >= 1_000_000 -> "${String.format(Locale.US, "%.2f", absVal / 1_000_000)}M"
            absVal >= 10_000 -> "${String.format(Locale.US, "%.1f", absVal / 1_000)}K"
            else -> {
                val symbols = DecimalFormatSymbols(Locale.US)
                DecimalFormat("#,##0", symbols).format(absVal)
            }
        }
        val raw = "$sign$formatted"
        val localized = if (numerals == NumeralSystem.ARABIC_INDIC) toArabicIndicDigits(raw) else raw
        return if (currency.isNotBlank()) "$localized $currency" else localized
    }

    fun formatPercent(
        value: Double?,
        numerals: NumeralSystem,
        showSign: Boolean = false
    ): String {
        if (value == null || value.isNaN() || value.isInfinite()) return "—"
        val sign = when {
            value < 0 -> "-"
            showSign && value > 0 -> "+"
            else -> ""
        }
        val raw = "$sign${String.format(Locale.US, "%.1f", abs(value))}%"
        return if (numerals == NumeralSystem.ARABIC_INDIC) toArabicIndicDigits(raw) else raw
    }

    fun formatRatio(
        value: Double?,
        numerals: NumeralSystem
    ): String {
        if (value == null || value.isNaN() || value.isInfinite()) return "—"
        val raw = "${String.format(Locale.US, "%.2f", value)}x"
        return if (numerals == NumeralSystem.ARABIC_INDIC) toArabicIndicDigits(raw) else raw
    }

    fun localizeDigitsOnly(text: String, numerals: NumeralSystem): String =
        if (numerals == NumeralSystem.ARABIC_INDIC) toArabicIndicDigits(text) else text
}

class AppStrings(val lang: AppLanguage) {
    private fun s(ar: String, en: String): String = if (lang == AppLanguage.AR) ar else en

    val appName get() = s("ميزان", "Mizan")
    val appTagline get() = s("تحليل ميزان المراجعة والقوائم المالية", "Trial Balance & Financial Statements")
    val privacyBadge get() = s("معالجة محلية 100% — خصوصية تامة", "100% Local Processing — Private")

    // Nav tabs
    val navDashboard get() = s("الرئيسية", "Dashboard")
    val navMapping get() = s("التصنيف", "Mapping")
    val navStatements get() = s("القوائم", "Statements")
    val navReports get() = s("التقارير", "Reports")

    // Dashboard & Import
    val importTitle get() = s("استيراد ميزان المراجعة", "Import Trial Balance")
    val importSubtitle get() = s(
        "اختر ملف CSV أو Excel (.xlsx) أو الصق البيانات مباشرة — لا تغادر بياناتك جهازك أبداً.",
        "Pick a CSV or Excel (.xlsx) file, or paste data directly — nothing ever leaves your device."
    )
    val btnPickFile get() = s("رفع ملف", "Upload File")
    val btnPasteData get() = s("لصق بيانات", "Paste Data")
    val btnLoadSample get() = s("عينة جاهزة", "Try Sample")
    val btnLoadUnbalanced get() = s("عينة غير متزنة", "Unbalanced Demo")
    val btnClearData get() = s("مسح البيانات", "Clear Data")
    val btnReimport get() = s("استيراد جديد", "New Import")
    val pasteDialogTitle get() = s("لصق ميزان المراجعة", "Paste Trial Balance")
    val pasteDialogHint get() = s(
        "يدعم الفاصلة (,) أو الفاصلة المنقوطة (;) أو Tab.\nالأعمدة: الرمز، اسم الحساب، مدين، دائن، [مدين سابق، دائن سابق]",
        "Supports comma (,), semicolon (;), or Tab.\nColumns: Code, Account Name, Debit, Credit, [Prev Debit, Prev Credit]"
    )
    val btnAnalyze get() = s("تحليل البيانات", "Analyze Data")
    val btnCancel get() = s("إلغاء", "Cancel")
    val btnClose get() = s("إغلاق", "Close")
    val btnSave get() = s("حفظ", "Save")
    val btnApply get() = s("تطبيق", "Apply")
    val emptyTitle get() = s("ابدأ باستيراد ميزان المراجعة", "Start by importing a Trial Balance")
    val emptyBody get() = s(
        "ارفع ملفاً من جهازك أو جرب العينة الجاهزة لاستعراض القوائم المالية، الانحرافات، الرسوم البيانية، وتصدير PDF و PowerPoint فوراً.",
        "Upload a file or try the sample dataset to instantly explore financial statements, variance, charts, and PDF / PowerPoint exports."
    )

    // Balance Check Banner
    val tbBalanced get() = s("ميزان المراجعة متوازن تماماً", "Trial Balance is Balanced")
    val tbUnbalanced get() = s("ميزان المراجعة غير متوازن!", "Trial Balance is Unbalanced!")
    val totalDebit get() = s("إجمالي المدين", "Total Debit")
    val totalCredit get() = s("إجمالي الدائن", "Total Credit")
    val difference get() = s("الفرق", "Difference")
    val accountsCount get() = s("حساب", "accounts")

    // KPIs
    val kpiSectionTitle get() = s("المؤشرات المالية الرئيسية (KPIs)", "Key Financial Indicators (KPIs)")
    val kpiTotalAssets get() = s("إجمالي الأصول", "Total Assets")
    val kpiTotalLiabilities get() = s("إجمالي الالتزامات", "Total Liabilities")
    val kpiEquity get() = s("حقوق الملكية", "Total Equity")
    val kpiRevenue get() = s("الإيرادات", "Revenue")
    val kpiNetProfit get() = s("صافي الربح / الخسارة", "Net Profit / Loss")
    val kpiGrossMargin get() = s("هامش الربح الإجمالي", "Gross Margin")
    val kpiNetMargin get() = s("هامش صافي الربح", "Net Margin")
    val kpiCurrentRatio get() = s("نسبة التداول", "Current Ratio")
    val kpiDebtRatio get() = s("نسبة المديونية", "Debt Ratio")

    // Charts
    val chartsTitle get() = s("التحليلات والرسوم البيانية", "Interactive Analytics")
    val chartExpenses get() = s("توزيع التكاليف والمصروفات", "Cost & Expense Breakdown")
    val chartStructure get() = s("هيكل الأصول والالتزامات والملكية", "Assets vs Liabilities & Equity")
    val chartComparison get() = s("مقارنة الفترة الحالية بالسابقة", "Current vs Previous Period")
    val currentPeriod get() = s("الفترة الحالية", "Current")
    val previousPeriod get() = s("الفترة السابقة", "Previous")

    // Smart Alerts
    val alertsTitle get() = s("التنبيهات الذكية", "Smart Alerts")
    val alertsNone get() = s("لا توجد ملاحظات أو تنبيهات حرجة — البيانات سليمة.", "No critical issues detected — ledger looks healthy.")

    // Mapping
    val mappingTitle get() = s("ربط وتصنيف الحسابات", "Account Mapping")
    val mappingSubtitle get() = s(
        "صنّف كل حساب ضمن القائمة المناسبة، واحفظ القالب JSON لإعادة استخدامه لاحقاً.",
        "Classify each account into its financial statement line, and save the mapping template as JSON."
    )
    val searchHint get() = s("بحث باسم الحساب أو الرمز...", "Search account name or code...")
    val filterAll get() = s("الكل", "All")
    val filterUnmapped get() = s("غير مصنف", "Unmapped")
    val btnAutoMap get() = s("تصنيف ذكي", "Auto-Map")
    val btnSaveTemplate get() = s("حفظ قالب JSON", "Save JSON")
    val btnLoadTemplate get() = s("تحميل قالب", "Load JSON")
    val cashTag get() = s("نقدية وما يعادلها", "Cash & Equiv.")
    val debitCol get() = s("مدين", "Debit")
    val creditCol get() = s("دائن", "Credit")
    val prevCol get() = s("سابق", "Prev.")
    val codeCol get() = s("الرمز", "Code")
    val accountCol get() = s("الحساب", "Account")

    // Statements
    val statementsTitle get() = s("القوائم المالية التلقائية", "Financial Statements")
    val tabBalanceSheet get() = s("المركز المالي", "Balance Sheet")
    val tabIncomeStatement get() = s("قائمة الدخل", "Income")
    val tabCashFlow get() = s("التدفقات", "Cash Flow")
    val tabVariance get() = s("الانحرافات", "Variance")

    val bsBalanced get() = s("المعادلة المحاسبية متوازنة: الأصول = الالتزامات + حقوق الملكية", "Balanced: Assets = Liabilities + Equity")
    val bsUnbalanced get() = s("يوجد فرق في معادلة الميزانية", "Balance Sheet Out of Balance")
    val currentPeriodNetProfit get() = s("صافي ربح / خسارة الفترة", "Current Period Net Profit / Loss")
    val totalLiabEquity get() = s("إجمالي الالتزامات وحقوق الملكية", "Total Liabilities & Equity")

    val grossProfit get() = s("مجمل الربح", "Gross Profit")
    val operatingProfit get() = s("الربح التشغيلي", "Operating Profit")
    val netProfitLine get() = s("صافي الربح / (الخسارة)", "Net Profit / (Loss)")
    val totalLine get() = s("الإجمالي", "Total")

    val cfEstimatedBadge get() = s("تقديري / تحليلي", "Analytical Estimate")
    val cfDisclaimer get() = s(
        "تنويه: هذا الملخص تقديري ومُستخلص تحليلياً من التغير في الأرصدة بين الفترتين (وليس من قائمة حركة نقدية مباشرة).",
        "Note: This summary is an analytical estimate derived from period-over-period balance changes, not a direct cash ledger."
    )
    val cfOperating get() = s("التدفقات من الأنشطة التشغيلية", "Operating Activities")
    val cfInvesting get() = s("التدفقات من الأنشطة الاستثمارية", "Investing Activities")
    val cfFinancing get() = s("التدفقات من الأنشطة التمويلية", "Financing Activities")
    val cfNetChange get() = s("صافي التغير في النقدية", "Net Change in Cash")
    val cfOpening get() = s("رصيد النقدية أول الفترة", "Opening Cash Balance")
    val cfEstClosing get() = s("الرصيد التقديري آخر الفترة", "Estimated Closing Cash")
    val cfActualClosing get() = s("الرصيد الفعلي آخر الفترة", "Actual Closing Cash")
    val cfEmpty get() = s(
        "لعرض ملخص التدفقات النقدية التقديري، تأكد من توفر أرصدة الفترة السابقة وتحديد حسابات النقدية في شاشة التصنيف.",
        "To view the estimated cash flow summary, ensure previous period balances exist and cash accounts are tagged in Mapping."
    )

    val varianceEmpty get() = s(
        "لم تتوفر أرصدة فترة سابقة في هذا الملف. قم بتضمين أعمدة (مدين سابق / دائن سابق) أو تجربة العينة الجاهزة لعرض جدول الانحرافات.",
        "No previous period balances found. Include prior debit/credit columns or try the sample dataset to view variance analysis."
    )
    val changeCol get() = s("التغير", "Change")
    val changePctCol get() = s("النسبة %", "Change %")

    // Reports & Settings
    val reportsTitle get() = s("التصدير وإعدادات التقرير", "Export & Report Settings")
    val brandingSection get() = s("الهوية البصرية للتقرير", "Report Branding")
    val companyNameLabel get() = s("اسم الشركة / المؤسسة", "Company Name")
    val reportTitleLabel get() = s("عنوان التقرير", "Report Title")
    val reportDateLabel get() = s("تاريخ التقرير", "Report Date")
    val currencyLabel get() = s("العملة", "Currency")
    val primaryColorLabel get() = s("اللون الأساسي", "Primary Accent Color")
    val pickLogoBtn get() = s("اختيار شعار", "Pick Logo")
    val removeLogoBtn get() = s("إزالة الشعار", "Remove Logo")

    val displaySection get() = s("اللغة والأرقام والمظهر", "Language, Numerals & Theme")
    val languageLabel get() = s("لغة الواجهة والتقرير", "Interface & Report Language")
    val numeralsLabel get() = s("نظام الأرقام", "Numeral Format")
    val westernNumerals get() = s("إنجليزية (1,234.56)", "Western (1,234.56)")
    val arabicNumerals get() = s("عربية (١٬٢٣٤٫٥٦)", "Arabic-Indic (١٬٢٣٤٫٥٦)")

    val exportSection get() = s("تصدير التقارير الاحترافية", "Export Professional Reports")
    val exportPdfTitle get() = s("تصدير تقرير PDF", "Export PDF Report")
    val exportPdfDesc get() = s(
        "تقرير متعدد الصفحات بهويتك البصرية، يتضمن المؤشرات، القوائم المالية، الانحرافات، والتنبيهات بتنسيق RTL نظيف.",
        "Multi-page branded report including KPIs, financial statements, variance, and smart alerts with clean layout."
    )
    val exportPptxTitle get() = s("تصدير عرض PowerPoint (.pptx)", "Export PowerPoint (.pptx)")
    val exportPptxDesc get() = s(
        "عرض تقديمي منظم (6 شرائح): الغلاف، ملخص KPIs، قائمة الدخل، المركز المالي، التدفقات/الانحرافات، والتنبيهات.",
        "Structured 6-slide presentation: Cover, KPI summary, Income Statement, Balance Sheet, Cash Flow & Variance, and Alerts."
    )
    val pptxFontNote get() = s(
        "ملاحظة: عند فتح ملف PowerPoint (.pptx) على الحاسوب أو الهاتف، يُنصح بمراجعة خط العرض العربي (مثل Cairo أو Arial أو Segoe UI) لضمان أفضل محاذاة.",
        "Note: When opening the .pptx file in PowerPoint, review Arabic font selection (e.g., Cairo, Arial, or Segoe UI) for optimal alignment."
    )
    val previewBtn get() = s("معاينة التقرير", "Preview Report")
    val exportPdfBtn get() = s("مشاركة PDF", "Share PDF")
    val savePdfDownloadsBtn get() = s("حفظ في التنزيلات", "Save PDF")
    val printPdfBtn get() = s("طباعة PDF", "Print PDF")
    val exportPptxBtn get() = s("مشاركة PPTX", "Share PPTX")
    val savePptxDownloadsBtn get() = s("حفظ في التنزيلات", "Save PPTX")
    val exportingText get() = s("جاري التجهيز محلياً...", "Generating locally...")
}
