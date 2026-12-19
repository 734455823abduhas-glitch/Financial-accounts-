package com.example.export

import android.content.Context
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.model.AccountCategory
import com.example.model.AppLanguage
import com.example.model.FinancialSummary
import com.example.model.ReportSettings
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure Kotlin OOXML PowerPoint (.pptx) generator producing a valid 6-slide widescreen deck
 * completely offline with zero external libraries.
 */
object PptxReportExporter {

    private const val SLIDE_W = 12192000L // 13.333 in (16:9)
    private const val SLIDE_H = 6858000L  // 7.5 in

    fun export(
        context: Context,
        summary: FinancialSummary,
        settings: ReportSettings
    ): File {
        val strings = AppStrings(settings.language)
        val isRtl = settings.language == AppLanguage.AR
        val brandHex = String.format("%06X", (0xFFFFFFL and settings.brandColorHex))
        val lightHex = "F4F7F4"
        val darkHex = "13221C"
        val mutedHex = "4B5C54"
        val goldHex = "C4962C"
        val greenHex = "157347"
        val redHex = "B42318"

        fun money(v: Double): String =
            NumberFormatters.formatMoney(v, settings.numeralSystem, settings.currencyLabel)

        fun pct(v: Double?): String =
            NumberFormatters.formatPercent(v, settings.numeralSystem)

        fun ratio(v: Double?): String =
            NumberFormatters.formatRatio(v, settings.numeralSystem)

        val slides = listOf(
            buildCoverSlide(settings, strings, isRtl, brandHex, goldHex),
            buildKpiSlide(summary, settings, strings, isRtl, brandHex, lightHex, darkHex, mutedHex, goldHex, greenHex, redHex, ::money, ::pct, ::ratio),
            buildIncomeSlide(summary, settings, strings, isRtl, brandHex, lightHex, darkHex, greenHex, redHex, ::money),
            buildBalanceSheetSlide(summary, settings, strings, isRtl, brandHex, lightHex, darkHex, greenHex, redHex, ::money),
            buildCashFlowVarianceSlide(summary, settings, strings, isRtl, brandHex, lightHex, darkHex, mutedHex, greenHex, redHex, ::money),
            buildAlertsNotesSlide(summary, settings, strings, isRtl, brandHex, lightHex, darkHex, mutedHex, goldHex)
        )

        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeDate = settings.reportDate.replace(Regex("[^0-9A-Za-z_-]"), "_")
        val file = File(outDir, "Mizan_Presentation_$safeDate.pptx")

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            fun put(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            put("[Content_Types].xml", contentTypesXml(slides.size))
            put("_rels/.rels", rootRelsXml())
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
        brandHex: String,
        goldHex: String
    ): String {
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val shapes = buildString {
            // Full dark emerald background rect
            append(rectShape(2, 0, 0, SLIDE_W, SLIDE_H, brandHex))
            // Gold accent bar
            append(rectShape(3, 0, SLIDE_H - 220000L, SLIDE_W, 220000L, goldHex))
            // Subtle right/left vertical stripe
            append(rectShape(4, if (isRtl) SLIDE_W - 260000L else 0L, 0, 260000L, SLIDE_H, goldHex))
            // Title
            append(textBox(5, 900000, 1950000, 10400000, 1100000, settings.reportTitle, 4000, "FFFFFF", true, align, rtlAttr))
            // Company name
            append(textBox(6, 900000, 3250000, 10400000, 700000, settings.companyName, 2400, "E6F2EC", true, align, rtlAttr))
            // Date & Privacy badge
            val dateLine = "${strings.reportDateLabel}: ${NumberFormatters.localizeDigitsOnly(settings.reportDate, settings.numeralSystem)}"
            append(textBox(7, 900000, 4250000, 10400000, 450000, dateLine, 1600, "CBE2D7", false, align, rtlAttr))
            append(textBox(8, 900000, 4950000, 10400000, 450000, strings.privacyBadge, 1300, "F5DF9D", true, align, rtlAttr))
        }
        return wrapSlide(shapes)
    }

    private fun buildKpiSlide(
        summary: FinancialSummary,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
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
            append(slideHeader(strings.kpiSectionTitle, settings.companyName, brandHex, goldHex, mutedHex, isRtl))
            val startX = 750000L
            val startY = 1450000L
            val gapX = 320000L
            val gapY = 300000L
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
                append(textBox(id++, x + 180000, y + 230000, cardW - 360000, 380000, title, 1300, mutedHex, false, align, rtlAttr))
                append(textBox(id++, x + 180000, y + 650000, cardW - 360000, 520000, value, 2100, accent, true, align, rtlAttr))
            }
            val statusMsg = if (summary.isTrialBalanced) strings.tbBalanced else "${strings.tbUnbalanced} (${money(summary.trialBalanceDiff)})"
            append(textBox(id, 750000, 6200000, 10692000, 400000, statusMsg, 1200, if (summary.isTrialBalanced) greenHex else redHex, true, align, rtlAttr))
        }
        return wrapSlide(shapes)
    }

    private fun buildIncomeSlide(
        summary: FinancialSummary,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        brandHex: String,
        lightHex: String,
        darkHex: String,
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
            append(slideHeader(strings.tabIncomeStatement, settings.companyName, brandHex, "C4962C", "4B5C54", isRtl))
            append(simpleTwoColTable(10, 800000, 1500000, 10592000, 560000, strings.accountCol, strings.totalLine, rows, isRtl, brandHex, lightHex, darkHex))
        }
        return wrapSlide(shapes)
    }

    private fun buildBalanceSheetSlide(
        summary: FinancialSummary,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        brandHex: String,
        lightHex: String,
        darkHex: String,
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
            Triple(strings.totalLiabEquity, money(summary.totalLiabilitiesAndEquity), brandHex)
        )
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val shapes = buildString {
            append(slideHeader(strings.tabBalanceSheet, settings.companyName, brandHex, "C4962C", "4B5C54", isRtl))
            append(simpleTwoColTable(10, 800000, 1400000, 10592000, 500000, strings.accountCol, strings.totalLine, rows, isRtl, brandHex, lightHex, darkHex))
            val checkMsg = if (summary.isBalanceSheetBalanced) strings.bsBalanced else "${strings.bsUnbalanced}: ${money(summary.balanceSheetDiff)}"
            append(textBox(20, 6150000, 800000, 10592000, 400000, checkMsg, 1250, if (summary.isBalanceSheetBalanced) greenHex else redHex, true, align, rtlAttr))
        }
        return wrapSlide(shapes)
    }

    private fun buildCashFlowVarianceSlide(
        summary: FinancialSummary,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        brandHex: String,
        lightHex: String,
        darkHex: String,
        mutedHex: String,
        greenHex: String,
        redHex: String,
        money: (Double) -> String
    ): String {
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val shapes = buildString {
            append(slideHeader("${strings.tabCashFlow} & ${strings.tabVariance}", settings.companyName, brandHex, "C4962C", mutedHex, isRtl))
            val cf = summary.cashFlowEstimate
            if (cf != null) {
                val cfRows = listOf(
                    Triple(strings.cfOperating, money(cf.operatingCashFlow), if (cf.operatingCashFlow >= 0) greenHex else redHex),
                    Triple(strings.cfInvesting, money(cf.investingCashFlow), darkHex),
                    Triple(strings.cfFinancing, money(cf.financingCashFlow), darkHex),
                    Triple(strings.cfNetChange, money(cf.netCashChange), brandHex),
                    Triple(strings.cfActualClosing, money(cf.actualClosingCash), greenHex)
                )
                append(simpleTwoColTable(10, 800000, 1400000, 10592000, 500000, "${strings.tabCashFlow} (${strings.cfEstimatedBadge})", strings.totalLine, cfRows, isRtl, brandHex, lightHex, darkHex))
                append(textBox(15, 800000, 4700000, 10592000, 600000, strings.cfDisclaimer, 1100, mutedHex, false, align, rtlAttr))
            } else {
                append(textBox(10, 800000, 2200000, 10592000, 900000, strings.cfEmpty, 1600, mutedHex, false, align, rtlAttr))
            }

            if (summary.varianceItems.isNotEmpty()) {
                val topVar = summary.varianceItems.take(3).joinToString("\n") { item ->
                    "• ${item.name}: ${NumberFormatters.formatCompact(item.changeAmount, settings.numeralSystem)} (${NumberFormatters.formatPercent(item.changePercent, settings.numeralSystem, true)})"
                }
                append(textBox(20, 800000, 5350000, 10592000, 1150000, topVar, 1250, darkHex, false, align, rtlAttr))
            }
        }
        return wrapSlide(shapes)
    }

    private fun buildAlertsNotesSlide(
        summary: FinancialSummary,
        settings: ReportSettings,
        strings: AppStrings,
        isRtl: Boolean,
        brandHex: String,
        lightHex: String,
        darkHex: String,
        mutedHex: String,
        goldHex: String
    ): String {
        val align = if (isRtl) "r" else "l"
        val rtlAttr = if (isRtl) "1" else "0"
        val shapes = buildString {
            append(slideHeader(strings.alertsTitle, settings.companyName, brandHex, goldHex, mutedHex, isRtl))
            var y = 1450000L
            var id = 10
            if (summary.alerts.isEmpty()) {
                append(rectShape(id++, 800000, y, 10592000, 800000, lightHex))
                append(textBox(id++, 1050000, y + 200000, 10100000, 450000, strings.alertsNone, 1600, "157347", true, align, rtlAttr))
            } else {
                summary.alerts.take(5).forEach { alert ->
                    val accent = when (alert.severity) {
                        com.example.model.AlertSeverity.ERROR -> "B42318"
                        com.example.model.AlertSeverity.WARNING -> "B76E00"
                        com.example.model.AlertSeverity.INFO -> "175CD3"
                    }
                    append(rectShape(id++, 800000, y, 10592000, 740000, lightHex))
                    append(rectShape(id++, if (isRtl) 11310000L else 800000L, y, 82000L, 740000, accent))
                    append(textBox(id++, 1020000, y + 100000, 10100000, 260000, alert.title(settings.language), 1350, accent, true, align, rtlAttr))
                    append(textBox(id++, 1020000, y + 370000, 10100000, 300000, alert.message(settings.language), 1100, darkHex, false, align, rtlAttr))
                    y += 850000L
                }
            }
            // Font review note at bottom
            append(rectShape(id++, 800000, 5880000, 10592000, 620000, "FBF3DF"))
            append(textBox(id, 1000000, 6000000, 10192000, 400000, strings.pptxFontNote, 1100, "7A5A0F", true, align, rtlAttr))
        }
        return wrapSlide(shapes)
    }

    private fun slideHeader(
        title: String,
        company: String,
        brandHex: String,
        goldHex: String,
        mutedHex: String,
        isRtl: Boolean
    ): String {
        val align = if (isRtl) "r" else "l"
        val oppAlign = if (isRtl) "l" else "r"
        val rtlAttr = if (isRtl) "1" else "0"
        return buildString {
            append(rectShape(2, 0, 0, SLIDE_W, 130000L, brandHex))
            append(rectShape(3, 0, 130000L, SLIDE_W, 38000L, goldHex))
            append(textBox(4, if (isRtl) 3800000 else 750000, 390000, 7600000, 600000, title, 2500, brandHex, true, align, rtlAttr))
            append(textBox(5, if (isRtl) 750000 else 8600000, 490000, 2900000, 420000, company, 1200, mutedHex, false, oppAlign, rtlAttr))
            append(rectShape(6, 750000, 1080000, 10692000, 18000L, "DCE2DA"))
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
                    <a:tblPr firstRow="1" bandRow="1"/>
                    <a:tblGrid>$gridCols</a:tblGrid>"""
        )

        // Header row
        sb.append("""<a:tr h="$rowH">""")
        if (isRtl) {
            sb.append(tableCell(colHeaderValue, brandHex, "FFFFFF", true, "l", rtlAttr))
            sb.append(tableCell(colHeaderLabel, brandHex, "FFFFFF", true, "r", rtlAttr))
        } else {
            sb.append(tableCell(colHeaderLabel, brandHex, "FFFFFF", true, "l", rtlAttr))
            sb.append(tableCell(colHeaderValue, brandHex, "FFFFFF", true, "r", rtlAttr))
        }
        sb.append("</a:tr>")

        rows.forEachIndexed { idx, (label, value, valueColor) ->
            val bg = if (idx % 2 == 1) lightHex else "FFFFFF"
            sb.append("""<a:tr h="$rowH">""")
            if (isRtl) {
                sb.append(tableCell(value, bg, valueColor, true, "l", "0"))
                sb.append(tableCell(label, bg, darkHex, false, "r", rtlAttr))
            } else {
                sb.append(tableCell(label, bg, darkHex, false, "l", rtlAttr))
                sb.append(tableCell(value, bg, valueColor, true, "r", "0"))
            }
            sb.append("</a:tr>")
        }
        sb.append("</a:tbl></a:graphicData></a:graphic></p:graphicFrame>")
        return sb.toString()
    }

    private fun tableCell(text: String, bgHex: String, fgHex: String, bold: Boolean, align: String, rtlAttr: String): String {
        val bAttr = if (bold) "1" else "0"
        return """<a:tc>
          <a:txBody>
            <a:bodyPr/>
            <a:lstStyle/>
            <a:p>
              <a:pPr algn="$align" rtl="$rtlAttr"/>
              <a:r>
                <a:rPr lang="ar-SA" sz="1300" b="$bAttr" dirty="0">
                  <a:solidFill><a:srgbClr val="$fgHex"/></a:solidFill>
                  <a:latin typeface="Arial"/><a:cs typeface="Arial"/>
                </a:rPr>
                <a:t>${xmlEsc(text)}</a:t>
              </a:r>
            </a:p>
          </a:txBody>
          <a:tcPr marL="120000" marR="120000" marT="60000" marB="60000" anchor="ctr">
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
        rtlAttr: String
    ): String {
        val bAttr = if (bold) "1" else "0"
        val paragraphs = text.split("\n").joinToString("") { line ->
            """<a:p>
              <a:pPr algn="$align" rtl="$rtlAttr"/>
              <a:r>
                <a:rPr lang="ar-SA" sz="$sizeHundredths" b="$bAttr" dirty="0">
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
</Relationships>"""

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
