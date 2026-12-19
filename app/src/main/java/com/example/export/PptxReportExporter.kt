package com.example.export

import android.content.Context
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.model.AccountCategory
import com.example.model.AlertSeverity
import com.example.model.AppLanguage
import com.example.model.FinancialSummary
import com.example.model.ReportSettings
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin OOXML PowerPoint (.pptx) generator producing a valid widescreen 16:9 presentation
 * completely offline with zero external libraries.
 * Includes full core/app metadata, native RTL table flags, and smart variance slide pagination.
 */
object PptxReportExporter {

    private const val SLIDE_W = 12192000L // 13.333 in (16:9)
    private const val SLIDE_H = 6858000L  // 7.5 in
    private const val LRM = "\u200E"

    fun export(
        context: Context,
        summary: FinancialSummary,
        settings: ReportSettings
    ): File {
        val strings = AppStrings(settings.language)
        val isRtl = settings.language == AppLanguage.AR
        val xmlLang = if (isRtl) "ar-SA" else "en-US"
        val brandHex = String.format(Locale.US, "%06X", (0xFFFFFFL and settings.brandColorHex))
        val lightHex = "F4F7F4"
        val darkHex = "13221C"
        val mutedHex = "4B5C54"
        val goldHex = "C4962C"
        val greenHex = "157347"
        val redHex = "B42318"

        fun money(v: Double): String {
            val s = NumberFormatters.formatMoney(v, settings.numeralSystem, settings.currencyLabel)
            return if (isRtl) "$LRM$s$LRM" else s
        }

        fun compact(v: Double): String {
            val s = NumberFormatters.formatCompact(v, settings.numeralSystem)
            return if (isRtl) "$LRM$s$LRM" else s
        }

        fun pct(v: Double?, showSign: Boolean = false): String {
            val s = NumberFormatters.formatPercent(v, settings.numeralSystem, showSign)
            return if (isRtl) "$LRM$s$LRM" else s
        }

        fun ratio(v: Double?): String {
            val s = NumberFormatters.formatRatio(v, settings.numeralSystem)
            return if (isRtl) "$LRM$s$LRM" else s
        }

        val slides = mutableListOf<String>()
        slides.add(buildCoverSlide(settings, strings, isRtl, xmlLang, brandHex, goldHex))
        slides.add(buildKpiSlide(summary, settings, strings, isRtl, xmlLang, brandHex, lightHex, darkHex, mutedHex, goldHex, greenHex, redHex, ::money, { pct(it) }, ::ratio))
        slides.add(buildIncomeSlide(summary, settings, strings, isRtl, xmlLang, brandHex, lightHex, darkHex, mutedHex, greenHex, redHex, ::money))
        slides.add(buildBalanceSheetSlide(summary, settings, strings, isRtl, xmlLang, brandHex, lightHex, darkHex, mutedHex, greenHex, redHex, ::money))

        if (summary.cashFlowEstimate != null) {
            slides.add(buildCashFlowSlide(summary, settings, strings, isRtl, xmlLang, brandHex, lightHex, darkHex, mutedHex, greenHex, redHex, ::money))
        }

        // Smart Variance pagination: 8 rows per slide so nothing ever overflows or gets clipped
        if (summary.hasPreviousPeriod && summary.varianceItems.isNotEmpty()) {
            val topVariance = summary.varianceItems.take(16) // Keep executive deck focused; full list in PDF
            val chunks = topVariance.chunked(8)
            chunks.forEachIndexed { idx, chunk ->
                val partLabel = if (chunks.size > 1) " (${NumberFormatters.localizeDigitsOnly("${idx + 1}/${chunks.size}", settings.numeralSystem)})" else ""
                slides.add(
                    buildVarianceSlide(
                        items = chunk,
                        title = "${strings.tabVariance}$partLabel",
                        settings = settings,
                        strings = strings,
                        isRtl = isRtl,
                        xmlLang = xmlLang,
                        brandHex = brandHex,
                        lightHex = lightHex,
                        darkHex = darkHex,
                        mutedHex = mutedHex,
                        greenHex = greenHex,
                        redHex = redHex,
                        hasMoreInPdf = summary.varianceItems.size > 16 && idx == chunks.lastIndex,
                        compact = ::compact,
                        pct = { v -> pct(v, true) }
                    )
                )
            }
        }

        slides.add(buildAlertsNotesSlide(summary, settings, strings, isRtl, xmlLang, brandHex, lightHex, darkHex, mutedHex, goldHex))

        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeDate = settings.reportDate.replace(Regex("[^0-9A-Za-z_-]"), "_").ifBlank { "presentation" }
        val file = File(outDir, "Mizan_Presentation_$safeDate.pptx")

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            fun put(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            put("[Content_Types].xml", contentTypesXml(slides.size))
            put("_rels/.rels", rootRelsXml())
            put("docProps/core.xml", corePropsXml(settings.reportTitle, settings.companyName, settings.reportDate))
            put("docProps/app.xml", appPropsXml(slides.size))
            put("ppt/presentation.xml", presentationXml(slides.size))
            put("ppt/_rels/presentation.xml.rels", presentationRelsXml(slides.size))
            put("ppt/theme/theme1.xml", themeXml(brandHex, goldHex))
            put("ppt/slideMasters/slideMaster1.xml", slideMasterXml())
            put("ppt/slideMasters/_rels/slideMaster1.xml.rels", slideMasterRelsXml())
            put("ppt/slideLayouts/slideLayout1.xml", slideLayoutXml())
            put("ppt/slideLayouts/_rels/slideLayout1.xml.rels", slideLayoutRelsXml())

            slides.forEachIndexed { idx, xml ->
                val num = idx + 1
                put("ppt/slides/slide$num.xml", xml)
                put("ppt/slides/_rels/slide$num.xml.rels", slideRelsXml())
            }
        }
        return file
    }

    private fun buildCoverSlide(
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        xmlLang: String,
        brandHex: String,
        goldHex: String
    ): String {
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val shapes = buildString {
            append(rectShape(2, 0, 0, SLIDE_W, SLIDE_H, brandHex))
            append(rectShape(3, 0, SLIDE_H - 220000L, SLIDE_W, 220000L, goldHex))
            append(rectShape(4, if (isRtl) SLIDE_W - 260000L else 0L, 0, 260000L, SLIDE_H, goldHex))
            append(textBox(5, 900000, 1950000, 10400000, 1100000, settings.reportTitle, 4000, "FFFFFF", true, align, rtlAttr, xmlLang))
            append(textBox(6, 900000, 3250000, 10400000, 700000, settings.companyName, 2400, "E6F2EC", true, align, rtlAttr, xmlLang))
            val dateLine = "${strings.reportDateLabel}: ${NumberFormatters.localizeDigitsOnly(settings.reportDate, settings.numeralSystem)}"
            append(textBox(7, 900000, 4250000, 10400000, 450000, dateLine, 1600, "CBE2D7", false, align, rtlAttr, xmlLang))
            append(textBox(8, 900000, 4950000, 10400000, 450000, strings.privacyBadge, 1300, "F5DF9D", true, align, rtlAttr, xmlLang))
        }
        return wrapSlide(shapes)
    }

    private fun buildKpiSlide(
        summary: FinancialSummary,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        xmlLang: String,
        brandHex: String,
        lightHex: String,
        darkHex: String,
        mutedHex: String,
        goldHex: String,
        greenHex: String,
        redHex: String,
        money: (Double) -> String,
        pct: (Double?) -> String,
        ratio: (Double?) -> String
    ): String {
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val kpis = listOf(
            Triple(strings.kpiTotalAssets, money(summary.totalAssets), brandHex),
            Triple(strings.kpiTotalLiabilities, money(summary.totalLiabilities), darkHex),
            Triple(strings.kpiEquity, money(summary.totalEquityWithProfit), brandHex),
            Triple(strings.kpiRevenue, money(summary.revenue), greenHex),
            Triple(strings.kpiNetProfit, money(summary.netProfit), if (summary.netProfit >= 0) greenHex else redHex),
            Triple(strings.kpiGrossMargin, pct(summary.grossProfitMargin), brandHex),
            Triple(strings.kpiNetMargin, pct(summary.netProfitMargin), if ((summary.netProfitMargin ?: 0.0) >= 0) greenHex else redHex),
            Triple(strings.kpiCurrentRatio, ratio(summary.currentRatio), goldHex),
            Triple(strings.kpiDebtRatio, pct(summary.debtRatio), darkHex)
        )

        val shapes = buildString {
            append(slideHeader(strings.kpiSectionTitle, settings.companyName, brandHex, goldHex, mutedHex, isRtl, xmlLang))
            val startX = 750000L
            val startY = 1420000L
            val gapX = 320000L
            val gapY = 280000L
            val cardW = 3350000L
            val cardH = 1350000L
            var id = 10
            kpis.forEachIndexed { i, (title, value, accent) ->
                val col = i % 3
                val vCol = if (isRtl) 2 - col else col
                val row = i / 3
                val x = startX + vCol * (cardW + gapX)
                val y = startY + row * (cardH + gapY)
                append(rectShape(id++, x, y, cardW, cardH, lightHex))
                append(rectShape(id++, x, y, cardW, 75000L, accent))
                append(textBox(id++, x + 160000, y + 210000, cardW - 320000, 380000, title, 1250, mutedHex, false, align, rtlAttr, xmlLang))
                append(textBox(id++, x + 160000, y + 650000, cardW - 320000, 520000, value, 1950, accent, true, align, "0", xmlLang))
            }
            val statusMsg = if (summary.isTrialBalanced) strings.tbBalanced else "${strings.tbUnbalanced} (${money(summary.trialBalanceDiff)})"
            append(textBox(id, 750000, 6180000, 10692000, 420000, statusMsg, 1250, if (summary.isTrialBalanced) greenHex else redHex, true, align, rtlAttr, xmlLang))
        }
        return wrapSlide(shapes)
    }

    private fun buildIncomeSlide(
        summary: FinancialSummary,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        xmlLang: String,
        brandHex: String,
        lightHex: String,
        darkHex: String,
        mutedHex: String,
        greenHex: String,
        redHex: String,
        money: (Double) -> String
    ): String {
        val rows = listOf(
            Triple(AccountCategory.REVENUE.label(settings.language), money(summary.revenue), darkHex),
            Triple(AccountCategory.COST_OF_SALES.label(settings.language), money(-summary.costOfSales), redHex),
            Triple(strings.grossProfit, money(summary.grossProfit), brandHex),
            Triple(AccountCategory.OPERATING_EXPENSES.label(settings.language), money(-summary.operatingExpenses), redHex),
            Triple(strings.operatingProfit, money(summary.operatingProfit), darkHex),
            Triple(AccountCategory.OTHER_EXPENSES.label(settings.language), money(-summary.otherExpenses), redHex),
            Triple(strings.netProfitLine, money(summary.netProfit), if (summary.netProfit >= 0) greenHex else redHex)
        )
        val shapes = buildString {
            append(slideHeader(strings.tabIncomeStatement, settings.companyName, brandHex, "C4962C", mutedHex, isRtl, xmlLang))
            append(simpleTwoColTable(10, 800000, 1500000, 10592000, 560000, strings.accountCol, strings.totalLine, rows, isRtl, xmlLang, brandHex, lightHex, darkHex))
        }
        return wrapSlide(shapes)
    }

    private fun buildBalanceSheetSlide(
        summary: FinancialSummary,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        xmlLang: String,
        brandHex: String,
        lightHex: String,
        darkHex: String,
        mutedHex: String,
        greenHex: String,
        redHex: String,
        money: (Double) -> String
    ): String {
        val rows = listOf(
            Triple(AccountCategory.CURRENT_ASSETS.label(settings.language), money(summary.currentAssets), darkHex),
            Triple(AccountCategory.NON_CURRENT_ASSETS.label(settings.language), money(summary.nonCurrentAssets), darkHex),
            Triple(strings.kpiTotalAssets, money(summary.totalAssets), brandHex),
            Triple(AccountCategory.CURRENT_LIABILITIES.label(settings.language), money(summary.currentLiabilities), darkHex),
            Triple(AccountCategory.NON_CURRENT_LIABILITIES.label(settings.language), money(summary.nonCurrentLiabilities), darkHex),
            Triple(strings.kpiTotalLiabilities, money(summary.totalLiabilities), darkHex),
            Triple(AccountCategory.EQUITY.label(settings.language), money(summary.baseEquity), darkHex),
            Triple(strings.currentPeriodNetProfit, money(summary.netProfit), if (summary.netProfit >= 0) greenHex else redHex),
            Triple(strings.totalLiabEquity, money(summary.totalLiabilitiesAndEquity), brandHex)
        )
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val shapes = buildString {
            append(slideHeader(strings.tabBalanceSheet, settings.companyName, brandHex, "C4962C", mutedHex, isRtl, xmlLang))
            append(simpleTwoColTable(10, 800000, 1340000, 10592000, 460000, strings.accountCol, strings.totalLine, rows, isRtl, xmlLang, brandHex, lightHex, darkHex))
            val checkMsg = if (summary.isBalanceSheetBalanced) strings.bsBalanced else "${strings.bsUnbalanced}: ${money(summary.balanceSheetDiff)}"
            // FIXED: x = 800000, y = 6120000 (previously swapped!)
            append(textBox(20, 800000, 6120000, 10592000, 440000, checkMsg, 1250, if (summary.isBalanceSheetBalanced) greenHex else redHex, true, align, rtlAttr, xmlLang))
        }
        return wrapSlide(shapes)
    }

    private fun buildCashFlowSlide(
        summary: FinancialSummary,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        xmlLang: String,
        brandHex: String,
        lightHex: String,
        darkHex: String,
        mutedHex: String,
        greenHex: String,
        redHex: String,
        money: (Double) -> String
    ): String {
        val cf = summary.cashFlowEstimate ?: return wrapSlide("")
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val cfRows = listOf(
            Triple(strings.cfOperating, money(cf.operatingCashFlow), if (cf.operatingCashFlow >= 0) greenHex else redHex),
            Triple(strings.cfInvesting, money(cf.investingCashFlow), if (cf.investingCashFlow >= 0) greenHex else redHex),
            Triple(strings.cfFinancing, money(cf.financingCashFlow), if (cf.financingCashFlow >= 0) greenHex else redHex),
            Triple(strings.cfNetChange, money(cf.netCashChange), brandHex),
            Triple(strings.cfOpening, money(cf.openingCash), darkHex),
            Triple(strings.cfEstClosing, money(cf.estimatedClosingCash), darkHex),
            Triple(strings.cfActualClosing, money(cf.actualClosingCash), greenHex)
        )
        val shapes = buildString {
            append(slideHeader("${strings.tabCashFlow} — ${strings.cfEstimatedBadge}", settings.companyName, brandHex, "C4962C", mutedHex, isRtl, xmlLang))
            append(simpleTwoColTable(10, 800000, 1450000, 10592000, 520000, strings.accountCol, strings.totalLine, cfRows, isRtl, xmlLang, brandHex, lightHex, darkHex))
            append(rectShape(14, 800000, 5860000, 10592000, 620000, "FBF3DF"))
            append(textBox(15, 980000, 5970000, 10200000, 420000, strings.cfDisclaimer, 1150, "7A5A0F", false, align, rtlAttr, xmlLang))
        }
        return wrapSlide(shapes)
    }

    private fun buildVarianceSlide(
        items: List<com.example.model.VarianceItem>,
        title: String,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        xmlLang: String,
        brandHex: String,
        lightHex: String,
        darkHex: String,
        mutedHex: String,
        greenHex: String,
        redHex: String,
        hasMoreInPdf: Boolean,
        compact: (Double) -> String,
        pct: (Double?) -> String
    ): String {
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val totalW = 10592000L
        val rowH = 500000L
        val totalH = rowH * (items.size + 1)
        val wAccount = 4892000L
        val wCurr = 1800000L
        val wPrev = 1800000L
        val wChange = 2100000L

        val gridCols = if (isRtl) {
            """<a:gridCol w="$wChange"/><a:gridCol w="$wPrev"/><a:gridCol w="$wCurr"/><a:gridCol w="$wAccount"/>"""
        } else {
            """<a:gridCol w="$wAccount"/><a:gridCol w="$wCurr"/><a:gridCol w="$wPrev"/><a:gridCol w="$wChange"/>"""
        }

        val sb = StringBuilder()
        sb.append(slideHeader(title, settings.companyName, brandHex, "C4962C", mutedHex, isRtl, xmlLang))
        sb.append(
            """<p:graphicFrame>
              <p:nvGraphicFramePr>
                <p:cNvPr id="10" name="VarianceTable"/>
                <p:cNvGraphicFramePr><a:graphicFrameLocks noGrp="1"/></p:cNvGraphicFramePr>
                <p:nvPr/>
              </p:nvGraphicFramePr>
              <p:xfrm><a:off x="800000" y="1420000"/><a:ext cx="$totalW" cy="$totalH"/></p:xfrm>
              <a:graphic>
                <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/table">
                  <a:tbl>
                    <a:tblPr firstRow="1" bandRow="1" rtl="$rtlAttr"/>
                    <a:tblGrid>$gridCols</a:tblGrid>"""
        )

        sb.append("""<a:tr h="$rowH">""")
        if (isRtl) {
            sb.append(tableCell("${strings.changeCol} (%)", brandHex, "FFFFFF", true, "ctr", "1", xmlLang, 1150))
            sb.append(tableCell(strings.previousPeriod, brandHex, "FFFFFF", true, "ctr", "1", xmlLang, 1150))
            sb.append(tableCell(strings.currentPeriod, brandHex, "FFFFFF", true, "ctr", "1", xmlLang, 1150))
            sb.append(tableCell(strings.accountCol, brandHex, "FFFFFF", true, "r", "1", xmlLang, 1150))
        } else {
            sb.append(tableCell(strings.accountCol, brandHex, "FFFFFF", true, "l", "0", xmlLang, 1150))
            sb.append(tableCell(strings.currentPeriod, brandHex, "FFFFFF", true, "ctr", "0", xmlLang, 1150))
            sb.append(tableCell(strings.previousPeriod, brandHex, "FFFFFF", true, "ctr", "0", xmlLang, 1150))
            sb.append(tableCell("${strings.changeCol} (%)", brandHex, "FFFFFF", true, "ctr", "0", xmlLang, 1150))
        }
        sb.append("</a:tr>")

        items.forEachIndexed { idx, item ->
            val bg = if (idx % 2 == 1) lightHex else "FFFFFF"
            val chColor = if (item.changeAmount >= 0) greenHex else redHex
            val changeTxt = "${compact(item.changeAmount)} (${pct(item.changePercent)})"
            sb.append("""<a:tr h="$rowH">""")
            if (isRtl) {
                sb.append(tableCell(changeTxt, bg, chColor, true, "ctr", "0", xmlLang, 1050))
                sb.append(tableCell(compact(item.previousAmount), bg, mutedHex, false, "ctr", "0", xmlLang, 1100))
                sb.append(tableCell(compact(item.currentAmount), bg, darkHex, true, "ctr", "0", xmlLang, 1100))
                sb.append(tableCell("${item.code} - ${item.name}", bg, darkHex, false, "r", "1", xmlLang, 1100))
            } else {
                sb.append(tableCell("${item.code} - ${item.name}", bg, darkHex, false, "l", "0", xmlLang, 1100))
                sb.append(tableCell(compact(item.currentAmount), bg, darkHex, true, "ctr", "0", xmlLang, 1100))
                sb.append(tableCell(compact(item.previousAmount), bg, mutedHex, false, "ctr", "0", xmlLang, 1100))
                sb.append(tableCell(changeTxt, bg, chColor, true, "ctr", "0", xmlLang, 1050))
            }
            sb.append("</a:tr>")
        }
        sb.append("</a:tbl></a:graphicData></a:graphic></p:graphicFrame>")

        if (hasMoreInPdf) {
            val note = if (isRtl) {
                "ملاحظة: يتم عرض أبرز 16 بنداً هنا؛ التفاصيل الكاملة متوفرة في تقرير PDF."
            } else {
                "Note: Showing top 16 accounts by absolute variance. See full list in PDF report."
            }
            sb.append(textBox(20, 800000, 6160000, 10592000, 420000, note, 1100, mutedHex, false, align, rtlAttr, xmlLang))
        }

        return wrapSlide(sb.toString())
    }

    private fun buildAlertsNotesSlide(
        summary: FinancialSummary,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        xmlLang: String,
        brandHex: String,
        lightHex: String,
        darkHex: String,
        mutedHex: String,
        goldHex: String
    ): String {
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val shapes = buildString {
            append(slideHeader(strings.alertsTitle, settings.companyName, brandHex, goldHex, mutedHex, isRtl, xmlLang))
            var y = 1420000L
            var id = 10
            if (summary.alerts.isEmpty()) {
                append(rectShape(id++, 800000, y, 10592000, 800000, lightHex))
                append(textBox(id++, 1050000, y + 200000, 10100000, 450000, strings.alertsNone, 1600, "157347", true, align, rtlAttr, xmlLang))
            } else {
                summary.alerts.take(5).forEach { alert ->
                    val accent = when (alert.severity) {
                        AlertSeverity.ERROR -> "B42318"
                        AlertSeverity.WARNING -> "B76E00"
                        AlertSeverity.INFO -> "175CD3"
                    }
                    append(rectShape(id++, 800000, y, 10592000, 740000, lightHex))
                    append(rectShape(id++, if (isRtl) 11310000L else 800000L, y, 82000L, 740000, accent))
                    append(textBox(id++, 1020000, y + 90000, 10100000, 270000, alert.title(settings.language), 1300, accent, true, align, rtlAttr, xmlLang))
                    append(textBox(id++, 1020000, y + 365000, 10100000, 310000, alert.message(settings.language), 1080, darkHex, false, align, rtlAttr, xmlLang))
                    y += 840000L
                }
            }
            append(rectShape(id++, 800000, 5860000, 10592000, 650000, "FBF3DF"))
            append(textBox(id, 1000000, 5970000, 10192000, 440000, strings.pptxFontNote, 1100, "7A5A0F", true, align, rtlAttr, xmlLang))
        }
        return wrapSlide(shapes)
    }

    private fun slideHeader(
        title: String,
        company: String,
        brandHex: String,
        goldHex: String,
        mutedHex: String,
        isRtl: Boolean,
        xmlLang: String
    ): String {
        val align = if (isRtl) "r" else "l"
        val oppAlign = if (isRtl) "l" else "r"
        val rtlAttr = if (isRtl) "1" else "0"
        return buildString {
            append(rectShape(2, 0, 0, SLIDE_W, 130000L, brandHex))
            append(rectShape(3, 0, 130000L, SLIDE_W, 38000L, goldHex))
            append(textBox(4, if (isRtl) 3800000 else 750000, 380000, 7600000, 600000, title, 2400, brandHex, true, align, rtlAttr, xmlLang))
            append(textBox(5, if (isRtl) 750000 else 8600000, 470000, 2900000, 420000, company, 1200, mutedHex, false, oppAlign, rtlAttr, xmlLang))
            append(rectShape(6, 750000, 1060000, 10692000, 18000L, "DCE2DA"))
        }
    }

    private fun simpleTwoColTable(
        id: Int,
        x: Long,
        y: Long,
        w: Long,
        rowH: Long,
        colHeaderLabel: String,
        colHeaderValue: String,
        rows: List<Triple<String, String, String>>,
        isRtl: Boolean,
        xmlLang: String,
        brandHex: String,
        lightHex: String,
        darkHex: String
    ): String {
        val totalH = rowH * (rows.size + 1)
        val labelW = (w * 0.65).toLong()
        val valW = w - labelW
        val gridCols = if (isRtl) {
            """<a:gridCol w="$valW"/><a:gridCol w="$labelW"/>"""
        } else {
            """<a:gridCol w="$labelW"/><a:gridCol w="$valW"/>"""
        }
        val rtlAttr = if (isRtl) "1" else "0"
        val sb = StringBuilder()
        sb.append(
            """<p:graphicFrame>
              <p:nvGraphicFramePr>
                <p:cNvPr id="$id" name="Table$id"/>
                <p:cNvGraphicFramePr><a:graphicFrameLocks noGrp="1"/></p:cNvGraphicFramePr>
                <p:nvPr/>
              </p:nvGraphicFramePr>
              <p:xfrm><a:off x="$x" y="$y"/><a:ext cx="$w" cy="$totalH"/></p:xfrm>
              <a:graphic>
                <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/table">
                  <a:tbl>
                    <a:tblPr firstRow="1" bandRow="1" rtl="$rtlAttr"/>
                    <a:tblGrid>$gridCols</a:tblGrid>"""
        )

        sb.append("""<a:tr h="$rowH">""")
        if (isRtl) {
            sb.append(tableCell(colHeaderValue, brandHex, "FFFFFF", true, "l", rtlAttr, xmlLang))
            sb.append(tableCell(colHeaderLabel, brandHex, "FFFFFF", true, "r", rtlAttr, xmlLang))
        } else {
            sb.append(tableCell(colHeaderLabel, brandHex, "FFFFFF", true, "l", rtlAttr, xmlLang))
            sb.append(tableCell(colHeaderValue, brandHex, "FFFFFF", true, "r", rtlAttr, xmlLang))
        }
        sb.append("</a:tr>")

        rows.forEachIndexed { idx, (label, value, valueColor) ->
            val bg = if (idx % 2 == 1) lightHex else "FFFFFF"
            sb.append("""<a:tr h="$rowH">""")
            if (isRtl) {
                sb.append(tableCell(value, bg, valueColor, true, "l", "0", xmlLang))
                sb.append(tableCell(label, bg, darkHex, false, "r", rtlAttr, xmlLang))
            } else {
                sb.append(tableCell(label, bg, darkHex, false, "l", rtlAttr, xmlLang))
                sb.append(tableCell(value, bg, valueColor, true, "r", "0", xmlLang))
            }
            sb.append("</a:tr>")
        }
        sb.append("</a:tbl></a:graphicData></a:graphic></p:graphicFrame>")
        return sb.toString()
    }

    private fun tableCell(
        text: String,
        bgHex: String,
        fgHex: String,
        bold: Boolean,
        align: String,
        rtlAttr: String,
        xmlLang: String,
        fontSizeHundredths: Int = 1250
    ): String {
        val bAttr = if (bold) "1" else "0"
        return """<a:tc>
          <a:txBody>
            <a:bodyPr/>
            <a:lstStyle/>
            <a:p>
              <a:pPr algn="$align" rtl="$rtlAttr"/>
              <a:r>
                <a:rPr lang="$xmlLang" sz="$fontSizeHundredths" b="$bAttr" dirty="0">
                  <a:solidFill><a:srgbClr val="$fgHex"/></a:solidFill>
                  <a:latin typeface="Arial"/><a:cs typeface="Arial"/>
                </a:rPr>
                <a:t>${xmlEsc(text)}</a:t>
              </a:r>
            </a:p>
          </a:txBody>
          <a:tcPr marL="100000" marR="100000" marT="50000" marB="50000" anchor="ctr">
            <a:lnL w="6350"><a:solidFill><a:srgbClr val="DCE2DA"/></a:solidFill></a:lnL>
            <a:lnR w="6350"><a:solidFill><a:srgbClr val="DCE2DA"/></a:solidFill></a:lnR>
            <a:lnT w="6350"><a:solidFill><a:srgbClr val="DCE2DA"/></a:solidFill></a:lnT>
            <a:lnB w="6350"><a:solidFill><a:srgbClr val="DCE2DA"/></a:solidFill></a:lnB>
            <a:solidFill><a:srgbClr val="$bgHex"/></a:solidFill>
          </a:tcPr>
        </a:tc>"""
    }

    private fun rectShape(id: Int, x: Long, y: Long, w: Long, h: Long, fillHex: String): String =
        """<p:sp>
          <p:nvSpPr>
            <p:cNvPr id="$id" name="Rect$id"/>
            <p:cNvSpPr/>
            <p:nvPr/>
          </p:nvSpPr>
          <p:spPr>
            <a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$w" cy="$h"/></a:xfrm>
            <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
            <a:solidFill><a:srgbClr val="$fillHex"/></a:solidFill>
            <a:ln><a:noFill/></a:ln>
          </p:spPr>
        </p:sp>"""

    private fun textBox(
        id: Int,
        x: Long,
        y: Long,
        w: Long,
        h: Long,
        text: String,
        sizeHundredths: Int,
        colorHex: String,
        bold: Boolean,
        align: String,
        rtlAttr: String,
        xmlLang: String
    ): String {
        val bAttr = if (bold) "1" else "0"
        val paragraphs = text.split("\n").joinToString("") { line ->
            """<a:p>
              <a:pPr algn="$align" rtl="$rtlAttr"/>
              <a:r>
                <a:rPr lang="$xmlLang" sz="$sizeHundredths" b="$bAttr" dirty="0">
                  <a:solidFill><a:srgbClr val="$colorHex"/></a:solidFill>
                  <a:latin typeface="Arial"/><a:cs typeface="Arial"/>
                </a:rPr>
                <a:t>${xmlEsc(line)}</a:t>
              </a:r>
            </a:p>"""
        }
        return """<p:sp>
          <p:nvSpPr>
            <p:cNvPr id="$id" name="Text$id"/>
            <p:cNvSpPr txBox="1"/>
            <p:nvPr/>
          </p:nvSpPr>
          <p:spPr>
            <a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$w" cy="$h"/></a:xfrm>
            <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
            <a:noFill/>
          </p:spPr>
          <p:txBody>
            <a:bodyPr wrap="square" lIns="45720" rIns="45720" tIns="22860" bIns="22860"/>
            <a:lstStyle/>
            $paragraphs
          </p:txBody>
        </p:sp>"""
    }

    private fun wrapSlide(spTreeContent: String): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
       xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
       xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
      $spTreeContent
    </p:spTree>
  </p:cSld>
  <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
</p:sld>"""

    private fun contentTypesXml(slideCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
        append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""")
        append("""<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>""")
        append("""<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>""")
        append("""<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>""")
        append("""<Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>""")
        for (i in 1..slideCount) {
            append("""<Override PartName="/ppt/slides/slide$i.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
        }
        append("</Types>")
    }

    private fun rootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>
</Relationships>"""

    private fun corePropsXml(title: String, author: String, date: String): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties"
                   xmlns:dc="http://purl.org/dc/elements/1.1/"
                   xmlns:dcterms="http://purl.org/dc/terms/"
                   xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
  <dc:title>${xmlEsc(title)}</dc:title>
  <dc:creator>${xmlEsc(author)}</dc:creator>
  <dc:subject>Financial Analysis Presentation</dc:subject>
  <cp:lastModifiedBy>Mizan</cp:lastModifiedBy>
  <dcterms:created xsi:type="dcterms:W3CDTF">${xmlEsc(date.take(10))}T00:00:00Z</dcterms:created>
</cp:coreProperties>"""

    private fun appPropsXml(slideCount: Int): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties">
  <Application>Mizan Android</Application>
  <Slides>$slideCount</Slides>
  <PresentationFormat>On-screen Show (16:9)</PresentationFormat>
</Properties>"""

    private fun presentationXml(slideCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">""")
        append("""<p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>""")
        append("""<p:sldIdLst>""")
        for (i in 1..slideCount) {
            append("""<p:sldId id="${255 + i}" r:id="rId${i + 2}"/>""")
        }
        append("""</p:sldIdLst>""")
        append("""<p:sldSz cx="$SLIDE_W" cy="$SLIDE_H"/>""")
        append("""<p:notesSz cx="6858000" cy="9144000"/>""")
        append("""<p:defaultTextStyle><a:defPPr><a:defRPr lang="ar-SA"/></a:defPPr></p:defaultTextStyle>""")
        append("</p:presentation>")
    }

    private fun presentationRelsXml(slideCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>""")
        append("""<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="theme/theme1.xml"/>""")
        for (i in 1..slideCount) {
            append("""<Relationship Id="rId${i + 2}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$i.xml"/>""")
        }
        append("</Relationships>")
    }

    private fun slideMasterXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val="FFFFFF"/></a:solidFill><a:effectLst/></p:bgPr></p:bg><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>
  <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
  <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>
</p:sldMaster>"""

    private fun slideMasterRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
</Relationships>"""

    private fun slideLayoutXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank">
  <p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>
  <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
</p:sldLayout>"""

    private fun slideLayoutRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
</Relationships>"""

    private fun slideRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
</Relationships>"""

    private fun themeXml(brandHex: String, goldHex: String): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Mizan">
  <a:themeElements>
    <a:clrScheme name="MizanColors">
      <a:dk1><a:srgbClr val="13221C"/></a:dk1><a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>
      <a:dk2><a:srgbClr val="$brandHex"/></a:dk2><a:lt2><a:srgbClr val="F6F7F4"/></a:lt2>
      <a:accent1><a:srgbClr val="$brandHex"/></a:accent1><a:accent2><a:srgbClr val="$goldHex"/></a:accent2>
      <a:accent3><a:srgbClr val="1F5F6B"/></a:accent3><a:accent4><a:srgbClr val="157347"/></a:accent4>
      <a:accent5><a:srgbClr val="B76E00"/></a:accent5><a:accent6><a:srgbClr val="B42318"/></a:accent6>
      <a:hlink><a:srgbClr val="$brandHex"/></a:hlink><a:folHlink><a:srgbClr val="4B5C54"/></a:folHlink>
    </a:clrScheme>
    <a:fontScheme name="MizanFonts">
      <a:majorFont><a:latin typeface="Arial"/><a:ea typeface=""/><a:cs typeface="Arial"/></a:majorFont>
      <a:minorFont><a:latin typeface="Arial"/><a:ea typeface=""/><a:cs typeface="Arial"/></a:minorFont>
    </a:fontScheme>
    <a:fmtScheme name="MizanFmt">
      <a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst>
      <a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="12700"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="19050"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst>
      <a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>
      <a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst>
    </a:fmtScheme>
  </a:themeElements>
</a:theme>"""

    private fun xmlEsc(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
