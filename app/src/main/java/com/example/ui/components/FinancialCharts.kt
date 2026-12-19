package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.model.AccountCategory
import com.example.model.FinancialSummary
import com.example.model.NumeralSystem
import com.example.ui.theme.ChartCoral
import com.example.ui.theme.ChartEmerald
import com.example.ui.theme.ChartGold
import com.example.ui.theme.ChartJade
import com.example.ui.theme.ChartSlate
import com.example.ui.theme.ChartTeal
import com.example.ui.theme.NumberTextStyle
import kotlin.math.abs
import kotlin.math.max

private data class ChartSlice(
    val label: String,
    val value: Double,
    val color: Color
)

@Composable
fun ExpenseBreakdownCard(
    summary: FinancialSummary,
    strings: AppStrings,
    numerals: NumeralSystem,
    currency: String,
    modifier: Modifier = Modifier
) {
    val slices = remember(summary, strings.lang) {
        listOf(
            ChartSlice(AccountCategory.COST_OF_SALES.label(strings.lang), summary.costOfSales.coerceAtLeast(0.0), ChartEmerald),
            ChartSlice(AccountCategory.OPERATING_EXPENSES.label(strings.lang), summary.operatingExpenses.coerceAtLeast(0.0), ChartGold),
            ChartSlice(AccountCategory.OTHER_EXPENSES.label(strings.lang), summary.otherExpenses.coerceAtLeast(0.0), ChartCoral)
        ).filter { it.value > 0.0 }
    }
    val negativeExpenseEntries = remember(summary, strings.lang) {
        listOf(
            AccountCategory.COST_OF_SALES.label(strings.lang) to summary.costOfSales,
            AccountCategory.OPERATING_EXPENSES.label(strings.lang) to summary.operatingExpenses,
            AccountCategory.OTHER_EXPENSES.label(strings.lang) to summary.otherExpenses
        ).filter { it.second < 0.0 }
    }
    val total = slices.sumOf { it.value }
    var selectedIdx by remember { mutableIntStateOf(-1) }
    val selected = slices.getOrNull(selectedIdx)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = strings.chartExpenses,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(14.dp))

            if (total <= 0.0) {
                Text(
                    text = "—",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier.size(144.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(136.dp)) {
                            val strokeW = 24.dp.toPx()
                            val inset = strokeW / 2f
                            val arcSize = Size(size.width - strokeW, size.height - strokeW)
                            var startAngle = -90f
                            slices.forEachIndexed { idx, slice ->
                                val sweep = ((slice.value / total) * 360.0).toFloat()
                                val isSel = idx == selectedIdx
                                drawArc(
                                    color = slice.color,
                                    startAngle = startAngle + 1.5f,
                                    sweepAngle = (sweep - 3f).coerceAtLeast(1f),
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(
                                        width = if (isSel) strokeW + 6.dp.toPx() else strokeW,
                                        cap = StrokeCap.Butt
                                    )
                                )
                                startAngle += sweep
                            }
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = selected?.let {
                                    NumberFormatters.formatPercent((it.value / total) * 100.0, numerals)
                                } ?: strings.totalLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = NumberFormatters.formatCompact(selected?.value ?: total, numerals),
                                style = NumberTextStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        slices.forEachIndexed { idx, slice ->
                            val pct = (slice.value / total) * 100.0
                            val isSelected = selectedIdx == idx
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) slice.color.copy(alpha = 0.12f) else Color.Transparent)
                                    .clickable { selectedIdx = if (isSelected) -1 else idx }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(slice.color)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = slice.label,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${NumberFormatters.formatCompact(slice.value, numerals, currency)}  •  ${NumberFormatters.formatPercent(pct, numerals)}",
                                        style = NumberTextStyle.copy(fontSize = 10.5.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (negativeExpenseEntries.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (strings.lang == com.example.model.AppLanguage.AR)
                        "أرصدة سالبة لا تدخل في نسب المخطط:"
                    else
                        "Negative balances excluded from the positive expense breakdown:",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = ChartCoral
                )
                negativeExpenseEntries.forEach { (label, value) ->
                    Text(
                        text = "$label: ${NumberFormatters.formatCompact(value, numerals, currency)}",
                        style = NumberTextStyle.copy(fontSize = 10.5.sp),
                        color = ChartCoral
                    )
                }
            }
        }
    }
}

@Composable
fun BalanceStructureCard(
    summary: FinancialSummary,
    strings: AppStrings,
    numerals: NumeralSystem,
    currency: String,
    modifier: Modifier = Modifier
) {
    val maxTotal = max(summary.totalAssets, summary.totalLiabilitiesAndEquity).coerceAtLeast(1.0)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = strings.chartStructure,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Assets Stacked Bar
            StackedBarRow(
                title = strings.kpiTotalAssets,
                totalLabel = NumberFormatters.formatCompact(summary.totalAssets, numerals, currency),
                segments = listOf(
                    Triple(AccountCategory.CURRENT_ASSETS.shortLabel(strings.lang), summary.currentAssets, ChartJade),
                    Triple(AccountCategory.NON_CURRENT_ASSETS.shortLabel(strings.lang), summary.nonCurrentAssets, ChartEmerald)
                ),
                scaleMax = maxTotal,
                numerals = numerals,
                currency = currency
            )

            // Liabilities & Equity Stacked Bar
            StackedBarRow(
                title = strings.totalLiabEquity,
                totalLabel = NumberFormatters.formatCompact(summary.totalLiabilitiesAndEquity, numerals, currency),
                segments = listOf(
                    Triple(AccountCategory.CURRENT_LIABILITIES.shortLabel(strings.lang), summary.currentLiabilities, ChartCoral),
                    Triple(AccountCategory.NON_CURRENT_LIABILITIES.shortLabel(strings.lang), summary.nonCurrentLiabilities, ChartTeal),
                    Triple(AccountCategory.EQUITY.shortLabel(strings.lang), summary.totalEquityWithProfit, ChartGold)
                ),
                scaleMax = maxTotal,
                numerals = numerals,
                currency = currency
            )
        }
    }
}

@Composable
private fun StackedBarRow(
    title: String,
    totalLabel: String,
    segments: List<Triple<String, Double, Color>>,
    scaleMax: Double,
    numerals: NumeralSystem,
    currency: String
) {
    val segSum = segments.sumOf { it.second.coerceAtLeast(0.0) }.coerceAtLeast(0.0)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = totalLabel,
                style = NumberTextStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
        }

        val widthFraction by animateFloatAsState(
            targetValue = (segSum / scaleMax).toFloat().coerceIn(0f, 1f),
            animationSpec = spring(stiffness = 220f),
            label = "barWidth"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (segSum > 0.0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(widthFraction)
                        .fillMaxHeight()
                ) {
                    segments.forEach { (_, value, color) ->
                        if (value > 0.0) {
                            Box(
                                modifier = Modifier
                                    .weight((value / segSum).toFloat().coerceAtLeast(0.01f))
                                    .fillMaxHeight()
                                    .background(color)
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            segments.forEach { (label, value, color) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (value < 0.0) ChartCoral else color)
                    )
                    Text(
                        text = "$label: ${NumberFormatters.formatCompact(value, numerals, currency)}",
                        style = NumberTextStyle.copy(fontSize = 10.5.sp),
                        color = if (value < 0.0) ChartCoral else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                }
            }
        }
    }
}

@Composable
fun PeriodComparisonCard(
    summary: FinancialSummary,
    strings: AppStrings,
    numerals: NumeralSystem,
    currency: String,
    modifier: Modifier = Modifier
) {
    if (!summary.hasPreviousPeriod) return

    val items = listOf(
        Triple(strings.kpiRevenue, summary.revenue, summary.prevRevenue),
        Triple(AccountCategory.COST_OF_SALES.shortLabel(strings.lang), summary.costOfSales, summary.prevCostOfSales),
        Triple(AccountCategory.OPERATING_EXPENSES.shortLabel(strings.lang), summary.operatingExpenses, summary.prevOperatingExpenses),
        Triple(strings.kpiNetProfit, summary.netProfit, summary.prevNetProfit)
    )
    val maxVal = items.maxOf { max(abs(it.second), abs(it.third)) }.coerceAtLeast(1.0)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.chartComparison,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LegendDot(strings.currentPeriod, MaterialTheme.colorScheme.primary)
                    LegendDot(strings.previousPeriod, ChartSlate.copy(alpha = 0.5f))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(145.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom
            ) {
                items.forEach { (label, curr, prev) ->
                    val currFrac = (abs(curr) / maxVal).toFloat().coerceIn(0.04f, 1f)
                    val prevFrac = (abs(prev) / maxVal).toFloat().coerceIn(0.04f, 1f)
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = NumberFormatters.formatCompact(curr, numerals),
                                style = NumberTextStyle.copy(fontSize = 9.sp),
                                color = if (curr < 0.0) ChartCoral else MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = NumberFormatters.formatCompact(prev, numerals),
                                style = NumberTextStyle.copy(fontSize = 8.5.sp),
                                color = if (prev < 0.0) ChartCoral else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.height(92.dp),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .fillMaxHeight(prevFrac)
                                    .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                    .background(if (prev < 0.0) ChartCoral.copy(alpha = 0.65f) else ChartSlate.copy(alpha = 0.42f))
                            )
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .fillMaxHeight(currFrac)
                                    .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                    .background(if (curr < 0) ChartCoral else MaterialTheme.colorScheme.primary)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            if (items.any { it.second < 0.0 || it.third < 0.0 }) {
                Text(
                    text = if (strings.lang == com.example.model.AppLanguage.AR)
                        "الأشرطة تعرض مقدار الرصيد؛ اللون المرجاني يوضح الرصيد السالب، وتبقى إشارته ظاهرة في القيمة المكتوبة."
                    else
                        "Bars show balance magnitude; coral marks negative balances, whose minus sign remains visible in the value label.",
                    style = MaterialTheme.typography.labelSmall,
                    color = ChartCoral
                )
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
