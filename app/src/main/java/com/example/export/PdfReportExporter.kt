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
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.model.AccountCategory
import com.example.model.AlertSeverity
import com.example.model.AppLanguage
import com.example.model.FinancialSummary
import com.example.model.ReportSettings
import com.example.model.SmartAlert
import com.example.model.VarianceItem
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * Offline native Android PdfDocument report exporter with strict BiDi/LTR isolation.
 *
 * Uses unified Typeface.SANS_SERIF (Noto Sans Arabic + Roboto fallback on Android) instead of
 * Latin-only font subsets, and draws every numeric token, minus sign, percentage, ratio,
 * parenthesis, '=', and '+' via explicit LTR Canvas.drawTextRun(..., isRtl = false) with
 * zero invisible BiDi control characters (U+200E / U+2066 / U+2069).
 * Currency labels (e.g. ر.س) are drawn directly adjacent to their numbers on the same baseline.
 */
object PdfReportExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 34f
    private const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2
    private const val CONTENT_BOTTOM_Y = PAGE_HEIGHT - 54f

    fun export(
        context: Context,
        summary: FinancialSummary,
        settings: ReportSettings,
        isApproved: Boolean = false
    ): File {
        val strings = AppStrings(settings.language)
        val isRtl = settings.language == AppLanguage.AR
        val currency = settings.currencyLabel.trim()
        val brandColor = settings.brandColorHex.toInt()
        val lightBrandBg = blendWithWhite(brandColor, 0.90f)
        val goldAccent = Color.parseColor("#C4962C")
        val darkInk = Color.parseColor("#13221C")
        val mutedInk = Color.parseColor("#4B5C54")
        val dividerColor = Color.parseColor("#DCE2DA")
        val positiveColor = Color.parseColor("#157347")
        val negativeColor = Color.parseColor("#B42318")
        val warningColor = Color.parseColor("#B76E00")

        // Unified system sans-serif ensures Arabic + Latin + Arabic-Indic digits + symbols never split
        // across incompatible subset fonts inside Skia's PDF writer.
        val baseTypeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val boldTypeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val logoBitmap = loadLogoBitmap(context, settings.logoUri)

        fun rawMoney(v: Double): String =
            NumberFormatters.formatMoney(v, settings.numeralSystem, currency = "")

        fun rawCompact(v: Double): String =
            NumberFormatters.formatCompact(v, settings.numeralSystem, currency = "")

        fun rawPct(v: Double?, showSign: Boolean = false): String =
            NumberFormatters.formatPercent(v, settings.numeralSystem, showSign)

        fun rawRatio(v: Double?): String =
            NumberFormatters.formatRatio(v, settings.numeralSystem)

        fun makeTextPaint(sizeSp: Float, color: Int, bold: Boolean): TextPaint =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = sizeSp
                typeface = if (bold) boldTypeface else baseTypeface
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
            val tp = makeTextPaint(sizeSp, color, bold)
            val resolvedAlign = align ?: if (isRtl && !forceLtr) {
                Layout.Alignment.ALIGN_OPPOSITE
            } else {
                Layout.Alignment.ALIGN_NORMAL
            }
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

        /** Explicitly draws an ASCII/numeric/operator run strictly LTR without BiDi reordering. */
        fun drawLtrRun(canvas: Canvas, text: String, x: Float, baselineY: Float, paint: Paint) {
            if (text.isEmpty()) return
            canvas.drawTextRun(text, 0, text.length, 0, text.length, x, baselineY, false, paint)
        }

        /** Explicitly draws a short Arabic run strictly RTL so shaping & joining are preserved. */
        fun drawRtlRun(canvas: Canvas, text: String, x: Float, baselineY: Float, paint: Paint) {
            if (text.isEmpty()) return
            canvas.drawTextRun(text, 0, text.length, 0, text.length, x, baselineY, true, paint)
        }

        /**
         * Draws a pure numeric string (with optional sign/percent/ratio) tightly paired with its
         * currency label on one shared baseline, with zero BiDi control characters and optional
         * auto-shrinking so values never clip or detach from their currency.
         */
        fun drawMoneyPair(
            canvas: Canvas,
            x: Float,
            centerY: Float,
            maxWidth: Float,
            numText: String,
            currencyText: String,
            sizeSp: Float,
            color: Int,
            bold: Boolean = true,
            alignRight: Boolean = !isRtl,
            autoShrink: Boolean = true
        ) {
            var curSize = sizeSp
            val numPaint = makeTextPaint(curSize, color, bold)
            val curPaint = makeTextPaint((curSize - 1.0f).coerceAtLeast(6.5f), color, bold = false)
            val gap = if (currencyText.isNotBlank()) 3.0f else 0f

            var numW = numPaint.measureText(numText)
            var curW = if (currencyText.isNotBlank()) curPaint.measureText(currencyText) else 0f
            var totalW = numW + gap + curW

            if (autoShrink && totalW > maxWidth && maxWidth > 10f) {
                val scale = (maxWidth / totalW).coerceIn(0.62f, 1.0f)
                curSize = (sizeSp * scale).coerceAtLeast(6.5f)
                numPaint.textSize = curSize
                curPaint.textSize = (curSize - 0.8f).coerceAtLeast(6.0f)
                numW = numPaint.measureText(numText)
                curW = if (currencyText.isNotBlank()) curPaint.measureText(currencyText) else 0f
                totalW = numW + gap + curW
            }

            val fm = numPaint.fontMetrics
            val baselineY = centerY - (fm.ascent + fm.descent) / 2f
            val startX = if (alignRight) x + (maxWidth - totalW).coerceAtLeast(0f) else x

            if (isRtl && currencyText.isNotBlank()) {
                // Visual order for Arabic: [currency] [num]  (reads right-to-left: num then ر.س)
                // Keeps minus sign strictly on the left edge of the numeric digits!
                drawRtlRun(canvas, currencyText, startX, baselineY, curPaint)
                drawLtrRun(canvas, numText, startX + curW + gap, baselineY, numPaint)
            } else {
                drawLtrRun(canvas, numText, startX, baselineY, numPaint)
                if (currencyText.isNotBlank()) {
                    drawLtrRun(canvas, currencyText, startX + numW + gap, baselineY, curPaint)
                }
            }
        }

        /** Draws a pure numeric string centered horizontally inside [x, x + width] strictly LTR. */
        fun drawLtrCentered(
            canvas: Canvas,
            text: String,
            x: Float,
            centerY: Float,
            width: Float,
            sizeSp: Float,
            color: Int,
            bold: Boolean = false
        ) {
            var curSize = sizeSp
            val p = makeTextPaint(curSize, color, bold)
            var tw = p.measureText(text)
            if (tw > width && width > 8f) {
                curSize = (sizeSp * (width / tw)).coerceAtLeast(6.0f)
                p.textSize = curSize
                tw = p.measureText(text)
            }
            val fm = p.fontMetrics
            val baselineY = centerY - (fm.ascent + fm.descent) / 2f
            drawLtrRun(canvas, text, x + (width - tw) / 2f, baselineY, p)
        }

        fun drawFooter(canvas: Canvas, pageNum: Int, totalPages: Int) {
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = dividerColor
                strokeWidth = 0.8f
            }
            canvas.drawLine(MARGIN, PAGE_HEIGHT - 38f, PAGE_WIDTH - MARGIN, PAGE_HEIGHT - 38f, linePaint)

            val footerCenterY = PAGE_HEIGHT - 22f
            val dateStr = NumberFormatters.localizeDigitsOnly(settings.reportDate, settings.numeralSystem)
            if (isRtl) {
                val compPaint = makeTextPaint(8f, mutedInk, false)
                val compW = compPaint.measureText(settings.companyName)
                val dateW = compPaint.measureText(dateStr)
                val sepW = compPaint.measureText("  •  ")
                val rightEdge = PAGE_WIDTH - MARGIN
                val fm = compPaint.fontMetrics
                val baseY = footerCenterY - (fm.ascent + fm.descent) / 2f
                drawRtlRun(canvas, settings.companyName, rightEdge - compW, baseY, compPaint)
                drawLtrRun(canvas, "  •  ", rightEdge - compW - sepW, baseY, compPaint)
                drawLtrRun(canvas, dateStr, rightEdge - compW - sepW - dateW, baseY, compPaint)

                val pagePaint = makeTextPaint(8f, mutedInk, true)
                val pageText = NumberFormatters.localizeDigitsOnly("$pageNum / $totalPages", settings.numeralSystem)
                val pfm = pagePaint.fontMetrics
                drawLtrRun(canvas, pageText, MARGIN, footerCenterY - (pfm.ascent + pfm.descent) / 2f, pagePaint)
            } else {
                drawText(canvas, "${settings.companyName}  •  $dateStr", MARGIN, PAGE_HEIGHT - 28f, CONTENT_WIDTH * 0.72f, 8f, mutedInk)
                val pagePaint = makeTextPaint(8f, mutedInk, true)
                val pageText = NumberFormatters.localizeDigitsOnly("$pageNum / $totalPages", settings.numeralSystem)
                val pw = pagePaint.measureText(pageText)
                val pfm = pagePaint.fontMetrics
                drawLtrRun(canvas, pageText, PAGE_WIDTH - MARGIN - pw, footerCenterY - (pfm.ascent + pfm.descent) / 2f, pagePaint)
            }
        }

        fun drawWatermark(canvas: Canvas) {
            if (isApproved) return
            val watermark = if (isRtl) "مسودة – غير معتمد" else "DRAFT – NOT APPROVED"
            val watermarkPaint = makeTextPaint(30f, Color.argb(48, 180, 35, 24), bold = true)
            val layout = StaticLayout.Builder.obtain(
                watermark, 0, watermark.length, watermarkPaint, CONTENT_WIDTH.toInt()
            ).setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(if (isRtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                .setIncludePad(false)
                .build()
            canvas.save()
            canvas.rotate(-24f, PAGE_WIDTH / 2f, PAGE_HEIGHT / 2f)
            canvas.translate(MARGIN, (PAGE_HEIGHT - layout.height) / 2f)
            layout.draw(canvas)
            canvas.restore()
        }

        fun drawPageHeader(canvas: Canvas, title: String, suffixFraction: String? = null) {
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = brandColor }
            canvas.drawRect(0f, 0f, PAGE_WIDTH.toFloat(), 6f, barPaint)

            val titleAreaW = CONTENT_WIDTH * 0.68f
            val titleX = if (isRtl) MARGIN + CONTENT_WIDTH * 0.32f else MARGIN
            val compX = if (isRtl) MARGIN else MARGIN + CONTENT_WIDTH * 0.68f

            if (suffixFraction != null && isRtl) {
                val tp = makeTextPaint(14f, brandColor, true)
                val tW = tp.measureText(title)
                val fracText = "($suffixFraction)"
                val fW = tp.measureText(fracText)
                val rightEdge = PAGE_WIDTH - MARGIN
                val fm = tp.fontMetrics
                val baseY = 30f - (fm.ascent + fm.descent) / 2f
                drawRtlRun(canvas, title, rightEdge - tW, baseY, tp)
                drawLtrRun(canvas, fracText, rightEdge - tW - 6f - fW, baseY, tp)
            } else {
                val fullTitle = if (suffixFraction != null) "$title ($suffixFraction)" else title
                drawText(canvas, fullTitle, titleX, 22f, titleAreaW, 14f, brandColor, bold = true)
            }

            drawText(
                canvas,
                settings.companyName,
                compX,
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
            numText: String,
            currencyText: String,
            labelBadgePct: String? = null,
            rowBg: Int? = null,
            textColor: Int = darkInk,
            valueColor: Int = darkInk,
            bold: Boolean = false
        ): Float {
            val valWidth = CONTENT_WIDTH * 0.36f
            val labelWidth = CONTENT_WIDTH * 0.62f
            val badgeReserve = if (labelBadgePct != null) 54f else 0f
            val labelLayout = buildLayout(
                label,
                labelWidth - 10f - badgeReserve,
                9f,
                textColor,
                bold = bold,
                align = if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            )
            val rowHeight = max(23f, labelLayout.height + 11f)

            if (rowBg != null) {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rowBg }
                canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, bgPaint)
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = dividerColor
                strokeWidth = 0.5f
            }
            canvas.drawLine(MARGIN, y + rowHeight, PAGE_WIDTH - MARGIN, y + rowHeight, linePaint)

            val centerY = y + rowHeight / 2f
            val labelY = y + (rowHeight - labelLayout.height) / 2f

            if (isRtl) {
                drawMoneyPair(
                    canvas,
                    x = MARGIN + 6f,
                    centerY = centerY,
                    maxWidth = valWidth - 12f,
                    numText = numText,
                    currencyText = currencyText,
                    sizeSp = 9f,
                    color = valueColor,
                    bold = bold,
                    alignRight = false
                )
                val labelBoxX = MARGIN + valWidth + 6f + badgeReserve
                canvas.save()
                canvas.translate(labelBoxX, labelY)
                labelLayout.draw(canvas)
                canvas.restore()

                if (labelBadgePct != null) {
                    val textW = if (labelLayout.lineCount > 0) labelLayout.getLineWidth(0) else 0f
                    val labelLeftVisual = labelBoxX + labelLayout.width - textW
                    val badgePaint = makeTextPaint(8.5f, textColor, bold = bold)
                    val badgeText = "($labelBadgePct)"
                    val badgeW = badgePaint.measureText(badgeText)
                    val bfm = badgePaint.fontMetrics
                    drawLtrRun(
                        canvas,
                        badgeText,
                        (labelLeftVisual - 5f - badgeW).coerceAtLeast(MARGIN + valWidth + 4f),
                        centerY - (bfm.ascent + bfm.descent) / 2f,
                        badgePaint
                    )
                }
            } else {
                canvas.save()
                canvas.translate(MARGIN + 6f, labelY)
                labelLayout.draw(canvas)
                canvas.restore()

                if (labelBadgePct != null) {
                    val textW = if (labelLayout.lineCount > 0) labelLayout.getLineWidth(0) else 0f
                    val badgePaint = makeTextPaint(8.5f, textColor, bold = bold)
                    val badgeText = "($labelBadgePct)"
                    val bfm = badgePaint.fontMetrics
                    drawLtrRun(
                        canvas,
                        badgeText,
                        MARGIN + 6f + textW + 5f,
                        centerY - (bfm.ascent + bfm.descent) / 2f,
                        badgePaint
                    )
                }

                drawMoneyPair(
                    canvas,
                    x = MARGIN + labelWidth + 6f,
                    centerY = centerY,
                    maxWidth = valWidth - 12f,
                    numText = numText,
                    currencyText = currencyText,
                    sizeSp = 9f,
                    color = valueColor,
                    bold = bold,
                    alignRight = true
                )
            }
            return y + rowHeight
        }

        fun drawVarianceHeaderRow(canvas: Canvas, y: Float): Float {
            val wAccount = CONTENT_WIDTH * 0.40f
            val wCurr = CONTENT_WIDTH * 0.18f
            val wPrev = CONTENT_WIDTH * 0.18f
            val wChange = CONTENT_WIDTH * 0.24f
            val rowHeight = 24f

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = brandColor }
            canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, bgPaint)

            val centerY = y + rowHeight / 2f
            fun drawHeaderCell(label: String, cx: Float, cw: Float, isAccount: Boolean) {
                val layout = buildLayout(
                    label, cw - 6f, 8f, Color.WHITE, bold = true,
                    align = if (isAccount) {
                        if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
                    } else {
                        Layout.Alignment.ALIGN_CENTER
                    }
                )
                canvas.save()
                canvas.translate(cx + 3f, centerY - layout.height / 2f)
                layout.draw(canvas)
                canvas.restore()
            }

            if (isRtl) {
                drawHeaderCell("${strings.changeCol} (%)", MARGIN, wChange, false)
                drawHeaderCell(strings.previousPeriod, MARGIN + wChange, wPrev, false)
                drawHeaderCell(strings.currentPeriod, MARGIN + wChange + wPrev, wCurr, false)
                drawHeaderCell(strings.accountCol, MARGIN + wChange + wPrev + wCurr, wAccount, true)
            } else {
                drawHeaderCell(strings.accountCol, MARGIN, wAccount, true)
                drawHeaderCell(strings.currentPeriod, MARGIN + wAccount, wCurr, false)
                drawHeaderCell(strings.previousPeriod, MARGIN + wAccount + wCurr, wPrev, false)
                drawHeaderCell("${strings.changeCol} (%)", MARGIN + wAccount + wCurr + wPrev, wChange, false)
            }
            return y + rowHeight
        }

        fun drawVarianceDataRow(
            canvas: Canvas,
            y: Float,
            item: VarianceItem,
            rowBg: Int?
        ): Float {
            val wAccount = CONTENT_WIDTH * 0.40f
            val wCurr = CONTENT_WIDTH * 0.18f
            val wPrev = CONTENT_WIDTH * 0.18f
            val wChange = CONTENT_WIDTH * 0.24f

            val codeStr = NumberFormatters.localizeDigitsOnly(item.code, settings.numeralSystem)
            val codePaint = makeTextPaint(7.6f, mutedInk, bold = true)
            val codeW = codePaint.measureText(codeStr) + 10f
            val nameLayout = buildLayout(
                item.name,
                wAccount - codeW - 10f,
                8f,
                darkInk,
                bold = false,
                align = if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            )
            val rowHeight = max(26f, nameLayout.height + 10f)

            if (rowBg != null) {
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rowBg }
                canvas.drawRect(MARGIN, y, PAGE_WIDTH - MARGIN, y + rowHeight, bgPaint)
            }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = dividerColor
                strokeWidth = 0.45f
            }
            canvas.drawLine(MARGIN, y + rowHeight, PAGE_WIDTH - MARGIN, y + rowHeight, linePaint)

            val centerY = y + rowHeight / 2f
            val chColor = if (item.changeAmount >= 0) positiveColor else negativeColor
            val currStr = rawCompact(item.currentAmount)
            val prevStr = rawCompact(item.previousAmount)
            val chAmtStr = rawCompact(item.changeAmount)
            val chPctStr = "(${rawPct(item.changePercent, true)})"

            val xAccount: Float
            val xCurr: Float
            val xPrev: Float
            val xChange: Float

            if (isRtl) {
                xChange = MARGIN
                xPrev = MARGIN + wChange
                xCurr = MARGIN + wChange + wPrev
                xAccount = MARGIN + wChange + wPrev + wCurr
            } else {
                xAccount = MARGIN
                xCurr = MARGIN + wAccount
                xPrev = MARGIN + wAccount + wCurr
                xChange = MARGIN + wAccount + wCurr + wPrev
            }

            // Account code drawn explicitly LTR, name drawn in native direction
            val cfm = codePaint.fontMetrics
            if (isRtl) {
                val rightEdge = xAccount + wAccount - 4f
                val actualCodeW = codePaint.measureText(codeStr)
                drawLtrRun(canvas, codeStr, rightEdge - actualCodeW, centerY - (cfm.ascent + cfm.descent) / 2f, codePaint)
                drawLtrRun(canvas, "-", rightEdge - actualCodeW - 6f, centerY - (cfm.ascent + cfm.descent) / 2f, codePaint)
                canvas.save()
                canvas.translate(xAccount + 4f, y + (rowHeight - nameLayout.height) / 2f)
                nameLayout.draw(canvas)
                canvas.restore()
            } else {
                val actualCodeW = codePaint.measureText(codeStr)
                drawLtrRun(canvas, codeStr, xAccount + 4f, centerY - (cfm.ascent + cfm.descent) / 2f, codePaint)
                drawLtrRun(canvas, "-", xAccount + 4f + actualCodeW + 3f, centerY - (cfm.ascent + cfm.descent) / 2f, codePaint)
                canvas.save()
                canvas.translate(xAccount + codeW + 4f, y + (rowHeight - nameLayout.height) / 2f)
                nameLayout.draw(canvas)
                canvas.restore()
            }

            // Numeric columns strictly LTR
            drawLtrCentered(canvas, currStr, xCurr + 3f, centerY, wCurr - 6f, 7.8f, darkInk, bold = true)
            drawLtrCentered(canvas, prevStr, xPrev + 3f, centerY, wPrev - 6f, 7.8f, mutedInk, bold = false)

            // Change column: two stacked LTR lines -> zero wrapping collisions, zero flipped signs/parens
            drawLtrCentered(canvas, chAmtStr, xChange + 3f, centerY - 4.8f, wChange - 6f, 7.6f, chColor, bold = true)
            drawLtrCentered(canvas, chPctStr, xChange + 3f, centerY + 5.2f, wChange - 6f, 7.0f, chColor, bold = false)

            return y + rowHeight
        }

        fun varianceItemHeight(item: VarianceItem): Float {
            val wAccount = CONTENT_WIDTH * 0.40f
            val codeStr = NumberFormatters.localizeDigitsOnly(item.code, settings.numeralSystem)
            val codePaint = makeTextPaint(7.6f, mutedInk, bold = true)
            val codeWidth = codePaint.measureText(codeStr) + 10f
            val nameLayout = buildLayout(
                item.name,
                wAccount - codeWidth - 10f,
                8f,
                darkInk,
                bold = false,
                align = if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
            )
            return max(26f, nameLayout.height + 10f)
        }

        fun alertBoxHeight(alert: SmartAlert): Float {
            val titleLayout = buildLayout(alert.title(settings.language), CONTENT_WIDTH - 24f, 9f, darkInk, bold = true)
            val messageLayout = buildLayout(alert.message(settings.language), CONTENT_WIDTH - 24f, 8f, darkInk)
            return titleLayout.height + messageLayout.height + 16f
        }

        fun drawAlertCard(canvas: Canvas, topY: Float, alert: SmartAlert): Float {
            val titleText = alert.title(settings.language)
            val messageText = alert.message(settings.language)
            val titleLayout = buildLayout(titleText, CONTENT_WIDTH - 24f, 9f, darkInk, bold = true)
            val messageLayout = buildLayout(messageText, CONTENT_WIDTH - 24f, 8f, darkInk)
            val boxHeight = titleLayout.height + messageLayout.height + 16f
            val background = when (alert.severity) {
                AlertSeverity.ERROR -> Color.parseColor("#FDECEB")
                AlertSeverity.WARNING -> Color.parseColor("#FEF4E2")
                AlertSeverity.INFO -> Color.parseColor("#EFF4FF")
            }
            val foreground = when (alert.severity) {
                AlertSeverity.ERROR -> negativeColor
                AlertSeverity.WARNING -> warningColor
                AlertSeverity.INFO -> Color.parseColor("#175CD3")
            }
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background }
            canvas.drawRoundRect(RectF(MARGIN, topY, PAGE_WIDTH - MARGIN, topY + boxHeight), 7f, 7f, boxPaint)

            val titlePaint = makeTextPaint(9f, foreground, bold = true)
            val messagePaint = makeTextPaint(8f, darkInk, bold = false)
            canvas.save()
            canvas.translate(MARGIN + 12f, topY + 6f)
            titleLayout.draw(canvas)
            canvas.restore()
            canvas.save()
            canvas.translate(MARGIN + 12f, topY + 8f + titleLayout.height)
            messageLayout.draw(canvas)
            canvas.restore()
            return topY + boxHeight + 6f
        }

        val sortedAlerts = summary.alerts.sortedBy { alert ->
            when (alert.severity) {
                AlertSeverity.ERROR -> 0
                AlertSeverity.WARNING -> 1
                AlertSeverity.INFO -> 2
            }
        }
        val alertPages: List<List<SmartAlert>> = if (sortedAlerts.isEmpty()) {
            emptyList()
        } else {
            val result = mutableListOf<List<SmartAlert>>()
            var pageItems = mutableListOf<SmartAlert>()
            var isFirstPage = true
            var usedHeight = 0f
            var availableHeight = CONTENT_BOTTOM_Y - 529f
            sortedAlerts.forEach { alert ->
                val requiredHeight = alertBoxHeight(alert) + 6f
                if (usedHeight + requiredHeight > availableHeight && pageItems.isNotEmpty()) {
                    result.add(pageItems.toList())
                    pageItems = mutableListOf()
                    isFirstPage = false
                    usedHeight = 0f
                    availableHeight = CONTENT_BOTTOM_Y - 88f
                }
                if (usedHeight + requiredHeight > availableHeight && pageItems.isEmpty() && isFirstPage) {
                    result.add(emptyList())
                    isFirstPage = false
                    availableHeight = CONTENT_BOTTOM_Y - 88f
                }
                pageItems.add(alert)
                usedHeight += requiredHeight
                if (usedHeight > availableHeight && pageItems.size == 1) {
                    result.add(pageItems.toList())
                    pageItems = mutableListOf()
                    usedHeight = 0f
                }
            }
            if (pageItems.isNotEmpty()) result.add(pageItems.toList())
            result
        }

        // Pre-compute variance pagination chunks from measured text heights.
        val varianceChunks: List<List<VarianceItem>> = if (summary.hasPreviousPeriod && summary.varianceItems.isNotEmpty()) {
            fun twoColumnRowHeight(label: String): Float {
                val labelLayout = buildLayout(
                    label, CONTENT_WIDTH * 0.62f - 10f, 9f, darkInk,
                    align = if (isRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
                )
                return max(23f, labelLayout.height + 11f)
            }

            var firstRowsY = 66f
            summary.cashFlowEstimate?.let {
                firstRowsY += 18f
                firstRowsY += buildLayout(strings.cfDisclaimer, CONTENT_WIDTH, 8f, mutedInk).height + 10f
                listOf(
                    strings.cfOperating, strings.cfInvesting, strings.cfFinancing,
                    strings.cfNetChange, strings.cfOpening, strings.cfEstClosing, strings.cfActualClosing
                ).forEach { label -> firstRowsY += twoColumnRowHeight(label) }
                firstRowsY += 20f
            }
            firstRowsY += 20f + 24f // Variance section heading and table header.
            val followingRowsY = 66f + 20f + 24f

            val result = mutableListOf<List<VarianceItem>>()
            var cursor = 0
            while (cursor < summary.varianceItems.size) {
                val rowY = if (result.isEmpty()) firstRowsY else followingRowsY
                val available = (CONTENT_BOTTOM_Y - rowY).coerceAtLeast(26f)
                var used = 0f
                val pageItems = mutableListOf<VarianceItem>()
                while (cursor < summary.varianceItems.size) {
                    val item = summary.varianceItems[cursor]
                    val height = varianceItemHeight(item)
                    if (pageItems.isNotEmpty() && used + height > available) break
                    pageItems.add(item)
                    used += height
                    cursor++
                    if (used >= available) break
                }
                if (pageItems.isEmpty()) {
                    // Defensive forward progress: a row is never discarded.
                    pageItems.add(summary.varianceItems[cursor])
                    cursor++
                }
                result.add(pageItems)
            }
            result
        } else {
            emptyList()
        }

        val hasCashFlowOnlyPage = summary.hasPreviousPeriod &&
            varianceChunks.isEmpty() && summary.cashFlowEstimate != null
        val variancePageCount = if (varianceChunks.isNotEmpty()) varianceChunks.size else if (hasCashFlowOnlyPage) 1 else 0
        val totalPages = 2 + (alertPages.size - 1).coerceAtLeast(0) + variancePageCount
        val pdf = PdfDocument()
        var currentPageNum = 0
        val varianceChunks: List<List<VarianceItem>> = if (summary.hasPreviousPeriod && summary.varianceItems.isNotEmpty()) {
            val firstPageCap = if (summary.cashFlowEstimate != null) 12 else 20
            val nextPageCap = 24
            val result = mutableListOf<List<VarianceItem>>()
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

        // Date label + LTR isolated date value
        val dateStr = NumberFormatters.localizeDigitsOnly(settings.reportDate, settings.numeralSystem)
        val datePaint = makeTextPaint(9.5f, Color.parseColor("#CDE3D8"), false)
        val dfm = datePaint.fontMetrics
        val dateBaseY = 109f - (dfm.ascent + dfm.descent) / 2f
        if (isRtl) {
            val rightEdge = textAreaX + textAreaW
            val lbl = "${strings.reportDateLabel}:"
            val lblW = datePaint.measureText(lbl)
            val valW = datePaint.measureText(dateStr)
            drawRtlRun(c1, lbl, rightEdge - lblW, dateBaseY, datePaint)
            drawLtrRun(c1, dateStr, rightEdge - lblW - 5f - valW, dateBaseY, datePaint)
        } else {
            val lbl = "${strings.reportDateLabel}: "
            val lblW = datePaint.measureText(lbl)
            drawLtrRun(c1, lbl, textAreaX, dateBaseY, datePaint)
            drawLtrRun(c1, dateStr, textAreaX + lblW, dateBaseY, datePaint)
        }

        drawText(c1, strings.privacyBadge, textAreaX, 130f, textAreaW, 8.5f, Color.parseColor("#F5DF9D"), bold = true)

        var y = 190f

        // Trial Balance Status Banner with 3 clean sub-columns (no mixed BiDi string!)
        val statusBg = if (summary.isTrialBalanced) Color.parseColor("#E4F4EC") else Color.parseColor("#FDECEB")
        val statusFg = if (summary.isTrialBalanced) positiveColor else negativeColor
        paint.color = statusBg
        c1.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 60f), 10f, 10f, paint)
        paint.color = statusFg
        val accentX = if (isRtl) PAGE_WIDTH - MARGIN - 5f else MARGIN
        c1.drawRoundRect(RectF(accentX, y, accentX + 5f, y + 60f), 3f, 3f, paint)

        drawText(
            c1,
            if (summary.isTrialBalanced) strings.tbBalanced else strings.tbUnbalanced,
            MARGIN + 14f, y + 8f, CONTENT_WIDTH - 28f, 10.5f, statusFg, bold = true
        )

        val cellW = (CONTENT_WIDTH - 28f) / 3f
        val tbItems = listOf(
            strings.totalDebit to rawMoney(summary.totalDebit),
            strings.totalCredit to rawMoney(summary.totalCredit),
            strings.difference to rawMoney(summary.trialBalanceDiff)
        )
        val sepLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dividerColor
            strokeWidth = 0.7f
        }
        tbItems.forEachIndexed { i, (lbl, num) ->
            val visualIdx = if (isRtl) 2 - i else i
            val cellX = MARGIN + 14f + visualIdx * cellW
            if (i > 0) {
                val divX = MARGIN + 14f + (if (isRtl) (2 - i + 1) else i) * cellW
                c1.drawLine(divX, y + 28f, divX, y + 53f, sepLinePaint)
            }
            drawText(c1, lbl, cellX + 6f, y + 27f, cellW - 12f, 7.2f, mutedInk)
            drawMoneyPair(
                c1,
                x = cellX + 6f,
                centerY = y + 46f,
                maxWidth = cellW - 12f,
                numText = num,
                currencyText = currency,
                sizeSp = 8.4f,
                color = if (i == 2 && !summary.isTrialBalanced) negativeColor else darkInk,
                bold = true,
                alignRight = isRtl
            )
        }
        y += 76f

        drawText(c1, strings.kpiSectionTitle, MARGIN, y, CONTENT_WIDTH, 13f, brandColor, bold = true)
        y += 24f

        data class KpiSpec(val label: String, val num: String, val cur: String, val accent: Int)
        val kpis = listOf(
            KpiSpec(strings.kpiTotalAssets, rawMoney(summary.totalAssets), currency, brandColor),
            KpiSpec(strings.kpiTotalLiabilities, rawMoney(summary.totalLiabilities), currency, brandColor),
            KpiSpec(strings.kpiEquity, rawMoney(summary.totalEquityWithProfit), currency, brandColor),
            KpiSpec(strings.kpiRevenue, rawMoney(summary.revenue), currency, brandColor),
            KpiSpec(strings.kpiNetProfit, rawMoney(summary.netProfit), currency, if (summary.netProfit >= 0) positiveColor else negativeColor),
            KpiSpec(strings.kpiGrossMargin, rawPct(summary.grossProfitMargin), "", brandColor),
            KpiSpec(strings.kpiNetMargin, rawPct(summary.netProfitMargin), "", if ((summary.netProfitMargin ?: 0.0) >= 0) positiveColor else negativeColor),
            KpiSpec(strings.kpiCurrentRatio, rawRatio(summary.currentRatio), "", brandColor),
            KpiSpec(strings.kpiDebtRatio, rawPct(summary.debtRatio), "", brandColor)
        )

        val gap = 10f
        val cardW = (CONTENT_WIDTH - gap * 2) / 3f
        val cardH = 58f
        kpis.forEachIndexed { idx, spec ->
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

            drawText(c1, spec.label, cx + 10f, cy + 9f, cardW - 20f, 8.3f, mutedInk)
            drawMoneyPair(
                c1,
                x = cx + 10f,
                centerY = cy + 38f,
                maxWidth = cardW - 20f,
                numText = spec.num,
                currencyText = spec.cur,
                sizeSp = 10.6f,
                color = spec.accent,
                bold = true,
                alignRight = isRtl,
                autoShrink = true
            )
        }
        y += (cardH + gap) * 3 + 14f

        drawText(c1, strings.alertsTitle, MARGIN, y, CONTENT_WIDTH, 13f, brandColor, bold = true)
        y += 22f

        if (alertPages.isEmpty()) {
            paint.color = Color.parseColor("#E4F4EC")
            c1.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 36f), 8f, 8f, paint)
            drawText(c1, strings.alertsNone, MARGIN + 12f, y + 11f, CONTENT_WIDTH - 24f, 9.5f, positiveColor, bold = true)
        } else {
            val firstPageAlerts = alertPages.firstOrNull().orEmpty()
            if (firstPageAlerts.isEmpty()) {
                drawText(
                    c1,
                    if (isRtl) "تستكمل التنبيهات في الصفحات التالية." else "The alerts continue on the following pages.",
                    MARGIN + 12f, y + 4f, CONTENT_WIDTH - 24f, 8.5f, warningColor, bold = true
                )
            } else {
                firstPageAlerts.forEach { alert -> y = drawAlertCard(c1, y, alert) }
            }
        }

        drawWatermark(c1)
        drawFooter(c1, currentPageNum, totalPages)
        pdf.finishPage(page1)

        // Additional alert pages are measured and sorted by severity. No alert is silently dropped.
        alertPages.drop(1).forEachIndexed { pageIndex, pageAlerts ->
            currentPageNum++
            val alertPage = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, currentPageNum).create())
            val alertCanvas = alertPage.canvas
            val fraction = NumberFormatters.localizeDigitsOnly(
                "${pageIndex + 2}/${alertPages.size}", settings.numeralSystem
            )
            drawPageHeader(
                alertCanvas,
                if (isRtl) "استكمال التنبيهات" else "Alerts (continued)",
                suffixFraction = fraction
            )
            var alertY = 66f
            drawText(
                alertCanvas,
                if (isRtl) "التنبيهات مرتبة حسب الخطورة" else "Alerts ordered by severity",
                MARGIN, alertY, CONTENT_WIDTH, 10f, brandColor, bold = true
            )
            alertY += 22f
            pageAlerts.forEach { alert -> alertY = drawAlertCard(alertCanvas, alertY, alert) }
            drawWatermark(alertCanvas)
            drawFooter(alertCanvas, currentPageNum, totalPages)
            pdf.finishPage(alertPage)
        }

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
        y = drawTwoColRow(c2, y, AccountCategory.REVENUE.label(settings.language), rawMoney(summary.revenue), currency, rowBg = Color.parseColor("#F8FAF8"))
        y = drawTwoColRow(c2, y, AccountCategory.COST_OF_SALES.label(settings.language), rawMoney(-summary.costOfSales), currency, valueColor = negativeColor)
        y = drawTwoColRow(c2, y, strings.grossProfit, rawMoney(summary.grossProfit), currency, labelBadgePct = rawPct(summary.grossProfitMargin), rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)
        y = drawTwoColRow(c2, y, AccountCategory.OPERATING_EXPENSES.label(settings.language), rawMoney(-summary.operatingExpenses), currency, valueColor = negativeColor)
        y = drawTwoColRow(c2, y, strings.operatingProfit, rawMoney(summary.operatingProfit), currency, rowBg = Color.parseColor("#F2F4F1"), bold = true)
        y = drawTwoColRow(c2, y, AccountCategory.OTHER_EXPENSES.label(settings.language), rawMoney(-summary.otherExpenses), currency, valueColor = negativeColor)
        y = drawTwoColRow(
            c2, y,
            strings.netProfitLine,
            rawMoney(summary.netProfit),
            currency,
            labelBadgePct = rawPct(summary.netProfitMargin),
            rowBg = if (summary.netProfit >= 0) Color.parseColor("#E4F4EC") else Color.parseColor("#FDECEB"),
            textColor = if (summary.netProfit >= 0) positiveColor else negativeColor,
            valueColor = if (summary.netProfit >= 0) positiveColor else negativeColor,
            bold = true
        )

        y += 28f

        drawText(c2, strings.tabBalanceSheet, MARGIN, y, CONTENT_WIDTH, 13f, brandColor, bold = true)
        y += 22f
        y = drawTwoColRow(c2, y, AccountCategory.CURRENT_ASSETS.label(settings.language), rawMoney(summary.currentAssets), currency)
        y = drawTwoColRow(c2, y, AccountCategory.NON_CURRENT_ASSETS.label(settings.language), rawMoney(summary.nonCurrentAssets), currency)
        y = drawTwoColRow(c2, y, strings.kpiTotalAssets, rawMoney(summary.totalAssets), currency, rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)

        y += 10f
        y = drawTwoColRow(c2, y, AccountCategory.CURRENT_LIABILITIES.label(settings.language), rawMoney(summary.currentLiabilities), currency)
        y = drawTwoColRow(c2, y, AccountCategory.NON_CURRENT_LIABILITIES.label(settings.language), rawMoney(summary.nonCurrentLiabilities), currency)
        y = drawTwoColRow(c2, y, strings.kpiTotalLiabilities, rawMoney(summary.totalLiabilities), currency, rowBg = Color.parseColor("#F2F4F1"), bold = true)
        y = drawTwoColRow(c2, y, AccountCategory.EQUITY.label(settings.language), rawMoney(summary.baseEquity), currency)
        y = drawTwoColRow(c2, y, strings.currentPeriodNetProfit, rawMoney(summary.netProfit), currency, valueColor = if (summary.netProfit >= 0) positiveColor else negativeColor)
        y = drawTwoColRow(c2, y, strings.totalLiabEquity, rawMoney(summary.totalLiabilitiesAndEquity), currency, rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)

        y += 16f
        val bsBg = if (summary.isBalanceSheetBalanced) Color.parseColor("#E4F4EC") else Color.parseColor("#FDECEB")
        val bsFg = if (summary.isBalanceSheetBalanced) positiveColor else negativeColor
        paint.color = bsBg
        c2.drawRoundRect(RectF(MARGIN, y, PAGE_WIDTH - MARGIN, y + 36f), 8f, 8f, paint)

        val eqCenterY = y + 18f
        val eqPaint = makeTextPaint(9f, bsFg, bold = true)
        val efm = eqPaint.fontMetrics
        val eqBaseY = eqCenterY - (efm.ascent + efm.descent) / 2f

        if (summary.isBalanceSheetBalanced) {
            if (isRtl) {
                // Draw explicit segments right-to-left so '=' and '+' can NEVER flip or displace!
                val parts = listOf(
                    "المعادلة المحاسبية متوازنة:" to true,
                    "الأصول" to true,
                    "=" to false,
                    "الالتزامات" to true,
                    "+" to false,
                    "حقوق الملكية" to true
                )
                var cursorX = PAGE_WIDTH - MARGIN - 12f
                parts.forEachIndexed { idx, (seg, rtlSeg) ->
                    val segW = eqPaint.measureText(seg)
                    cursorX -= segW
                    if (rtlSeg) drawRtlRun(c2, seg, cursorX, eqBaseY, eqPaint)
                    else drawLtrRun(c2, seg, cursorX, eqBaseY, eqPaint)
                    if (idx < parts.lastIndex) cursorX -= 5f
                }
            } else {
                drawLtrRun(c2, "Balanced: Assets = Liabilities + Equity", MARGIN + 12f, eqBaseY, eqPaint)
            }
        } else {
            val diffNum = rawMoney(summary.balanceSheetDiff)
            if (isRtl) {
                val lbl = "${strings.bsUnbalanced}:"
                val lblW = eqPaint.measureText(lbl)
                val rightEdge = PAGE_WIDTH - MARGIN - 12f
                drawRtlRun(c2, lbl, rightEdge - lblW, eqBaseY, eqPaint)
                drawMoneyPair(
                    c2,
                    x = MARGIN + 12f,
                    centerY = eqCenterY,
                    maxWidth = (rightEdge - lblW - 10f - (MARGIN + 12f)).coerceAtLeast(40f),
                    numText = diffNum,
                    currencyText = currency,
                    sizeSp = 9f,
                    color = bsFg,
                    bold = true,
                    alignRight = true
                )
            } else {
                val lbl = "${strings.bsUnbalanced}: "
                val lblW = eqPaint.measureText(lbl)
                drawLtrRun(c2, lbl, MARGIN + 12f, eqBaseY, eqPaint)
                drawMoneyPair(
                    c2,
                    x = MARGIN + 12f + lblW,
                    centerY = eqCenterY,
                    maxWidth = CONTENT_WIDTH - 24f - lblW,
                    numText = diffNum,
                    currencyText = currency,
                    sizeSp = 9f,
                    color = bsFg,
                    bold = true,
                    alignRight = false
                )
            }
        }

        drawWatermark(c2)
        drawFooter(c2, currentPageNum, totalPages)
        pdf.finishPage(page2)

        // ============================================================
        // PAGE 3+: Estimated Cash Flow & Complete Paginated Variance
        // ============================================================
        if (variancePageCount > 0) {
            val pagesToRender = if (varianceChunks.isEmpty()) listOf(emptyList()) else varianceChunks
            pagesToRender.forEachIndexed { chunkIdx, items ->
                currentPageNum++
                val pg = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, currentPageNum).create())
                val cv = pg.canvas
                if (chunkIdx == 0) {
                    drawPageHeader(cv, "${strings.tabCashFlow} • ${strings.tabVariance}")
                } else {
                    val frac = NumberFormatters.localizeDigitsOnly("${chunkIdx + 1}/${pagesToRender.size}", settings.numeralSystem)
                    drawPageHeader(cv, strings.tabVariance, suffixFraction = frac)
                }
                y = 66f

                if (chunkIdx == 0) {
                    summary.cashFlowEstimate?.let { cf ->
                        drawText(cv, "${strings.tabCashFlow} (${strings.cfEstimatedBadge})", MARGIN, y, CONTENT_WIDTH, 12.5f, brandColor, bold = true)
                        y += 18f
                        val discH = drawText(cv, strings.cfDisclaimer, MARGIN, y, CONTENT_WIDTH, 8f, mutedInk)
                        y += discH + 10f
                        y = drawTwoColRow(cv, y, strings.cfOperating, rawMoney(cf.operatingCashFlow), currency, valueColor = if (cf.operatingCashFlow >= 0) positiveColor else negativeColor)
                        y = drawTwoColRow(cv, y, strings.cfInvesting, rawMoney(cf.investingCashFlow), currency, valueColor = if (cf.investingCashFlow >= 0) positiveColor else negativeColor)
                        y = drawTwoColRow(cv, y, strings.cfFinancing, rawMoney(cf.financingCashFlow), currency, valueColor = if (cf.financingCashFlow >= 0) positiveColor else negativeColor)
                        y = drawTwoColRow(cv, y, strings.cfNetChange, rawMoney(cf.netCashChange), currency, rowBg = lightBrandBg, textColor = brandColor, valueColor = brandColor, bold = true)
                        y = drawTwoColRow(cv, y, strings.cfOpening, rawMoney(cf.openingCash), currency)
                        y = drawTwoColRow(cv, y, strings.cfEstClosing, rawMoney(cf.estimatedClosingCash), currency)
                        y = drawTwoColRow(cv, y, strings.cfActualClosing, rawMoney(cf.actualClosingCash), currency, rowBg = Color.parseColor("#E4F4EC"), textColor = positiveColor, valueColor = positiveColor, bold = true)
                        y += 20f
                    }
                }

                if (items.isNotEmpty()) {
                    drawText(cv, strings.tabVariance, MARGIN, y, CONTENT_WIDTH, 12.5f, brandColor, bold = true)
                    y += 20f
                    y = drawVarianceHeaderRow(cv, y)

                    items.forEachIndexed { idx, item ->
                        val rowBg = if (idx % 2 == 1) Color.parseColor("#F7F9F7") else null
                        y = drawVarianceDataRow(cv, y, item, rowBg)
                    }
                }

                drawWatermark(cv)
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
