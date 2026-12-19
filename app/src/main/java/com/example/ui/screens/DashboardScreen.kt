package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.SampleTrialBalance
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.ui.MizanUiState
import com.example.ui.components.AlertRowCard
import com.example.ui.components.BalanceStatusBanner
import com.example.ui.components.BalanceStructureCard
import com.example.ui.components.ExpenseBreakdownCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.PeriodComparisonCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.ChartEmerald
import com.example.ui.theme.ChartGold
import com.example.ui.theme.ChartTeal
import com.example.ui.theme.StatusNegative
import com.example.ui.theme.StatusPositive
import com.example.ui.theme.StatusPositiveSoft
import kotlin.math.abs

@Composable
fun DashboardScreen(
    state: MizanUiState,
    strings: AppStrings,
    onPickFile: () -> Unit,
    onOpenPaste: () -> Unit,
    onLoadSample: () -> Unit,
    onClearData: () -> Unit,
    onNavigateToMapping: () -> Unit,
    modifier: Modifier = Modifier
) {
    val summary = state.summary
    val numerals = state.settings.numeralSystem
    val currency = state.settings.currencyLabel

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Executive Hero Banner
            item {
                HeroBannerCard(
                    companyName = state.settings.companyName,
                    sourceLabel = state.sourceLabel,
                    strings = strings,
                    hasData = summary != null,
                    onPickFile = onPickFile,
                    onOpenPaste = onOpenPaste,
                    onLoadSample = onLoadSample
                )
            }

            if (summary == null) {
                // Empty State with generated illustration
                item {
                    EmptyLedgerCard(
                        strings = strings,
                        onPickFile = onPickFile,
                        onOpenPaste = onOpenPaste,
                        onLoadSample = onLoadSample
                    )
                }
            } else {
                // Balance Verification Banner
                item {
                    BalanceStatusBanner(
                        summary = summary,
                        strings = strings,
                        numerals = numerals,
                        currency = currency,
                        accountCount = state.rows.size
                    )
                }

                // Quick action toolbar
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = onPickFile,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reimport_file_button"),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.btnReimport, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                        if (summary.unmappedCount > 0) {
                            Button(
                                onClick = onNavigateToMapping,
                                colors = ButtonDefaults.buttonColors(containerColor = ChartGold),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("fix_unmapped_button"),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    "${strings.filterUnmapped} (${summary.unmappedCount})",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = onClearData,
                                modifier = Modifier.testTag("clear_data_button"),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = strings.btnClearData, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(strings.btnClearData, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                }

                // KPI Grid (9 cards)
                item {
                    SectionHeader(title = strings.kpiSectionTitle)
                }

                item {
                    fun deltaStr(curr: Double, prev: Double): Pair<String?, Boolean> {
                        if (!summary.hasPreviousPeriod || abs(prev) < 0.001) return null to true
                        val pct = ((curr - prev) / abs(prev)) * 100.0
                        return NumberFormatters.formatPercent(pct, numerals, showSign = true) to (pct >= 0)
                    }

                    val revDelta = deltaStr(summary.revenue, summary.prevRevenue)
                    val profitDelta = deltaStr(summary.netProfit, summary.prevNetProfit)
                    val assetsDelta = deltaStr(summary.totalAssets, summary.prevTotalAssets)
                    val liabDelta = deltaStr(summary.totalLiabilities, summary.prevTotalLiabilities)

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard(
                                label = strings.kpiTotalAssets,
                                value = NumberFormatters.formatCompact(summary.totalAssets, numerals, currency),
                                icon = Icons.Rounded.AccountBalance,
                                accentColor = MaterialTheme.colorScheme.primary,
                                deltaText = assetsDelta.first,
                                deltaPositive = assetsDelta.second,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                label = strings.kpiTotalLiabilities,
                                value = NumberFormatters.formatCompact(summary.totalLiabilities, numerals, currency),
                                icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                                accentColor = ChartTeal,
                                deltaText = liabDelta.first,
                                deltaPositive = !liabDelta.second,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard(
                                label = strings.kpiEquity,
                                value = NumberFormatters.formatCompact(summary.totalEquityWithProfit, numerals, currency),
                                icon = Icons.Rounded.Savings,
                                accentColor = ChartGold,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                label = strings.kpiRevenue,
                                value = NumberFormatters.formatCompact(summary.revenue, numerals, currency),
                                icon = Icons.AutoMirrored.Rounded.TrendingUp,
                                accentColor = StatusPositive,
                                deltaText = revDelta.first,
                                deltaPositive = revDelta.second,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard(
                                label = strings.kpiNetProfit,
                                value = NumberFormatters.formatCompact(summary.netProfit, numerals, currency),
                                icon = Icons.Rounded.AccountBalanceWallet,
                                accentColor = if (summary.netProfit >= 0) StatusPositive else StatusNegative,
                                deltaText = profitDelta.first,
                                deltaPositive = profitDelta.second,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                label = strings.kpiGrossMargin,
                                value = NumberFormatters.formatPercent(summary.grossProfitMargin, numerals),
                                icon = Icons.Rounded.Percent,
                                accentColor = ChartEmerald,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiMetricCard(
                                label = strings.kpiNetMargin,
                                value = NumberFormatters.formatPercent(summary.netProfitMargin, numerals),
                                icon = Icons.AutoMirrored.Rounded.ShowChart,
                                accentColor = if ((summary.netProfitMargin ?: 0.0) >= 0) StatusPositive else StatusNegative,
                                modifier = Modifier.weight(1f)
                            )
                            KpiMetricCard(
                                label = strings.kpiCurrentRatio,
                                value = NumberFormatters.formatRatio(summary.currentRatio, numerals),
                                icon = Icons.Rounded.WaterDrop,
                                accentColor = if ((summary.currentRatio ?: 0.0) >= 1.0) ChartTeal else StatusNegative,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        KpiMetricCard(
                            label = strings.kpiDebtRatio,
                            value = NumberFormatters.formatPercent(summary.debtRatio, numerals),
                            icon = Icons.Rounded.Insights,
                            accentColor = if ((summary.debtRatio ?: 0.0) <= 70.0) ChartGold else StatusNegative,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Interactive Charts
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(title = strings.chartsTitle)
                }

                item {
                    ExpenseBreakdownCard(
                        summary = summary,
                        strings = strings,
                        numerals = numerals,
                        currency = currency
                    )
                }

                item {
                    BalanceStructureCard(
                        summary = summary,
                        strings = strings,
                        numerals = numerals,
                        currency = currency
                    )
                }

                if (summary.hasPreviousPeriod) {
                    item {
                        PeriodComparisonCard(
                            summary = summary,
                            strings = strings,
                            numerals = numerals,
                            currency = currency
                        )
                    }
                }

                // Smart Alerts
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    SectionHeader(title = strings.alertsTitle)
                }

                if (summary.alerts.isEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = StatusPositiveSoft
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = StatusPositive)
                                Text(
                                    text = strings.alertsNone,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StatusPositive
                                )
                            }
                        }
                    }
                } else {
                    items(summary.alerts, key = { it.id }) { alert ->
                        AlertRowCard(alert = alert, language = state.settings.language)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun HeroBannerCard(
    companyName: String,
    sourceLabel: String?,
    strings: AppStrings,
    hasData: Boolean,
    onPickFile: () -> Unit,
    onOpenPaste: () -> Unit,
    onLoadSample: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_hero_banner_1797704347462),
            contentDescription = stringResource(id = R.string.cd_hero_banner),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (hasData) 136.dp else 188.dp)
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xDD062618),
                            Color(0xBB0F5132),
                            Color(0xAA093521)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.White.copy(alpha = 0.16f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = Color(0xFFF6DE96),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = strings.privacyBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFBF3DF)
                    )
                }
            }

            Text(
                text = if (hasData) companyName else strings.importTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                maxLines = 1
            )

            Text(
                text = if (hasData && sourceLabel != null) sourceLabel else strings.importSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFD5E6DE),
                maxLines = 2
            )

            if (!hasData) {
                Spacer(modifier = Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onPickFile,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFC4962C),
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("hero_upload_button")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.btnPickFile, style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onOpenPaste,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("hero_paste_button")
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.btnPasteData, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLedgerCard(
    strings: AppStrings,
    onPickFile: () -> Unit,
    onOpenPaste: () -> Unit,
    onLoadSample: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_ledger_1797704347305),
                contentDescription = stringResource(id = R.string.cd_empty_ledger),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(RoundedCornerShape(16.dp))
            )

            Text(
                text = strings.emptyTitle,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Text(
                text = strings.emptyBody,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Button(
                onClick = onLoadSample,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("load_sample_button"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.btnLoadSample, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onPickFile,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("empty_upload_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.btnPickFile, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenPaste,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("empty_paste_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.btnPasteData, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun PasteTrialBalanceDialog(
    strings: AppStrings,
    onDismiss: () -> Unit,
    onAnalyze: (String) -> Unit
) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(strings.pasteDialogTitle, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.pasteDialogHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .testTag("paste_text_input"),
                    placeholder = { Text("1101, النقدية, 50000, 0") }
                )
                TextButton(
                    onClick = { text = SampleTrialBalance.sampleCsvText() },
                    modifier = Modifier.testTag("fill_sample_csv_button")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.btnLoadSample)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAnalyze(text) },
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag("paste_analyze_button")
            ) {
                Text(strings.btnAnalyze)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.btnCancel)
            }
        }
    )
}
