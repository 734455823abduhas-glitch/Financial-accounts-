package com.example.export

import android.content.Context
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.model.AccountCategory
import com.example.model.AlertSeverity
import com.example.model.AppLanguage
import com.example.model.FinancialSummary
import com.example.model.NumeralSystem
import com.example.model.ReportSettings
import com.example.model.VarianceItem
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin OOXML PowerPoint (.pptx) generator producing a valid widescreen 16:9 presentation
 * completely offline with zero external libraries.
 *
 * Full Arabic RTL support:
 * - Every Arabic paragraph specifies rtl="1" and algn="r" inside <a:pPr>.
 * - Every text run specifies lang="ar-SA" (or "en-US") and Arial in <a:latin>, <a:ea>, and <a:cs>.
 * - Every table sets rtl="1" on <a:tblPr> with spec-compliant logical column order (no double reversal).
 * - All tables and text boxes fit strictly within 16:9 slide bounds with >= 0.54 in safe horizontal margins.
 * - Numeric + currency tokens use separate <a:r> runs with LRM isolation on the signed number.
 */
object PptxReportExporter {

    private const val SLIDE_W = 12192000L // 13.333 in (16:9)
    private const val SLIDE_H = 6858000L  // 7.5 in
    private const val MARGIN_X = 500000L  // 0.547 in (>= 0.4 in safe margin on both sides)
    private const val CONTENT_W = SLIDE_W - MARGIN_X * 2L // 11,192,000 EMU (12.24 in)
    private const val FONT_AR = "Arial"
    private const val LRM = "\u200E"

    fun export(
        context: Context,
        summary: FinancialSummary,
        settings: ReportSettings,
        isApproved: Boolean = false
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

        val slides = mutableListOf<String>()
        slides.add(buildCoverSlide(settings, strings, isRtl, xmlLang, brandHex, goldHex))
        slides.add(
            buildKpiSlide(
                summary, settings, strings, isRtl, xmlLang,
                brandHex, lightHex, darkHex, mutedHex, goldHex, greenHex, redHex
            )
        )
        slides.add(
            buildIncomeSlide(
                summary, settings, strings, isRtl, xmlLang,
                brandHex, lightHex, darkHex, mutedHex, greenHex, redHex
            )
        )
        slides.add(
            buildBalanceSheetSlide(
                summary, settings, strings, isRtl, xmlLang,
                brandHex, lightHex, darkHex, mutedHex, greenHex, redHex
            )
        )

        if (summary.cashFlowEstimate != null) {
            slides.add(
                buildCashFlowSlide(
                    summary, settings, strings, isRtl, xmlLang,
                    brandHex, lightHex, darkHex, mutedHex, greenHex, redHex
                )
            )
        }

        // Smart Variance pagination: 8 rows per slide with 11pt font and generous spacing
        if (summary.hasPreviousPeriod && summary.varianceItems.isNotEmpty()) {
            val topVariance = summary.varianceItems.take(16)
            val chunks = topVariance.chunked(8)
            chunks.forEachIndexed { idx, chunk ->
                val rawPart = "${idx + 1}/${chunks.size}"
                val partNum = NumberFormatters.localizeDigitsOnly(rawPart, settings.numeralSystem)
                val partLabel = if (chunks.size > 1) {
                    " (${if (isRtl) "$LRM$partNum$LRM" else partNum})"
                } else {
                    ""
                }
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
                        hasMoreInPdf = summary.varianceItems.size > 16 && idx == chunks.lastIndex
                    )
                )
            }
        }

        slides.add(
            buildAlertsNotesSlide(
                summary, settings, strings, isRtl, xmlLang,
                brandHex, lightHex, darkHex, mutedHex, goldHex
            )
        )

        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeDate = settings.reportDate.replace(Regex("[^0-9A-Za-z_-]"), "_").ifBlank { "presentation" }
        val file = File(outDir, "Mizan_Presentation_$safeDate.pptx")

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            fun put(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            val outputSlides = if (isApproved) slides else slides.map { slide ->
                addDraftWatermark(slide, isRtl, xmlLang)
            }

            put("[Content_Types].xml", contentTypesXml(outputSlides.size))
            put("_rels/.rels", rootRelsXml())
            put("docProps/core.xml", corePropsXml(settings.reportTitle, settings.companyName, settings.reportDate))
            put("docProps/app.xml", appPropsXml(outputSlides.size))
            put("ppt/presentation.xml", presentationXml(outputSlides.size, xmlLang))
            put("ppt/_rels/presentation.xml.rels", presentationRelsXml(outputSlides.size))
            put("ppt/theme/theme1.xml", themeXml(brandHex, goldHex))
            put("ppt/slideMasters/slideMaster1.xml", slideMasterXml())
            put("ppt/slideMasters/_rels/slideMaster1.xml.rels", slideMasterRelsXml())
            put("ppt/slideLayouts/slideLayout1.xml", slideLayoutXml())
            put("ppt/slideLayouts/_rels/slideLayout1.xml.rels", slideLayoutRelsXml())

            outputSlides.forEachIndexed { idx, xml ->
                val num = idx + 1
                put("ppt/slides/slide$num.xml", xml)
                put("ppt/slides/_rels/slide$num.xml.rels", slideRelsXml())
            }
        }
        return file
    }

    private fun addDraftWatermark(slideXml: String, isRtl: Boolean, xmlLang: String): String {
        val rtlAttr = if (isRtl) "1" else "0"
        val align = "ctr"
        val label = if (isRtl) "مسودة – غير معتمد" else "DRAFT – NOT APPROVED"
        val bannerY = SLIDE_H - 420000L
        val banner = rectShape(900, MARGIN_X, bannerY, CONTENT_W, 300000L, "FDECEB")
        val text = textBox(
            901,
            MARGIN_X + 100000L,
            bannerY + 30000L,
            CONTENT_W - 200000L,
            245000L,
            label,
            1450,
            "B42318",
            true,
            align,
            rtlAttr,
            xmlLang
        )
        val closingTag = "</p:spTree>"
        require(slideXml.contains(closingTag)) { "Invalid PPTX slide: shape tree closing tag is missing." }
        return slideXml.replace(closingTag, banner + text + closingTag)
    }

    private fun isolateNum(raw: String, isRtl: Boolean): String =
        if (isRtl) "$LRM$raw$LRM" else raw

    private fun moneyParts(value: Double, numerals: NumeralSystem, currency: String, isRtl: Boolean): Pair<String, String> {
        val core = isolateNum(NumberFormatters.formatMoney(value, numerals, currency = ""), isRtl)
        return core to currency.trim()
    }

    private fun compactParts(value: Double, numerals: NumeralSystem, isRtl: Boolean): String =
        isolateNum(NumberFormatters.formatCompact(value, numerals, currency = ""), isRtl)

    private fun pctText(value: Double?, numerals: NumeralSystem, showSign: Boolean, isRtl: Boolean): String {
        val raw = NumberFormatters.formatPercent(value, numerals, showSign)
        return if (raw == "—") raw else isolateNum(raw, isRtl)
    }

    private fun ratioText(value: Double?, numerals: NumeralSystem, isRtl: Boolean): String {
        val raw = NumberFormatters.formatRatio(value, numerals)
        return if (raw == "—") raw else isolateNum(raw, isRtl)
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
        val textX = MARGIN_X + 350000L
        val textW = CONTENT_W - 700000L
        val shapes = buildString {
            append(rectShape(2, 0, 0, SLIDE_W, SLIDE_H, brandHex))
            append(rectShape(3, 0, SLIDE_H - 220000L, SLIDE_W, 220000L, goldHex))
            append(rectShape(4, if (isRtl) SLIDE_W - 260000L else 0L, 0, 260000L, SLIDE_H, goldHex))
            append(textBox(5, textX, 1950000, textW, 1100000, settings.reportTitle, 4000, "FFFFFF", true, align, rtlAttr, xmlLang))
            append(textBox(6, textX, 3250000, textW, 700000, settings.companyName, 2400, "E6F2EC", true, align, rtlAttr, xmlLang))
            val dateVal = isolateNum(NumberFormatters.localizeDigitsOnly(settings.reportDate, settings.numeralSystem), isRtl)
            val dateLine = "${strings.reportDateLabel}: $dateVal"
            append(textBox(7, textX, 4250000, textW, 450000, dateLine, 1600, "CBE2D7", false, align, rtlAttr, xmlLang))
            append(textBox(8, textX, 4950000, textW, 450000, strings.privacyBadge, 1300, "F5DF9D", true, align, rtlAttr, xmlLang))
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
        redHex: String
    ): String {
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"

        data class KpiCell(val title: String, val num: String, val suffix: String, val accent: String)

        fun moneyKpi(title: String, v: Double, accent: String): KpiCell {
            val (n, c) = moneyParts(v, settings.numeralSystem, settings.currencyLabel, isRtl)
            return KpiCell(title, n, c, accent)
        }

        val kpis = listOf(
            moneyKpi(strings.kpiTotalAssets, summary.totalAssets, brandHex),
            moneyKpi(strings.kpiTotalLiabilities, summary.totalLiabilities, darkHex),
            moneyKpi(strings.kpiEquity, summary.totalEquityWithProfit, brandHex),
            moneyKpi(strings.kpiRevenue, summary.revenue, greenHex),
            moneyKpi(strings.kpiNetProfit, summary.netProfit, if (summary.netProfit >= 0) greenHex else redHex),
            KpiCell(strings.kpiGrossMargin, pctText(summary.grossProfitMargin, settings.numeralSystem, false, isRtl), "", brandHex),
            KpiCell(strings.kpiNetMargin, pctText(summary.netProfitMargin, settings.numeralSystem, false, isRtl), "", if ((summary.netProfitMargin ?: 0.0) >= 0) greenHex else redHex),
            KpiCell(strings.kpiCurrentRatio, ratioText(summary.currentRatio, settings.numeralSystem, isRtl), "", goldHex),
            KpiCell(strings.kpiDebtRatio, pctText(summary.debtRatio, settings.numeralSystem, false, isRtl), "", darkHex)
        )

        val shapes = buildString {
            append(slideHeader(strings.kpiSectionTitle, settings.companyName, brandHex, goldHex, mutedHex, isRtl, xmlLang))
            val gapX = 280000L
            val gapY = 260000L
            val cardW = (CONTENT_W - gapX * 2L) / 3L // 3,544,000 EMU (~3.88 in)
            val cardH = 1360000L
            val startY = 1400000L
            var id = 10
            kpis.forEachIndexed { i, kpi ->
                val col = i % 3
                val vCol = if (isRtl) 2 - col else col
                val row = i / 3
                val x = MARGIN_X + vCol * (cardW + gapX)
                val y = startY + row * (cardH + gapY)
                append(rectShape(id++, x, y, cardW, cardH, lightHex))
                append(rectShape(id++, x, y, cardW, 75000L, kpi.accent))
                append(textBox(id++, x + 150000, y + 200000, cardW - 300000, 380000, kpi.title, 1250, mutedHex, false, align, rtlAttr, xmlLang))
                val valRuns = buildValueRuns(kpi.num, kpi.suffix, 1850, kpi.accent, true, xmlLang)
                append(runsTextBox(id++, x + 150000, y + 660000, cardW - 300000, 520000, valRuns, align, rtlAttr))
            }
            val statusRuns = if (summary.isTrialBalanced) {
                listOf(textRun(strings.tbBalanced, 1250, greenHex, true, xmlLang))
            } else {
                val (diffNum, diffCur) = moneyParts(summary.trialBalanceDiff, settings.numeralSystem, settings.currencyLabel, isRtl)
                listOf(
                    textRun("${strings.tbUnbalanced} (", 1250, redHex, true, xmlLang),
                    textRun(diffNum, 1250, redHex, true, xmlLang),
                    if (diffCur.isNotBlank()) textRun(" $diffCur", 1250, redHex, true, xmlLang) else "",
                    textRun(")", 1250, redHex, true, xmlLang)
                ).filter { it.isNotEmpty() }
            }
            append(runsTextBox(id, MARGIN_X, 6160000, CONTENT_W, 420000, statusRuns, align, rtlAttr))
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
        redHex: String
    ): String {
        fun row(label: String, amount: Double, color: String): StatementRow {
            val (n, c) = moneyParts(amount, settings.numeralSystem, settings.currencyLabel, isRtl)
            return StatementRow(label, n, c, color)
        }
        val grossLabel = "${strings.grossProfit} (${pctText(summary.grossProfitMargin, settings.numeralSystem, false, isRtl)})"
        val netLabel = "${strings.netProfitLine} (${pctText(summary.netProfitMargin, settings.numeralSystem, false, isRtl)})"
        val rows = listOf(
            row(AccountCategory.REVENUE.label(settings.language), summary.revenue, darkHex),
            row(AccountCategory.COST_OF_SALES.label(settings.language), -summary.costOfSales, redHex),
            row(grossLabel, summary.grossProfit, brandHex),
            row(AccountCategory.OPERATING_EXPENSES.label(settings.language), -summary.operatingExpenses, redHex),
            row(strings.operatingProfit, summary.operatingProfit, darkHex),
            row(AccountCategory.OTHER_EXPENSES.label(settings.language), -summary.otherExpenses, redHex),
            row(netLabel, summary.netProfit, if (summary.netProfit >= 0) greenHex else redHex)
        )
        val shapes = buildString {
            append(slideHeader(strings.tabIncomeStatement, settings.companyName, brandHex, "C4962C", mutedHex, isRtl, xmlLang))
            append(simpleTwoColTable(10, MARGIN_X, 1460000, CONTENT_W, 550000, strings.accountCol, strings.totalLine, rows, isRtl, xmlLang, brandHex, lightHex, darkHex))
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
        redHex: String
    ): String {
        fun row(label: String, amount: Double, color: String): StatementRow {
            val (n, c) = moneyParts(amount, settings.numeralSystem, settings.currencyLabel, isRtl)
            return StatementRow(label, n, c, color)
        }
        val rows = listOf(
            row(AccountCategory.CURRENT_ASSETS.label(settings.language), summary.currentAssets, darkHex),
            row(AccountCategory.NON_CURRENT_ASSETS.label(settings.language), summary.nonCurrentAssets, darkHex),
            row(strings.kpiTotalAssets, summary.totalAssets, brandHex),
            row(AccountCategory.CURRENT_LIABILITIES.label(settings.language), summary.currentLiabilities, darkHex),
            row(AccountCategory.NON_CURRENT_LIABILITIES.label(settings.language), summary.nonCurrentLiabilities, darkHex),
            row(strings.kpiTotalLiabilities, summary.totalLiabilities, darkHex),
            row(AccountCategory.EQUITY.label(settings.language), summary.baseEquity, darkHex),
            row(strings.currentPeriodNetProfit, summary.netProfit, if (summary.netProfit >= 0) greenHex else redHex),
            row(strings.totalLiabEquity, summary.totalLiabilitiesAndEquity, brandHex)
        )
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val shapes = buildString {
            append(slideHeader(strings.tabBalanceSheet, settings.companyName, brandHex, "C4962C", mutedHex, isRtl, xmlLang))
            // Header + 9 rows = 10 rows * 440,000 = 4,400,000 -> ends at y = 5,720,000
            append(simpleTwoColTable(10, MARGIN_X, 1320000, CONTENT_W, 440000, strings.accountCol, strings.totalLine, rows, isRtl, xmlLang, brandHex, lightHex, darkHex))
            val checkRuns = if (summary.isBalanceSheetBalanced) {
                listOf(textRun(strings.bsBalanced, 1250, greenHex, true, xmlLang))
            } else {
                val (diffNum, diffCur) = moneyParts(summary.balanceSheetDiff, settings.numeralSystem, settings.currencyLabel, isRtl)
                listOf(
                    textRun("${strings.bsUnbalanced}: ", 1250, redHex, true, xmlLang),
                    textRun(diffNum, 1250, redHex, true, xmlLang),
                    if (diffCur.isNotBlank()) textRun(" $diffCur", 1250, redHex, true, xmlLang) else ""
                ).filter { it.isNotEmpty() }
            }
            append(runsTextBox(20, MARGIN_X, 6020000, CONTENT_W, 440000, checkRuns, align, rtlAttr))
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
        redHex: String
    ): String {
        val cf = summary.cashFlowEstimate ?: return wrapSlide("")
        fun row(label: String, amount: Double, color: String): StatementRow {
            val (n, c) = moneyParts(amount, settings.numeralSystem, settings.currencyLabel, isRtl)
            return StatementRow(label, n, c, color)
        }
        val cfRows = listOf(
            row(strings.cfOperating, cf.operatingCashFlow, if (cf.operatingCashFlow >= 0) greenHex else redHex),
            row(strings.cfInvesting, cf.investingCashFlow, if (cf.investingCashFlow >= 0) greenHex else redHex),
            row(strings.cfFinancing, cf.financingCashFlow, if (cf.financingCashFlow >= 0) greenHex else redHex),
            row(strings.cfNetChange, cf.netCashChange, brandHex),
            row(strings.cfOpening, cf.openingCash, darkHex),
            row(strings.cfEstClosing, cf.estimatedClosingCash, darkHex),
            row(strings.cfActualClosing, cf.actualClosingCash, greenHex)
        )
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val shapes = buildString {
            append(slideHeader("${strings.tabCashFlow} — ${strings.cfEstimatedBadge}", settings.companyName, brandHex, "C4962C", mutedHex, isRtl, xmlLang))
            // Header + 7 rows = 8 rows * 490,000 = 3,920,000 -> ends at y = 5,280,000
            append(simpleTwoColTable(10, MARGIN_X, 1360000, CONTENT_W, 490000, strings.accountCol, strings.totalLine, cfRows, isRtl, xmlLang, brandHex, lightHex, darkHex))
            append(rectShape(14, MARGIN_X, 5780000, CONTENT_W, 640000, "FBF3DF"))
            append(textBox(15, MARGIN_X + 180000, 5880000, CONTENT_W - 360000, 440000, strings.cfDisclaimer, 1100, "7A5A0F", false, align, rtlAttr, xmlLang))
        }
        return wrapSlide(shapes)
    }

    private fun buildVarianceSlide(
        items: List<VarianceItem>,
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
        hasMoreInPdf: Boolean
    ): String {
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val cellSize = 1100 // 11pt across variance table so nothing clips on mobile viewers
        val rowH = 450000L
        val totalH = rowH * (items.size + 1)

        // Column widths sum EXACTLY to CONTENT_W (11,192,000 EMU = 12.24 in)
        val wAccount = 4692000L // 5.13 in
        val wCurr = 1950000L    // 2.13 in
        val wPrev = 1950000L    // 2.13 in
        val wChange = 2600000L  // 2.84 in

        // OOXML spec (ECMA-376 §21.1.3.15): When <a:tblPr rtl="1"> is set,
        // col 0 is rendered on the RIGHT edge. Keep columns in logical order (NO double reversal!).
        val gridCols = """<a:gridCol w="$wAccount"/><a:gridCol w="$wCurr"/><a:gridCol w="$wPrev"/><a:gridCol w="$wChange"/>"""

        val sb = StringBuilder()
        sb.append(slideHeader(title, settings.companyName, brandHex, "C4962C", mutedHex, isRtl, xmlLang))
        sb.append(
            """<p:graphicFrame>
              <p:nvGraphicFramePr>
                <p:cNvPr id="10" name="VarianceTable"/>
                <p:cNvGraphicFramePr><a:graphicFrameLocks noGrp="1"/></p:cNvGraphicFramePr>
                <p:nvPr/>
              </p:nvGraphicFramePr>
              <p:xfrm><a:off x="$MARGIN_X" y="1360000"/><a:ext cx="$CONTENT_W" cy="$totalH"/></p:xfrm>
              <a:graphic>
                <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/table">
                  <a:tbl>
                    <a:tblPr firstRow="1" bandRow="1" rtl="$rtlAttr"/>
                    <a:tblGrid>$gridCols</a:tblGrid>"""
        )

        // Header row (logical order: Account, Current, Previous, Change %)
        sb.append("""<a:tr h="$rowH">""")
        sb.append(tableCell(strings.accountCol, brandHex, "FFFFFF", true, align, rtlAttr, xmlLang, cellSize, tight = true))
        sb.append(tableCell(strings.currentPeriod, brandHex, "FFFFFF", true, align, rtlAttr, xmlLang, cellSize, tight = true))
        sb.append(tableCell(strings.previousPeriod, brandHex, "FFFFFF", true, align, rtlAttr, xmlLang, cellSize, tight = true))
        sb.append(tableCell("${strings.changeCol} (%)", brandHex, "FFFFFF", true, align, rtlAttr, xmlLang, cellSize, tight = true))
        sb.append("</a:tr>")

        items.forEachIndexed { idx, item ->
            val bg = if (idx % 2 == 1) lightHex else "FFFFFF"
            val chColor = if (item.changeAmount >= 0) greenHex else redHex
            val currTxt = compactParts(item.currentAmount, settings.numeralSystem, isRtl)
            val prevTxt = compactParts(item.previousAmount, settings.numeralSystem, isRtl)
            val chNum = compactParts(item.changeAmount, settings.numeralSystem, isRtl)
            val chPct = pctText(item.changePercent, settings.numeralSystem, true, isRtl)
            val codeTxt = isolateNum(NumberFormatters.localizeDigitsOnly(item.code, settings.numeralSystem), isRtl)
            val accLabel = "$codeTxt - ${item.name}"

            val changeRuns = listOf(
                textRun(chNum, cellSize, chColor, true, xmlLang),
                textRun(" (", cellSize, chColor, true, xmlLang),
                textRun(chPct, cellSize, chColor, true, xmlLang),
                textRun(")", cellSize, chColor, true, xmlLang)
            )

            sb.append("""<a:tr h="$rowH">""")
            sb.append(tableCell(accLabel, bg, darkHex, false, align, rtlAttr, xmlLang, cellSize, tight = true))
            sb.append(tableCell(currTxt, bg, darkHex, true, align, rtlAttr, xmlLang, cellSize, tight = true))
            sb.append(tableCell(prevTxt, bg, mutedHex, false, align, rtlAttr, xmlLang, cellSize, tight = true))
            sb.append(runsTableCell(changeRuns, bg, align, rtlAttr, tight = true))
            sb.append("</a:tr>")
        }
        sb.append("</a:tbl></a:graphicData></a:graphic></p:graphicFrame>")

        if (hasMoreInPdf) {
            val note = if (isRtl) {
                "ملاحظة: يتم عرض أبرز ${isolateNum(NumberFormatters.localizeDigitsOnly("16", settings.numeralSystem), true)} بنداً هنا؛ التفاصيل الكاملة متوفرة في تقرير PDF."
            } else {
                "Note: Showing top 16 accounts by absolute variance. See full list in PDF report."
            }
            // Table ends at 1,360,000 + 9 * 450,000 = 5,410,000 -> note safely at 5,980,000 (ends 6,440,000 < 6,858,000)
            sb.append(textBox(20, MARGIN_X, 5980000, CONTENT_W, 460000, note, 1100, mutedHex, false, align, rtlAttr, xmlLang))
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
            var y = 1380000L
            var id = 10
            if (summary.alerts.isEmpty()) {
                append(rectShape(id++, MARGIN_X, y, CONTENT_W, 800000, lightHex))
                append(textBox(id++, MARGIN_X + 220000, y + 200000, CONTENT_W - 440000, 450000, strings.alertsNone, 1600, "157347", true, align, rtlAttr, xmlLang))
            } else {
                val orderedAlerts = summary.alerts.sortedBy { alert ->
                    when (alert.severity) {
                        AlertSeverity.ERROR -> 0
                        AlertSeverity.WARNING -> 1
                        AlertSeverity.INFO -> 2
                    }
                }
                orderedAlerts.take(5).forEach { alert ->
                    val accent = when (alert.severity) {
                        AlertSeverity.ERROR -> "B42318"
                        AlertSeverity.WARNING -> "B76E00"
                        AlertSeverity.INFO -> "175CD3"
                    }
                    append(rectShape(id++, MARGIN_X, y, CONTENT_W, 740000, lightHex))
                    val barX = if (isRtl) MARGIN_X + CONTENT_W - 82000L else MARGIN_X
                    append(rectShape(id++, barX, y, 82000L, 740000, accent))
                    append(textBox(id++, MARGIN_X + 200000, y + 85000, CONTENT_W - 400000, 270000, alert.title(settings.language), 1280, accent, true, align, rtlAttr, xmlLang))
                    append(textBox(id++, MARGIN_X + 200000, y + 360000, CONTENT_W - 400000, 320000, alert.message(settings.language), 1080, darkHex, false, align, rtlAttr, xmlLang))
                    y += 830000L
                }
                val omittedCount = (orderedAlerts.size - 5).coerceAtLeast(0)
                if (omittedCount > 0) {
                    val omittedText = if (isRtl) {
                        "تنبيه: لم يتم عرض ${NumberFormatters.localizeDigitsOnly(omittedCount.toString(), settings.numeralSystem)} تنبيه إضافي في هذا العرض؛ راجع تقرير PDF للاطلاع على جميع التنبيهات."
                    } else {
                        "Notice: $omittedCount additional alert(s) are not shown in this presentation. Review the PDF report for the complete alert list."
                    }
                    append(rectShape(id++, MARGIN_X, 5500000, CONTENT_W, 260000, "FDECEB"))
                    append(textBox(id++, MARGIN_X + 120000, 5520000, CONTENT_W - 240000, 220000, omittedText, 950, "B42318", true, align, rtlAttr, xmlLang))
                }
            }
            append(rectShape(id++, MARGIN_X, 5830000, CONTENT_W, 570000, "FBF3DF"))
            append(textBox(id, MARGIN_X + 200000, 5900000, CONTENT_W - 400000, 420000, strings.pptxFontNote, 1050, "7A5A0F", true, align, rtlAttr, xmlLang))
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
        val titleW = 7900000L
        val companyW = 3000000L
        val titleX = if (isRtl) MARGIN_X + CONTENT_W - titleW else MARGIN_X
        val companyX = if (isRtl) MARGIN_X else MARGIN_X + CONTENT_W - companyW
        return buildString {
            append(rectShape(2, 0, 0, SLIDE_W, 130000L, brandHex))
            append(rectShape(3, 0, 130000L, SLIDE_W, 38000L, goldHex))
            append(textBox(4, titleX, 360000, titleW, 600000, title, 2300, brandHex, true, align, rtlAttr, xmlLang))
            append(textBox(5, companyX, 460000, companyW, 420000, company, 1200, mutedHex, false, oppAlign, rtlAttr, xmlLang))
            append(rectShape(6, MARGIN_X, 1050000, CONTENT_W, 18000L, "DCE2DA"))
        }
    }

    private data class StatementRow(
        val label: String,
        val numText: String,
        val currencyText: String,
        val valueColor: String
    )

    private fun simpleTwoColTable(
        id: Int,
        x: Long,
        y: Long,
        w: Long,
        rowH: Long,
        colHeaderLabel: String,
        colHeaderValue: String,
        rows: List<StatementRow>,
        isRtl: Boolean,
        xmlLang: String,
        brandHex: String,
        lightHex: String,
        darkHex: String
    ): String {
        val totalH = rowH * (rows.size + 1)
        val labelW = (w * 0.64).toLong()
        val valW = w - labelW
        val rtlAttr = if (isRtl) "1" else "0"
        val align = if (isRtl) "r" else "l"

        // OOXML spec: With rtl="1", col 0 appears on the RIGHT edge. Keep logical order (no double reversal).
        val gridCols = """<a:gridCol w="$labelW"/><a:gridCol w="$valW"/>"""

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
        sb.append(tableCell(colHeaderLabel, brandHex, "FFFFFF", true, align, rtlAttr, xmlLang, 1250))
        sb.append(tableCell(colHeaderValue, brandHex, "FFFFFF", true, align, rtlAttr, xmlLang, 1250))
        sb.append("</a:tr>")

        rows.forEachIndexed { idx, row ->
            val bg = if (idx % 2 == 1) lightHex else "FFFFFF"
            val valRuns = buildValueRuns(row.numText, row.currencyText, 1250, row.valueColor, true, xmlLang)
            sb.append("""<a:tr h="$rowH">""")
            sb.append(tableCell(row.label, bg, darkHex, false, align, rtlAttr, xmlLang, 1250))
            sb.append(runsTableCell(valRuns, bg, align, rtlAttr))
            sb.append("</a:tr>")
        }
        sb.append("</a:tbl></a:graphicData></a:graphic></p:graphicFrame>")
        return sb.toString()
    }

    private fun buildValueRuns(
        numText: String,
        currencyText: String,
        sizeHundredths: Int,
        colorHex: String,
        bold: Boolean,
        xmlLang: String
    ): List<String> = buildList {
        add(textRun(numText, sizeHundredths, colorHex, bold, xmlLang))
        if (currencyText.isNotBlank()) {
            add(textRun(" $currencyText", sizeHundredths, colorHex, bold, xmlLang))
        }
    }

    private fun textRun(
        text: String,
        sizeHundredths: Int,
        colorHex: String,
        bold: Boolean,
        xmlLang: String
    ): String {
        val bAttr = if (bold) "1" else "0"
        return """<a:r>
                <a:rPr lang="$xmlLang" sz="$sizeHundredths" b="$bAttr" dirty="0">
                  <a:solidFill><a:srgbClr val="$colorHex"/></a:solidFill>
                  <a:latin typeface="$FONT_AR"/>
                  <a:ea typeface="$FONT_AR"/>
                  <a:cs typeface="$FONT_AR"/>
                </a:rPr>
                <a:t>${xmlEsc(text)}</a:t>
              </a:r>"""
    }

    private fun tableCell(
        text: String,
        bgHex: String,
        fgHex: String,
        bold: Boolean,
        align: String,
        rtlAttr: String,
        xmlLang: String,
        fontSizeHundredths: Int = 1250,
        tight: Boolean = false
    ): String = runsTableCell(
        runs = listOf(textRun(text, fontSizeHundredths, fgHex, bold, xmlLang)),
        bgHex = bgHex,
        align = align,
        rtlAttr = rtlAttr,
        tight = tight
    )

    private fun runsTableCell(
        runs: List<String>,
        bgHex: String,
        align: String,
        rtlAttr: String,
        tight: Boolean = false
    ): String {
        val marLR = if (tight) 72000 else 100000
        val marTB = if (tight) 36000 else 48000
        return """<a:tc>
          <a:txBody>
            <a:bodyPr/>
            <a:lstStyle/>
            <a:p>
              <a:pPr algn="$align" rtl="$rtlAttr"/>
              ${runs.joinToString("")}
            </a:p>
          </a:txBody>
          <a:tcPr marL="$marLR" marR="$marLR" marT="$marTB" marB="$marTB" anchor="ctr">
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
        val paragraphs = text.split("\n").joinToString("") { line ->
            """<a:p>
              <a:pPr algn="$align" rtl="$rtlAttr"/>
              ${textRun(line, sizeHundredths, colorHex, bold, xmlLang)}
            </a:p>"""
        }
        return wrapTextBox(id, x, y, w, h, paragraphs)
    }

    private fun runsTextBox(
        id: Int,
        x: Long,
        y: Long,
        w: Long,
        h: Long,
        runs: List<String>,
        align: String,
        rtlAttr: String
    ): String {
        val paragraph = """<a:p>
              <a:pPr algn="$align" rtl="$rtlAttr"/>
              ${runs.joinToString("")}
            </a:p>"""
        return wrapTextBox(id, x, y, w, h, paragraph)
    }

    private fun wrapTextBox(id: Int, x: Long, y: Long, w: Long, h: Long, paragraphs: String): String =
        """<p:sp>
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

    private fun presentationXml(slideCount: Int, xmlLang: String): String = buildString {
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
        append("""<p:defaultTextStyle><a:defPPr><a:defRPr lang="$xmlLang"><a:latin typeface="$FONT_AR"/><a:ea typeface="$FONT_AR"/><a:cs typeface="$FONT_AR"/></a:defRPr></a:defPPr></p:defaultTextStyle>""")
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
      <a:majorFont><a:latin typeface="$FONT_AR"/><a:ea typeface="$FONT_AR"/><a:cs typeface="$FONT_AR"/></a:majorFont>
      <a:minorFont><a:latin typeface="$FONT_AR"/><a:ea typeface="$FONT_AR"/><a:cs typeface="$FONT_AR"/></a:minorFont>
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
