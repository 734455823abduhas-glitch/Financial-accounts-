package com.example.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.model.AccountCategory
import com.example.model.AlertSeverity
import com.example.model.AppLanguage
import com.example.model.FinancialSummary
import com.example.model.ReportSettings
import java.io.File
import java.io.FileOutputStream

object PdfReportExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 34f
    private const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2

    fun export(
        context: Context,
        summary: FinancialSummary,
        settings: ReportSettings
    ): File {
        val strings = AppStrings(settings.language)
        val isRtl = settings.language == AppLanguage.AR
        val brandColor = settings.brandColorHex.toInt()
        val lightBrandBg = blendWithWhite(brandColor, 0.90f)
        val goldAccent = Color.parseColor("#C4962C")
        val darkInk = Color.parseColor("#13221C")
        val mutedInk = Color.parseColor("#4B5C54")
        val dividerColor = Color.parseColor("#DCE2DA")
        val positiveColor = Color.parseColor("#157347")
        val negativeColor = Color.parseColor("#B42318")
        val warningColor = Color.parseColor("#B76E00")

        val baseTypeface = ResourcesCompat.getFont(context, R.font.cairo) ?: Typeface.SANS_SERIF
        val boldTypeface = Typeface.create(baseTypeface, Typeface.BOLD)
        val logoBitmap = loadLogoBitmap(context, settings.logoUri)

        val pdf = PdfDocument()

        fun money(v: Double): String =
            NumberFormatters.formatMoney(v, settings.numeralSystem, settings.currencyLabel)

        fun pct(v: Double?): String =
            NumberFormatters.formatPercent(v, settings.numeralSystem)

        fun ratio(v: Double?): String =
            NumberFormatters.formatRatio(v, settings.numeralSystem)

        fun drawText(
            canvas: Canvas,
            text: String,
            x: Float,
            y: Float,
            width: Float,
            sizeSp: Float,
            color: Int,
            bold: Boolean = false,
            align: Layout.Alignment? = null
        ): Float {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = sizeSp
                typeface = if (bold) boldTypeface else baseTypeface
            }
            val resolvedAlign = align ?: if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            val dir = if (isRtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, width.toInt().coerceAtLeast(10))
                .setAlignment(resolvedAlign)
                .setTextDirection(dir)
                .setIncludePad(false)
                .build()
            canvas.save()
            canvas.translate(x, y)
            layout.draw(canvas)
            canvas.restore()
            return layout.height.toFloat()
        }

        fun drawFooter(canvas: Canvas, pageNum: Int, totalPages: Int) {
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = dividerColor
                strokeWidth = 0.8f
            }
            canvas.drawLine(MARGIN, PAGE_HEIGHT - 38f, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 38f, linePaint)
            val footerLeft = "${settings.companyName}  •  ${settings.reportDate}"
            drawText(canvas, footerLeft, MARGIN, PAGE_HEIGHT - 30f, CONTENT_WIDTH * 0.72f, 8f, mutedInk)
            val pageText = NumberFormatters.localizeDigitsOnly("$pageNum / $totalPages", settings.numeralSystem)
            drawText(
                canvas,
                pageText,
                MARGIN + CONTENT_WIDTH * 0.72f,
                PAGE_HEIGHT - 30f,
                CONTENT_WIDTH * 0.28f,
                8f,
                mutedInk,
                bold = true,
                align = if (isRtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE
            )
        }

        fun drawPageHeader(canvas: Canvas, title: String) {
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = brandColor }
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 6f, barPaint)
            drawText(canvas, title, MARGIN, 24f, CONTENT_WIDTH * 0.7f, 15f, brandColor, bold = true)
            drawText(
                canvas,
                settings.companyName,
                MARGIN + CONTENT_WIDTH * 0.7f,
                28f,
                CONTENT_WIDTH * 0.3f,
                9f,
                mutedInk,
                align = if (isRtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE
            )
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = dividerColor
                strokeWidth = 1f
            }
            canvas.drawLine(MARGIN, 52f, PAGE_WIDTH - MARGIN, 52f, linePaint)
        }

        fun drawTableRow(
            canvas: Canvas,
            y: Float,
            label: String,
            valueText: String,
            rowBg: Int? = null,
            textColor: Int = darkInk,
            valueColor: Int = darkInk,
            bold: Boolean = false
        ): Float {
            val rowHeight = 22f
            if (rowBg != null) {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rowBg }
                canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, bgPaint)
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = dividerColor
                strokeWidth = 0.5f
            }
            canvas.drawLine(MARGIN, y + rowHeight, PAGE_WIDTH - MARGIN, y + rowHeight, linePaint)

            val valWidth = CONTENT_WIDTH * 0.34f
            val labelWidth = CONTENT_WIDTH * 0.64f
            if (isRtl) {
                drawText(canvas, valueText, MARGIN + 6f, y + 5f, valWidth - 8f, 9f, valueColor, bold = bold, align = Layout.Alignment.ALIGN_NORMAL)
                drawText(canvas, label, MARGIN + valWidth + 4f, y + 5f, labelWidth - 8f, 9f, textColor, bold = bold, align = Layout.Alignment.ALIGN_OPPOSITE)
            } else {
                drawText(canvas, label, MARGIN + 6f, y + 5f, labelWidth - 8f, 9f, textColor, bold = bold, align = Layout.Alignment.ALIGN_NORMAL)
                drawText(canvas, valueText, MARGIN + labelWidth + 4f, y + 5f, valWidth - 8f, 9f, valueColor, bold = bold, align = Layout.Alignment.ALIGN_OPPOSITE)
            }
            return y + rowHeight
        }

        val totalPages = if (summary.hasPreviousPeriod) 3 else 2

        // ============================================================
        // PAGE 1: Cover Banner, Balance Check, KPI Grid, Smart Alerts
        // ============================================================
        val page1 = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create())
        val c1 = page1.canvas
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Hero Banner Header
        paint.color = brandColor
        c1.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 170f, paint)
        paint.color = goldAccent
        c1.drawRect(0f, 166f, PAGE_WIDTH.toFloat(), 170f, paint)

        // Logo if provided
        if (logoBitmap != null) {
            val destSize = 54f
            val logoX = if (isRtl) MARGIN else PAGE_WIDTH - MARGIN - destSize
            val logoRect = RectF(logoX, 34f, logoX + destSize, 34f + destSize)
            paint.color = Color.WHITE
            c1.drawRoundRect(logoRect, 10f, 10f, paint)
            c1.drawBitmap(logoBitmap, null, RectF(logoRect.left + 4, logoRect.top + 4, logoRect.right - 4, logoRect.bottom - 4), null)
        }

        val textAreaW = if (logoBitmap != null) CONTENT_WIDTH - 72f else CONTENT_WIDTH
        val textAreaX = if (logoBitmap != null && !isRtl) MARGIN else if (logoBitmap != null && isRtl) MARGIN + 72f else MARGIN

        drawText(c1, settings.reportTitle, textAreaX, 38f, textAreaW, 22f, Color.WHITE, bold = true)
        drawText(c1, settings.companyName, textAreaX, 74f, textAreaW, 13f, Color.parseColor("#E6F2EC"), bold = true)
        val dateText = "${strings.reportDateLabel}: ${NumberFormatters.localizeDigitsOnly(settings.reportDate, settings.numeralSystem)}"
        drawText(c1, dateText, textAreaX, 104f, textAreaW, 9.5f, Color.parseColor("#CDE3D8"))
        drawText(c1, strings.privacyBadge, textAreaX, 130f, textAreaW, 8.5f, Color.parseColor("#F5DF9D"), bold = true)

        var y = 192f

        // Trial Balance Status Box
        val statusBg = if (summary.isTrialBalanced) Color.parseColor("#E4F4EC") else Color.parseColor("#FDECEB")
        val statusFg = if (summary.isTrialBalanced) positiveColor else negativeColor
        paint.color = statusBg
        c1.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 50f), 10f, 10f, paint)
        paint.color = statusFg
        c1.drawRoundRect(RectF(MARGIN, y, MARGIN + 5f, y + 50f), 3f, 3f, paint)

        drawText(
            c1,
            if (summary.isTrialBalanced) strings.tbBalanced else strings.tbUnbalanced,
            MARGIN + 14f,
            y + 9f,
            CONTENT_WIDTH - 28f,
            10.5f,
            statusFg,
            bold = true
        )
        val totalsLine = "${strings.totalDebit}: ${money(summary.totalDebit)}   |   ${strings.totalCredit}: ${money(summary.totalCredit)}   |   ${strings.difference}: ${money(summary.trialBalanceDiff)}"
        drawText(c1, totalsLine, MARGIN + 14f, y + 29f, CONTENT_WIDTH - 28f, 8.5f, darkInk)
        y += 70f

        // KPI Grid (3x3)
        drawText(c1, strings.kpiSectionTitle, MARGIN, y, CONTENT_WIDTH, 13f, brandColor, bold = true)
        y += 24f

        val kpis = listOf(
            strings.kpiTotalAssets to money(summary.totalAssets),
            strings.kpiTotalLiabilities to money(summary.totalLiabilities),
            strings.kpiEquity to money(summary.totalEquityWithProfit),
            strings.kpiRevenue to money(summary.revenue),
            strings.kpiNetProfit to money(summary.netProfit),
            strings.kpiGrossMargin to pct(summary.grossProfitMargin),
            strings.kpiNetMargin to pct(summary.netProfitMargin),
            strings.kpiCurrentRatio to ratio(summary.currentRatio),
            strings.kpiDebtRatio to pct(summary.debtRatio)
        )

        val gap = 10f
        val cardW = (CONTENT_WIDTH - gap * 2) / 3f
        val cardH = 58f
        kpis.forEachIndexed { idx, (label, value) ->
            val col = idx % 3
            val visualCol = if (isRtl) 2 - col else col
            val row = idx / 3
            val cx = MARGIN + visualCol * (cardW + gap)
            val cy = y + row * (cardH + gap)

            paint.color = Color.parseColor("#F5F7F4")
            c1.drawRoundRect(RectF(cx, cy, cx + cardW, cy + cardH), 8f, 8f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.8f
            paint.color = dividerColor
            c1.drawRoundRect(RectF(cx, cy, cx + cardW, cy + cardH), 8f, 8f, paint)
            paint.style = Paint.Style.FILL

            drawText(c1, label, cx + 10f, cy + 10f, cardW - 20f, 8.5f, mutedInk)
            val valColor = if (idx == 4 && summary.netProfit < 0) negativeColor else brandColor
            drawText(c1, value, cx + 10f, cy + 30f, cardW - 20f, 11.5f, valColor, bold = true)
        }
        y += (cardH + gap) * 3 + 16f

        // Smart Alerts Section
        drawText(c1, strings.alertsTitle, MARGIN, y, CONTENT_WIDTH, 13f, brandColor, bold = true)
        y += 22f

        if (summary.alerts.isEmpty()) {
            paint.color = Color.parseColor("#E4F4EC")
            c1.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 36f), 8f, 8f, paint)
            drawText(c1, strings.alertsNone, MARGIN + 12f, y + 11f, CONTENT_WIDTH - 24f, 9.5f, positiveColor, bold = true)
        } else {
            val shownAlerts = summary.alerts.take(5)
            shownAlerts.forEach { alert ->
                if (y > PAGE_HEIGHT - 88f) return@forEach
                val bg = when (alert.severity) {
                    AlertSeverity.ERROR -> Color.parseColor("#FDECEB")
                    AlertSeverity.WARNING -> Color.parseColor("#FEF4E2")
                    AlertSeverity.INFO -> Color.parseColor("#EFF4FF")
                }
                val fg = when (alert.severity) {
                    AlertSeverity.ERROR -> negativeColor
                    AlertSeverity.WARNING -> warningColor
                    AlertSeverity.INFO -> Color.parseColor("#175CD3")
                }
                paint.color = bg
                c1.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 40f), 7f, 7f, paint)
                drawText(c1, alert.title(settings.language), MARGIN + 12f, y + 6f, CONTENT_WIDTH - 24f, 9f, fg, bold = true)
                drawText(c1, alert.message(settings.language), MARGIN + 12f, y + 21f, CONTENT_WIDTH - 24f, 8f, darkInk)
                y += 46f
            }
        }

        drawFooter(c1, 1, totalPages)
        pdf.finishPage(page1)

        // ============================================================
        // PAGE 2: Income Statement & Balance Sheet
        // ============================================================
        val page2 = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 2).create())
        val c2 = page2.canvas
        drawPageHeader(c2, strings.statementsTitle)
        y = 70f

        // Income Statement
        drawText(c2, strings.tabIncomeStatement, MARGIN, y, CONTENT_WIDTH, 13f, brandColor, bold = true)
        y += 22f
        y = drawTableRow(c2, y, AccountCategory.REVENUE.label(settings.language), money(summary.revenue), rowBg = Color.parseColor("#F8FAF8"))
        y = drawTableRow(c2, y, AccountCategory.COST_OF_SALES.label(settings.language), money(-summary.costOfSales), valueColor = negativeColor)
        y = drawTableRow(c2, y, strings.grossProfit, money(summary.grossProfit), rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)
        y = drawTableRow(c2, y, AccountCategory.OPERATING_EXPENSES.label(settings.language), money(-summary.operatingExpenses), valueColor = negativeColor)
        y = drawTableRow(c2, y, strings.operatingProfit, money(summary.operatingProfit), rowBg = Color.parseColor("#F2F4F1"), bold = true)
        y = drawTableRow(c2, y, AccountCategory.OTHER_EXPENSES.label(settings.language), money(-summary.otherExpenses), valueColor = negativeColor)
        y = drawTableRow(
            c2,
            y,
            strings.netProfitLine,
            money(summary.netProfit),
            rowBg = if (summary.netProfit >= 0) Color.parseColor("#E4F4EC") else Color.parseColor("#FDECEB"),
            textColor = if (summary.netProfit >= 0) positiveColor else negativeColor,
            valueColor = if (summary.netProfit >= 0) positiveColor else negativeColor,
            bold = true
        )

        y += 28f

        // Balance Sheet
        drawText(c2, strings.tabBalanceSheet, MARGIN, y, CONTENT_WIDTH, 13f, brandColor, bold = true)
        y += 22f
        y = drawTableRow(c2, y, AccountCategory.CURRENT_ASSETS.label(settings.language), money(summary.currentAssets))
        y = drawTableRow(c2, y, AccountCategory.NON_CURRENT_ASSETS.label(settings.language), money(summary.nonCurrentAssets))
        y = drawTableRow(c2, y, strings.kpiTotalAssets, money(summary.totalAssets), rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)

        y += 10f
        y = drawTableRow(c2, y, AccountCategory.CURRENT_LIABILITIES.label(settings.language), money(summary.currentLiabilities))
        y = drawTableRow(c2, y, AccountCategory.NON_CURRENT_LIABILITIES.label(settings.language), money(summary.nonCurrentLiabilities))
        y = drawTableRow(c2, y, strings.kpiTotalLiabilities, money(summary.totalLiabilities), rowBg = Color.parseColor("#F2F4F1"), bold = true)
        y = drawTableRow(c2, y, AccountCategory.EQUITY.label(settings.language), money(summary.baseEquity))
        y = drawTableRow(c2, y, strings.currentPeriodNetProfit, money(summary.netProfit))
        y = drawTableRow(c2, y, strings.totalLiabEquity, money(summary.totalLiabilitiesAndEquity), rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)

        y += 16f
        val bsBg = if (summary.isBalanceSheetBalanced) Color.parseColor("#E4F4EC") else Color.parseColor("#FDECEB")
        val bsFg = if (summary.isBalanceSheetBalanced) positiveColor else negativeColor
        paint.color = bsBg
        c2.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 32f), 8f, 8f, paint)
        val bsMsg = if (summary.isBalanceSheetBalanced) strings.bsBalanced else "${strings.bsUnbalanced}: ${money(summary.balanceSheetDiff)}"
        drawText(c2, bsMsg, MARGIN + 12f, y + 9f, CONTENT_WIDTH - 24f, 9f, bsFg, bold = true)

        drawFooter(c2, 2, totalPages)
        pdf.finishPage(page2)

        // ============================================================
        // PAGE 3: Estimated Cash Flow & Top Variance (when prior exists)
        // ============================================================
        if (summary.hasPreviousPeriod) {
            val page3 = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 3).create())
            val c3 = page3.canvas
            drawPageHeader(c3, "${strings.tabCashFlow} & ${strings.tabVariance}")
            y = 70f

            summary.cashFlowEstimate?.let { cf ->
                drawText(c3, "${strings.tabCashFlow} (${strings.cfEstimatedBadge})", MARGIN, y, CONTENT_WIDTH, 12.5f, brandColor, bold = true)
                y += 18f
                drawText(c3, strings.cfDisclaimer, MARGIN, y, CONTENT_WIDTH, 8f, mutedInk)
                y += 22f
                y = drawTableRow(c3, y, strings.cfOperating, money(cf.operatingCashFlow))
                y = drawTableRow(c3, y, strings.cfInvesting, money(cf.investingCashFlow))
                y = drawTableRow(c3, y, strings.cfFinancing, money(cf.financingCashFlow))
                y = drawTableRow(c3, y, strings.cfNetChange, money(cf.netCashChange), rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)
                y = drawTableRow(c3, y, strings.cfOpening, money(cf.openingCash))
                y = drawTableRow(c3, y, strings.cfActualClosing, money(cf.actualClosingCash), rowBg = Color.parseColor("#E4F4EC"), textColor = positiveColor, valueColor = positiveColor, bold = true)
                y += 22f
            }

            drawText(c3, strings.tabVariance, MARGIN, y, CONTENT_WIDTH, 12.5f, brandColor, bold = true)
            y += 22f
            // Header row
            y = drawTableRow(c3, y, strings.accountCol, "${strings.changeCol}  |  ${strings.changePctCol}", rowBg = brandColor, textColor = Color.WHITE, valueColor = Color.WHITE, bold = true)
            summary.varianceItems.take(15).forEachIndexed { idx, item ->
                if (y > PAGE_HEIGHT - 70f) return@forEachIndexed
                val rowBg = if (idx % 2 == 1) Color.parseColor("#F7F9F7") else null
                val valStr = "${NumberFormatters.formatCompact(item.changeAmount, settings.numeralSystem)}  (${NumberFormatters.formatPercent(item.changePercent, settings.numeralSystem, true)})"
                val valColor = if (item.changeAmount >= 0) positiveColor else negativeColor
                y = drawTableRow(c3, y, "${item.code} - ${item.name}", valStr, rowBg = rowBg, valueColor = valColor)
            }

            drawFooter(c3, 3, totalPages)
            pdf.finishPage(page3)
        }

        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeDate = settings.reportDate.replace(Regex("[^0-9A-Za-z_-]"), "_")
        val file = File(outDir, "Mizan_Financial_Report_$safeDate.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    private fun loadLogoBitmap(context: Context, uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        return runCatching {
            val uri = Uri.parse(uriString)
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()
    }

    private fun blendWithWhite(color: Int, whiteWeight: Float): Int {
        val inv = 1f - whiteWeight
        val r = (Color.red(color) * inv + 255f * whiteWeight).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * inv + 255f * whiteWeight).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * inv + 255f * whiteWeight).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
