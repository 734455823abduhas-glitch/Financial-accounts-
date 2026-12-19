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
import kotlin.math.max

object PdfReportExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 34f
    private const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2
    private const val CONTENT_BOTTOM_Y = PAGE_HEIGHT - 54f
    private const val LRM = "\u200E"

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

        fun money(v: Double): String {
            val formatted = NumberFormatters.formatMoney(v, settings.numeralSystem, settings.currencyLabel)
            return if (isRtl) "$LRM$formatted$LRM" else formatted
        }

        fun compact(v: Double): String {
            val formatted = NumberFormatters.formatCompact(v, settings.numeralSystem)
            return if (isRtl) "$LRM$formatted$LRM" else formatted
        }

        fun pct(v: Double?, showSign: Boolean = false): String {
            val formatted = NumberFormatters.formatPercent(v, settings.numeralSystem, showSign)
            return if (isRtl) "$LRM$formatted$LRM" else formatted
        }

        fun ratio(v: Double?): String {
            val formatted = NumberFormatters.formatRatio(v, settings.numeralSystem)
            return if (isRtl) "$LRM$formatted$LRM" else formatted
        }

        fun buildLayout(
            text: String,
            width: Float,
            sizeSp: Float,
            color: Int,
            bold: Boolean = false,
            align: Layout.Alignment? = null,
            forceLtr: Boolean = false
        ): StaticLayout {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = sizeSp
                typeface = if (bold) boldTypeface else baseTypeface
            }
            val resolvedAlign = align ?: if (isRtl && !forceLtr) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            val dir = when {
                forceLtr -> TextDirectionHeuristics.LTR
                isRtl -> TextDirectionHeuristics.RTL
                else -> TextDirectionHeuristics.LTR
            }
            return StaticLayout.Builder.obtain(text, 0, text.length, tp, width.toInt().coerceAtLeast(10))
                .setAlignment(resolvedAlign)
                .setTextDirection(dir)
                .setIncludePad(false)
                .build()
        }

        fun drawText(
            canvas: Canvas,
            text: String,
            x: Float,
            y: Float,
            width: Float,
            sizeSp: Float,
            color: Int,
            bold: Boolean = false,
            align: Layout.Alignment? = null,
            forceLtr: Boolean = false
        ): Float {
            val layout = buildLayout(text, width, sizeSp, color, bold, align, forceLtr)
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
            val footerLeft = "${settings.companyName}  •  ${NumberFormatters.localizeDigitsOnly(settings.reportDate, settings.numeralSystem)}"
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
                align = if (isRtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE,
                forceLtr = true
            )
        }

        fun drawPageHeader(canvas: Canvas, title: String) {
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = brandColor }
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 6f, barPaint)
            drawText(canvas, title, MARGIN, 22f, CONTENT_WIDTH * 0.68f, 14f, brandColor, bold = true)
            drawText(
                canvas,
                settings.companyName,
                MARGIN + CONTENT_WIDTH * 0.68f,
                26f,
                CONTENT_WIDTH * 0.32f,
                8.5f,
                mutedInk,
                align = if (isRtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE
            )
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = dividerColor
                strokeWidth = 1f
            }
            canvas.drawLine(MARGIN, 50f, PAGE_WIDTH - MARGIN, 50f, linePaint)
        }

        fun drawTwoColRow(
            canvas: Canvas,
            y: Float,
            label: String,
            valueText: String,
            rowBg: Int? = null,
            textColor: Int = darkInk,
            valueColor: Int = darkInk,
            bold: Boolean = false
        ): Float {
            val valWidth = CONTENT_WIDTH * 0.36f
            val labelWidth = CONTENT_WIDTH * 0.62f
            val labelLayout = buildLayout(
                label, labelWidth - 10f, 9f, textColor, bold = bold,
                align = if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            )
            val valLayout = buildLayout(
                valueText, valWidth - 10f, 9f, valueColor, bold = bold,
                align = if (isRtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE,
                forceLtr = true
            )
            val rowHeight = max(23f, max(labelLayout.height, valLayout.height) + 11f)

            if (rowBg != null) {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rowBg }
                canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, bgPaint)
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = dividerColor
                strokeWidth = 0.5f
            }
            canvas.drawLine(MARGIN, y + rowHeight, PAGE_WIDTH - MARGIN, y + rowHeight, linePaint)

            val labelY = y + (rowHeight - labelLayout.height) / 2f
            val valY = y + (rowHeight - valLayout.height) / 2f
            if (isRtl) {
                canvas.save(); canvas.translate(MARGIN + 6f, valY); valLayout.draw(canvas); canvas.restore()
                canvas.save(); canvas.translate(MARGIN + valWidth + 6f, labelY); labelLayout.draw(canvas); canvas.restore()
            } else {
                canvas.save(); canvas.translate(MARGIN + 6f, labelY); labelLayout.draw(canvas); canvas.restore()
                canvas.save(); canvas.translate(MARGIN + labelWidth + 6f, valY); valLayout.draw(canvas); canvas.restore()
            }
            return y + rowHeight
        }

        fun drawVarianceRow(
            canvas: Canvas,
            y: Float,
            accountText: String,
            currText: String,
            prevText: String,
            changeText: String,
            rowBg: Int? = null,
            textColor: Int = darkInk,
            changeColor: Int = darkInk,
            bold: Boolean = false
        ): Float {
            // Column widths sum to CONTENT_WIDTH (527f)
            val wAccount = CONTENT_WIDTH * 0.42f
            val wCurr = CONTENT_WIDTH * 0.18f
            val wPrev = CONTENT_WIDTH * 0.18f
            val wChange = CONTENT_WIDTH * 0.22f

            val lAccount = buildLayout(
                accountText, wAccount - 8f, 8f, textColor, bold = bold,
                align = if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            )
            val lCurr = buildLayout(currText, wCurr - 6f, 7.8f, textColor, bold = bold, align = Layout.Alignment.ALIGN_CENTER, forceLtr = true)
            val lPrev = buildLayout(prevText, wPrev - 6f, 7.8f, if (bold) textColor else mutedInk, bold = bold, align = Layout.Alignment.ALIGN_CENTER, forceLtr = true)
            val lChange = buildLayout(changeText, wChange - 6f, 7.8f, changeColor, bold = bold, align = Layout.Alignment.ALIGN_CENTER, forceLtr = true)

            val rowHeight = max(21f, max(lAccount.height, max(lCurr.height, max(lPrev.height, lChange.height))) + 9f)

            if (rowBg != null) {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rowBg }
                canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, bgPaint)
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = dividerColor
                strokeWidth = 0.45f
            }
            canvas.drawLine(MARGIN, y + rowHeight, PAGE_WIDTH - MARGIN, y + rowHeight, linePaint)

            if (isRtl) {
                val xChange = MARGIN + 3f
                val xPrev = MARGIN + wChange + 3f
                val xCurr = MARGIN + wChange + wPrev + 3f
                val xAccount = MARGIN + wChange + wPrev + wCurr + 4f
                canvas.save(); canvas.translate(xChange, y + (rowHeight - lChange.height) / 2f); lChange.draw(canvas); canvas.restore()
                canvas.save(); canvas.translate(xPrev, y + (rowHeight - lPrev.height) / 2f); lPrev.draw(canvas); canvas.restore()
                canvas.save(); canvas.translate(xCurr, y + (rowHeight - lCurr.height) / 2f); lCurr.draw(canvas); canvas.restore()
                canvas.save(); canvas.translate(xAccount, y + (rowHeight - lAccount.height) / 2f); lAccount.draw(canvas); canvas.restore()
            } else {
                val xAccount = MARGIN + 4f
                val xCurr = MARGIN + wAccount + 3f
                val xPrev = MARGIN + wAccount + wCurr + 3f
                val xChange = MARGIN + wAccount + wCurr + wPrev + 3f
                canvas.save(); canvas.translate(xAccount, y + (rowHeight - lAccount.height) / 2f); lAccount.draw(canvas); canvas.restore()
                canvas.save(); canvas.translate(xCurr, y + (rowHeight - lCurr.height) / 2f); lCurr.draw(canvas); canvas.restore()
                canvas.save(); canvas.translate(xPrev, y + (rowHeight - lPrev.height) / 2f); lPrev.draw(canvas); canvas.restore()
                canvas.save(); canvas.translate(xChange, y + (rowHeight - lChange.height) / 2f); lChange.draw(canvas); canvas.restore()
            }
            return y + rowHeight
        }

        // Pre-compute variance pagination chunks so totalPages is exact
        val varianceChunks: List<List<com.example.model.VarianceItem>> = if (summary.hasPreviousPeriod && summary.varianceItems.isNotEmpty()) {
            val firstPageCap = if (summary.cashFlowEstimate != null) 14 else 22
            val nextPageCap = 26
            val result = mutableListOf<List<com.example.model.VarianceItem>>()
            var cursor = 0
            val firstEnd = minOf(cursor + firstPageCap, summary.varianceItems.size)
            result.add(summary.varianceItems.subList(cursor, firstEnd))
            cursor = firstEnd
            while (cursor < summary.varianceItems.size) {
                val end = minOf(cursor + nextPageCap, summary.varianceItems.size)
                result.add(summary.varianceItems.subList(cursor, end))
                cursor = end
            }
            result
        } else {
            emptyList()
        }

        val totalPages = 2 + varianceChunks.size + (if (summary.hasPreviousPeriod && varianceChunks.isEmpty() && summary.cashFlowEstimate != null) 1 else 0)
        val pdf = PdfDocument()
        var currentPageNum = 0

        // ============================================================
        // PAGE 1: Cover Banner, Balance Check, KPI Grid, Smart Alerts
        // ============================================================
        currentPageNum++
        val page1 = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, currentPageNum).create())
        val c1 = page1.canvas
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.color = brandColor
        c1.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 170f, paint)
        paint.color = goldAccent
        c1.drawRect(0f, 166f, PAGE_WIDTH.toFloat(), 170f, paint)

        if (logoBitmap != null) {
            val boxSize = 56f
            val logoX = if (isRtl) MARGIN else PAGE_WIDTH - MARGIN - boxSize
            val logoRect = RectF(logoX, 34f, logoX + boxSize, 34f + boxSize)
            paint.color = Color.WHITE
            c1.drawRoundRect(logoRect, 10f, 10f, paint)
            val dest = fitCenterRect(logoBitmap.width, logoBitmap.height, RectF(logoRect.left + 5, logoRect.top + 5, logoRect.right - 5, logoRect.bottom - 5))
            c1.drawBitmap(logoBitmap, null, dest, Paint(Paint.FILTER_BITMAP_FLAG))
        }

        val textAreaW = if (logoBitmap != null) CONTENT_WIDTH - 74f else CONTENT_WIDTH
        val textAreaX = if (logoBitmap != null && isRtl) MARGIN + 74f else MARGIN

        drawText(c1, settings.reportTitle, textAreaX, 36f, textAreaW, 21f, Color.WHITE, bold = true)
        drawText(c1, settings.companyName, textAreaX, 74f, textAreaW, 13f, Color.parseColor("#E6F2EC"), bold = true)
        val dateText = "${strings.reportDateLabel}: ${NumberFormatters.localizeDigitsOnly(settings.reportDate, settings.numeralSystem)}"
        drawText(c1, dateText, textAreaX, 104f, textAreaW, 9.5f, Color.parseColor("#CDE3D8"))
        drawText(c1, strings.privacyBadge, textAreaX, 130f, textAreaW, 8.5f, Color.parseColor("#F5DF9D"), bold = true)

        var y = 190f

        val statusBg = if (summary.isTrialBalanced) Color.parseColor("#E4F4EC") else Color.parseColor("#FDECEB")
        val statusFg = if (summary.isTrialBalanced) positiveColor else negativeColor
        paint.color = statusBg
        c1.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 52f), 10f, 10f, paint)
        paint.color = statusFg
        val accentX = if (isRtl) PAGE_WIDTH - MARGIN - 5f else MARGIN
        c1.drawRoundRect(RectF(accentX, y, accentX + 5f, y + 52f), 3f, 3f, paint)

        drawText(
            c1,
            if (summary.isTrialBalanced) strings.tbBalanced else strings.tbUnbalanced,
            MARGIN + 14f, y + 9f, CONTENT_WIDTH - 28f, 10.5f, statusFg, bold = true
        )
        val totalsLine = "${strings.totalDebit}: ${money(summary.totalDebit)}   |   ${strings.totalCredit}: ${money(summary.totalCredit)}   |   ${strings.difference}: ${money(summary.trialBalanceDiff)}"
        drawText(c1, totalsLine, MARGIN + 14f, y + 29f, CONTENT_WIDTH - 28f, 8.2f, darkInk)
        y += 70f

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

            drawText(c1, label, cx + 10f, cy + 9f, cardW - 20f, 8.3f, mutedInk)
            val valColor = if (idx == 4 && summary.netProfit < 0) negativeColor else brandColor
            drawText(c1, value, cx + 10f, cy + 29f, cardW - 20f, 10.5f, valColor, bold = true, forceLtr = true, align = if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
        }
        y += (cardH + gap) * 3 + 16f

        drawText(c1, strings.alertsTitle, MARGIN, y, CONTENT_WIDTH, 13f, brandColor, bold = true)
        y += 22f

        if (summary.alerts.isEmpty()) {
            paint.color = Color.parseColor("#E4F4EC")
            c1.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 36f), 8f, 8f, paint)
            drawText(c1, strings.alertsNone, MARGIN + 12f, y + 11f, CONTENT_WIDTH - 24f, 9.5f, positiveColor, bold = true)
        } else {
            summary.alerts.take(6).forEach { alert ->
                val titleL = buildLayout(alert.title(settings.language), CONTENT_WIDTH - 24f, 9f, darkInk, bold = true)
                val msgL = buildLayout(alert.message(settings.language), CONTENT_WIDTH - 24f, 8f, darkInk)
                val boxH = titleL.height + msgL.height + 16f
                if (y + boxH > CONTENT_BOTTOM_Y) return@forEach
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
                c1.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + boxH), 7f, 7f, paint)
                drawText(c1, alert.title(settings.language), MARGIN + 12f, y + 6f, CONTENT_WIDTH - 24f, 9f, fg, bold = true)
                drawText(c1, alert.message(settings.language), MARGIN + 12f, y + 8f + titleL.height, CONTENT_WIDTH - 24f, 8f, darkInk)
                y += boxH + 6f
            }
        }

        drawFooter(c1, currentPageNum, totalPages)
        pdf.finishPage(page1)

        // ============================================================
        // PAGE 2: Income Statement & Balance Sheet
        // ============================================================
        currentPageNum++
        val page2 = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, currentPageNum).create())
        val c2 = page2.canvas
        drawPageHeader(c2, strings.statementsTitle)
        y = 66f

        drawText(c2, strings.tabIncomeStatement, MARGIN, y, CONTENT_WIDTH, 13f, brandColor, bold = true)
        y += 22f
        y = drawTwoColRow(c2, y, AccountCategory.REVENUE.label(settings.language), money(summary.revenue), rowBg = Color.parseColor("#F8FAF8"))
        y = drawTwoColRow(c2, y, AccountCategory.COST_OF_SALES.label(settings.language), money(-summary.costOfSales), valueColor = negativeColor)
        y = drawTwoColRow(c2, y, "${strings.grossProfit} (${pct(summary.grossProfitMargin)})", money(summary.grossProfit), rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)
        y = drawTwoColRow(c2, y, AccountCategory.OPERATING_EXPENSES.label(settings.language), money(-summary.operatingExpenses), valueColor = negativeColor)
        y = drawTwoColRow(c2, y, strings.operatingProfit, money(summary.operatingProfit), rowBg = Color.parseColor("#F2F4F1"), bold = true)
        y = drawTwoColRow(c2, y, AccountCategory.OTHER_EXPENSES.label(settings.language), money(-summary.otherExpenses), valueColor = negativeColor)
        y = drawTwoColRow(
            c2, y,
            "${strings.netProfitLine} (${pct(summary.netProfitMargin)})",
            money(summary.netProfit),
            rowBg = if (summary.netProfit >= 0) Color.parseColor("#E4F4EC") else Color.parseColor("#FDECEB"),
            textColor = if (summary.netProfit >= 0) positiveColor else negativeColor,
            valueColor = if (summary.netProfit >= 0) positiveColor else negativeColor,
            bold = true
        )

        y += 28f

        drawText(c2, strings.tabBalanceSheet, MARGIN, y, CONTENT_WIDTH, 13f, brandColor, bold = true)
        y += 22f
        y = drawTwoColRow(c2, y, AccountCategory.CURRENT_ASSETS.label(settings.language), money(summary.currentAssets))
        y = drawTwoColRow(c2, y, AccountCategory.NON_CURRENT_ASSETS.label(settings.language), money(summary.nonCurrentAssets))
        y = drawTwoColRow(c2, y, strings.kpiTotalAssets, money(summary.totalAssets), rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)

        y += 10f
        y = drawTwoColRow(c2, y, AccountCategory.CURRENT_LIABILITIES.label(settings.language), money(summary.currentLiabilities))
        y = drawTwoColRow(c2, y, AccountCategory.NON_CURRENT_LIABILITIES.label(settings.language), money(summary.nonCurrentLiabilities))
        y = drawTwoColRow(c2, y, strings.kpiTotalLiabilities, money(summary.totalLiabilities), rowBg = Color.parseColor("#F2F4F1"), bold = true)
        y = drawTwoColRow(c2, y, AccountCategory.EQUITY.label(settings.language), money(summary.baseEquity))
        y = drawTwoColRow(c2, y, strings.currentPeriodNetProfit, money(summary.netProfit), valueColor = if (summary.netProfit >= 0) positiveColor else negativeColor)
        y = drawTwoColRow(c2, y, strings.totalLiabEquity, money(summary.totalLiabilitiesAndEquity), rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)

        y += 16f
        val bsBg = if (summary.isBalanceSheetBalanced) Color.parseColor("#E4F4EC") else Color.parseColor("#FDECEB")
        val bsFg = if (summary.isBalanceSheetBalanced) positiveColor else negativeColor
        paint.color = bsBg
        c2.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 34f), 8f, 8f, paint)
        val bsMsg = if (summary.isBalanceSheetBalanced) strings.bsBalanced else "${strings.bsUnbalanced}: ${money(summary.balanceSheetDiff)}"
        drawText(c2, bsMsg, MARGIN + 12f, y + 10f, CONTENT_WIDTH - 24f, 9f, bsFg, bold = true)

        drawFooter(c2, currentPageNum, totalPages)
        pdf.finishPage(page2)

        // ============================================================
        // PAGE 3+: Estimated Cash Flow & Complete Paginated Variance
        // ============================================================
        if (summary.hasPreviousPeriod && (varianceChunks.isNotEmpty() || summary.cashFlowEstimate != null)) {
            val pagesToRender = if (varianceChunks.isEmpty()) listOf(emptyList()) else varianceChunks
            pagesToRender.forEachIndexed { chunkIdx, items ->
                currentPageNum++
                val pg = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, currentPageNum).create())
                val cv = pg.canvas
                val headerTitle = if (chunkIdx == 0) {
                    "${strings.tabCashFlow} & ${strings.tabVariance}"
                } else {
                    "${strings.tabVariance} (${NumberFormatters.localizeDigitsOnly("${chunkIdx + 1}/${pagesToRender.size}", settings.numeralSystem)})"
                }
                drawPageHeader(cv, headerTitle)
                y = 66f

                if (chunkIdx == 0) {
                    summary.cashFlowEstimate?.let { cf ->
                        drawText(cv, "${strings.tabCashFlow} (${strings.cfEstimatedBadge})", MARGIN, y, CONTENT_WIDTH, 12.5f, brandColor, bold = true)
                        y += 18f
                        val discH = drawText(cv, strings.cfDisclaimer, MARGIN, y, CONTENT_WIDTH, 8f, mutedInk)
                        y += discH + 10f
                        y = drawTwoColRow(cv, y, strings.cfOperating, money(cf.operatingCashFlow), valueColor = if (cf.operatingCashFlow >= 0) positiveColor else negativeColor)
                        y = drawTwoColRow(cv, y, strings.cfInvesting, money(cf.investingCashFlow), valueColor = if (cf.investingCashFlow >= 0) positiveColor else negativeColor)
                        y = drawTwoColRow(cv, y, strings.cfFinancing, money(cf.financingCashFlow), valueColor = if (cf.financingCashFlow >= 0) positiveColor else negativeColor)
                        y = drawTwoColRow(cv, y, strings.cfNetChange, money(cf.netCashChange), rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)
                        y = drawTwoColRow(cv, y, strings.cfOpening, money(cf.openingCash))
                        y = drawTwoColRow(cv, y, strings.cfEstClosing, money(cf.estimatedClosingCash))
                        y = drawTwoColRow(cv, y, strings.cfActualClosing, money(cf.actualClosingCash), rowBg = Color.parseColor("#E4F4EC"), textColor = positiveColor, valueColor = positiveColor, bold = true)
                        y += 20f
                    }
                }

                if (items.isNotEmpty()) {
                    drawText(cv, strings.tabVariance, MARGIN, y, CONTENT_WIDTH, 12.5f, brandColor, bold = true)
                    y += 20f
                    y = drawVarianceRow(
                        cv, y,
                        strings.accountCol,
                        strings.currentPeriod,
                        strings.previousPeriod,
                        "${strings.changeCol} (%)",
                        rowBg = brandColor,
                        textColor = Color.WHITE,
                        changeColor = Color.WHITE,
                        bold = true
                    )

                    items.forEachIndexed { idx, item ->
                        if (y > CONTENT_BOTTOM_Y - 18f) return@forEachIndexed
                        val rowBg = if (idx % 2 == 1) Color.parseColor("#F7F9F7") else null
                        val changeStr = "${compact(item.changeAmount)} (${pct(item.changePercent, true)})"
                        val chColor = if (item.changeAmount >= 0) positiveColor else negativeColor
                        y = drawVarianceRow(
                            cv, y,
                            "${NumberFormatters.localizeDigitsOnly(item.code, settings.numeralSystem)} - ${item.name}",
                            compact(item.currentAmount),
                            compact(item.previousAmount),
                            changeStr,
                            rowBg = rowBg,
                            changeColor = chColor
                        )
                    }
                }

                drawFooter(cv, currentPageNum, totalPages)
                pdf.finishPage(pg)
            }
        }

        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeDate = settings.reportDate.replace(Regex("[^0-9A-Za-z_-]"), "_").ifBlank { "report" }
        val file = File(outDir, "Mizan_Financial_Report_$safeDate.pdf")
        FileOutputStream(file).use { pdf.writeTo(it) }
        pdf.close()
        return file
    }

    private fun loadLogoBitmap(context: Context, uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        return runCatching {
            val localFile = File(uriString)
            if (localFile.exists() && localFile.isFile) {
                BitmapFactory.decodeFile(localFile.absolutePath)
            } else {
                val uri = Uri.parse(uriString)
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
        }.getOrNull()
    }

    private fun fitCenterRect(srcW: Int, srcH: Int, bounds: RectF): RectF {
        if (srcW <= 0 || srcH <= 0) return bounds
        val scale = minOf(bounds.width() / srcW.toFloat(), bounds.height() / srcH.toFloat())
        val dw = srcW * scale
        val dh = srcH * scale
        val left = bounds.left + (bounds.width() - dw) / 2f
        val top = bounds.top + (bounds.height() - dh) / 2f
        return RectF(left, top, left + dw, top + dh)
    }

    private fun blendWithWhite(color: Int, whiteWeight: Float): Int {
        val inv = 1f - whiteWeight
        val r = (Color.red(color) * inv + 255f * whiteWeight).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * inv + 255f * whiteWeight).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * inv + 255f * whiteWeight).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
