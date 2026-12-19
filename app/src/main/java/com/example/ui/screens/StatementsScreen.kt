package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.model.AccountCategory
import com.example.model.AppLanguage
import com.example.model.FinancialSummary
import com.example.model.NumeralSystem
import com.example.model.TrialBalanceRow
import com.example.ui.MizanUiState
import com.example.ui.StatementTab
import com.example.ui.components.SectionHeader
import com.example.ui.theme.NumberTextStyle
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusInfoSoft
import com.example.ui.theme.StatusNegative
import com.example.ui.theme.StatusNegativeSoft
import com.example.ui.theme.StatusPositive
import com.example.ui.theme.StatusPositiveSoft
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningSoft

@Composable
fun StatementsScreen(
    state: MizanUiState,
    strings: AppStrings,
    onSelectStatementTab: (StatementTab) -> Unit,
    onLoadSample: () -> Unit,
    modifier: Modifier = Modifier
) {
    val summary = state.summary
    val lang = state.settings.language
    val numerals = state.settings.numeralSystem
    val currency = state.settings.currencyLabel

    val tabs = listOf(
        StatementTab.BALANCE_SHEET to strings.tabBalanceSheet,
        StatementTab.INCOME to strings.tabIncomeStatement,
        StatementTab.CASH_FLOW to strings.tabCashFlow,
        StatementTab.VARIANCE to strings.tabVariance
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                SectionHeader(title = strings.statementsTitle)
            }

            PrimaryScrollableTabRow(
                selectedTabIndex = tabs.indexOfFirst { it.first == state.activeStatementTab }.coerceAtLeast(0),
                edgePadding = 16.dp,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                tabs.forEach { (tab, title) ->
                    Tab(
                        selected = state.activeStatementTab == tab,
                        onClick = { onSelectStatementTab(tab) },
                        text = { Text(title, maxLines = 1, style = MaterialTheme.typography.titleSmall) },
                        modifier = Modifier.testTag("statement_tab_${tab.name.lowercase()}")
                    )
                }
            }

            if (summary == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(strings.emptyTitle, style = MaterialTheme.typography.titleMedium)
                        FilledTonalButton(onClick = onLoadSample) {
                            Text(strings.btnLoadSample)
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (state.activeStatementTab) {
                        StatementTab.BALANCE_SHEET -> item {
                            BalanceSheetView(summary, strings, lang, numerals, currency)
                        }
                        StatementTab.INCOME -> item {
                            IncomeStatementView(summary, strings, lang, numerals, currency)
                        }
                        StatementTab.CASH_FLOW -> item {
                            CashFlowView(summary, strings, numerals, currency)
                        }
                        StatementTab.VARIANCE -> item {
                            VarianceTableView(summary, strings, numerals, currency)
                        }
                    }
                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun BalanceSheetView(
    summary: FinancialSummary,
    strings: AppStrings,
    lang: AppLanguage,
    numerals: NumeralSystem,
    currency: String
) {
    val expanded = remember { mutableStateMapOf<AccountCategory, Boolean>() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Balance Equation Check Banner
        val balanced = summary.isBalanceSheetBalanced
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = if (balanced) StatusPositiveSoft else StatusNegativeSoft,
            border = BorderStroke(1.dp, (if (balanced) StatusPositive else StatusNegative).copy(alpha = 0.25f))
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (balanced) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = if (balanced) StatusPositive else StatusNegative
                )
                Text(
                    text = if (balanced) strings.bsBalanced else "${strings.bsUnbalanced}: ${NumberFormatters.formatMoney(summary.balanceSheetDiff, numerals, currency)}",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = if (balanced) StatusPositive else StatusNegative
                )
            }
        }

        // Assets Card
        StatementCard {
            ExpandableCategorySection(
                title = AccountCategory.CURRENT_ASSETS.label(lang),
                amount = summary.currentAssets,
                rows = summary.rowsByCategory[AccountCategory.CURRENT_ASSETS].orEmpty(),
                isExpanded = expanded[AccountCategory.CURRENT_ASSETS] == true,
                onToggle = { expanded[AccountCategory.CURRENT_ASSETS] = !(expanded[AccountCategory.CURRENT_ASSETS] ?: false) },
                numerals = numerals,
                currency = currency
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ExpandableCategorySection(
                title = AccountCategory.NON_CURRENT_ASSETS.label(lang),
                amount = summary.nonCurrentAssets,
                rows = summary.rowsByCategory[AccountCategory.NON_CURRENT_ASSETS].orEmpty(),
                isExpanded = expanded[AccountCategory.NON_CURRENT_ASSETS] == true,
                onToggle = { expanded[AccountCategory.NON_CURRENT_ASSETS] = !(expanded[AccountCategory.NON_CURRENT_ASSETS] ?: false) },
                numerals = numerals,
                currency = currency
            )
            StatementTotalRow(
                label = strings.kpiTotalAssets,
                value = NumberFormatters.formatMoney(summary.totalAssets, numerals, currency),
                bgColor = MaterialTheme.colorScheme.primaryContainer,
                textColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        // Liabilities & Equity Card
        StatementCard {
            ExpandableCategorySection(
                title = AccountCategory.CURRENT_LIABILITIES.label(lang),
                amount = summary.currentLiabilities,
                rows = summary.rowsByCategory[AccountCategory.CURRENT_LIABILITIES].orEmpty(),
                isExpanded = expanded[AccountCategory.CURRENT_LIABILITIES] == true,
                onToggle = { expanded[AccountCategory.CURRENT_LIABILITIES] = !(expanded[AccountCategory.CURRENT_LIABILITIES] ?: false) },
                numerals = numerals,
                currency = currency
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ExpandableCategorySection(
                title = AccountCategory.NON_CURRENT_LIABILITIES.label(lang),
                amount = summary.nonCurrentLiabilities,
                rows = summary.rowsByCategory[AccountCategory.NON_CURRENT_LIABILITIES].orEmpty(),
                isExpanded = expanded[AccountCategory.NON_CURRENT_LIABILITIES] == true,
                onToggle = { expanded[AccountCategory.NON_CURRENT_LIABILITIES] = !(expanded[AccountCategory.NON_CURRENT_LIABILITIES] ?: false) },
                numerals = numerals,
                currency = currency
            )
            StatementTotalRow(
                label = strings.kpiTotalLiabilities,
                value = NumberFormatters.formatMoney(summary.totalLiabilities, numerals, currency),
                bgColor = MaterialTheme.colorScheme.surfaceVariant,
                textColor = MaterialTheme.colorScheme.onSurface
            )
            ExpandableCategorySection(
                title = AccountCategory.EQUITY.label(lang),
                amount = summary.baseEquity,
                rows = summary.rowsByCategory[AccountCategory.EQUITY].orEmpty(),
                isExpanded = expanded[AccountCategory.EQUITY] == true,
                onToggle = { expanded[AccountCategory.EQUITY] = !(expanded[AccountCategory.EQUITY] ?: false) },
                numerals = numerals,
                currency = currency
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SimpleStatementRow(
                label = strings.currentPeriodNetProfit,
                value = NumberFormatters.formatMoney(summary.netProfit, numerals, currency),
                valueColor = if (summary.netProfit >= 0) StatusPositive else StatusNegative
            )
            StatementTotalRow(
                label = strings.totalLiabEquity,
                value = NumberFormatters.formatMoney(summary.totalLiabilitiesAndEquity, numerals, currency),
                bgColor = MaterialTheme.colorScheme.primaryContainer,
                textColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun IncomeStatementView(
    summary: FinancialSummary,
    strings: AppStrings,
    lang: AppLanguage,
    numerals: NumeralSystem,
    currency: String
) {
    val expanded = remember { mutableStateMapOf<AccountCategory, Boolean>() }

    StatementCard {
        ExpandableCategorySection(
            title = AccountCategory.REVENUE.label(lang),
            amount = summary.revenue,
            rows = summary.rowsByCategory[AccountCategory.REVENUE].orEmpty(),
            isExpanded = expanded[AccountCategory.REVENUE] == true,
            onToggle = { expanded[AccountCategory.REVENUE] = !(expanded[AccountCategory.REVENUE] ?: false) },
            numerals = numerals,
            currency = currency
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ExpandableCategorySection(
            title = AccountCategory.COST_OF_SALES.label(lang),
            amount = -summary.costOfSales,
            rows = summary.rowsByCategory[AccountCategory.COST_OF_SALES].orEmpty(),
            isExpanded = expanded[AccountCategory.COST_OF_SALES] == true,
            onToggle = { expanded[AccountCategory.COST_OF_SALES] = !(expanded[AccountCategory.COST_OF_SALES] ?: false) },
            numerals = numerals,
            currency = currency,
            valueColor = StatusNegative
        )
        StatementTotalRow(
            label = "${strings.grossProfit} (${NumberFormatters.formatPercent(summary.grossProfitMargin, numerals)})",
            value = NumberFormatters.formatMoney(summary.grossProfit, numerals, currency),
            bgColor = MaterialTheme.colorScheme.primaryContainer,
            textColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
        ExpandableCategorySection(
            title = AccountCategory.OPERATING_EXPENSES.label(lang),
            amount = -summary.operatingExpenses,
            rows = summary.rowsByCategory[AccountCategory.OPERATING_EXPENSES].orEmpty(),
            isExpanded = expanded[AccountCategory.OPERATING_EXPENSES] == true,
            onToggle = { expanded[AccountCategory.OPERATING_EXPENSES] = !(expanded[AccountCategory.OPERATING_EXPENSES] ?: false) },
            numerals = numerals,
            currency = currency,
            valueColor = StatusNegative
        )
        StatementTotalRow(
            label = strings.operatingProfit,
            value = NumberFormatters.formatMoney(summary.operatingProfit, numerals, currency),
            bgColor = MaterialTheme.colorScheme.surfaceVariant,
            textColor = MaterialTheme.colorScheme.onSurface
        )
        ExpandableCategorySection(
            title = AccountCategory.OTHER_EXPENSES.label(lang),
            amount = -summary.otherExpenses,
            rows = summary.rowsByCategory[AccountCategory.OTHER_EXPENSES].orEmpty(),
            isExpanded = expanded[AccountCategory.OTHER_EXPENSES] == true,
            onToggle = { expanded[AccountCategory.OTHER_EXPENSES] = !(expanded[AccountCategory.OTHER_EXPENSES] ?: false) },
            numerals = numerals,
            currency = currency,
            valueColor = StatusNegative
        )
        StatementTotalRow(
            label = "${strings.netProfitLine} (${NumberFormatters.formatPercent(summary.netProfitMargin, numerals)})",
            value = NumberFormatters.formatMoney(summary.netProfit, numerals, currency),
            bgColor = if (summary.netProfit >= 0) StatusPositiveSoft else StatusNegativeSoft,
            textColor = if (summary.netProfit >= 0) StatusPositive else StatusNegative
        )
    }
}

@Composable
private fun CashFlowView(
    summary: FinancialSummary,
    strings: AppStrings,
    numerals: NumeralSystem,
    currency: String
) {
    val cf = summary.cashFlowEstimate
    if (cf == null) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = StatusInfoSoft,
            border = BorderStroke(1.dp, StatusInfo.copy(alpha = 0.25f))
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = StatusInfo)
                Text(strings.cfEmpty, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF1A2935))
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Estimate Warning Badge
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = StatusWarningSoft,
            border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.3f))
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(20.dp))
                Column {
                    Text(strings.cfEstimatedBadge, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = StatusWarning)
                    Text(strings.cfDisclaimer, style = MaterialTheme.typography.bodySmall, color = Color(0xFF3F2E00))
                }
            }
        }

        StatementCard {
            SimpleStatementRow(
                label = strings.cfOperating,
                value = NumberFormatters.formatMoney(cf.operatingCashFlow, numerals, currency, showSign = true),
                valueColor = if (cf.operatingCashFlow >= 0) StatusPositive else StatusNegative
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SimpleStatementRow(
                label = strings.cfInvesting,
                value = NumberFormatters.formatMoney(cf.investingCashFlow, numerals, currency, showSign = true),
                valueColor = if (cf.investingCashFlow >= 0) StatusPositive else StatusNegative
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SimpleStatementRow(
                label = strings.cfFinancing,
                value = NumberFormatters.formatMoney(cf.financingCashFlow, numerals, currency, showSign = true),
                valueColor = if (cf.financingCashFlow >= 0) StatusPositive else StatusNegative
            )
            StatementTotalRow(
                label = strings.cfNetChange,
                value = NumberFormatters.formatMoney(cf.netCashChange, numerals, currency, showSign = true),
                bgColor = MaterialTheme.colorScheme.primaryContainer,
                textColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
            SimpleStatementRow(
                label = strings.cfOpening,
                value = NumberFormatters.formatMoney(cf.openingCash, numerals, currency)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SimpleStatementRow(
                label = strings.cfEstClosing,
                value = NumberFormatters.formatMoney(cf.estimatedClosingCash, numerals, currency)
            )
            StatementTotalRow(
                label = strings.cfActualClosing,
                value = NumberFormatters.formatMoney(cf.actualClosingCash, numerals, currency),
                bgColor = StatusPositiveSoft,
                textColor = StatusPositive
            )
        }
    }
}

@Composable
private fun VarianceTableView(
    summary: FinancialSummary,
    strings: AppStrings,
    numerals: NumeralSystem,
    currency: String
) {
    if (!summary.hasPreviousPeriod || summary.varianceItems.isEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = StatusInfoSoft
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = StatusInfo)
                Text(strings.varianceEmpty, style = MaterialTheme.typography.bodyMedium, color = Color(0xFF1A2935))
            }
        }
        return
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            // Table Header
            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TableCellText(strings.accountCol, 200.dp, Color.White, bold = true, align = TextAlign.Start)
                TableCellText(strings.currentPeriod, 110.dp, Color.White, bold = true, align = TextAlign.End)
                TableCellText(strings.previousPeriod, 110.dp, Color.White, bold = true, align = TextAlign.End)
                TableCellText(strings.changeCol, 110.dp, Color.White, bold = true, align = TextAlign.End)
                TableCellText(strings.changePctCol, 86.dp, Color.White, bold = true, align = TextAlign.End)
            }

            summary.varianceItems.forEachIndexed { idx, item ->
                val bg = if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface
                val diffColor = if (item.changeAmount >= 0) StatusPositive else StatusNegative
                Row(
                    modifier = Modifier
                        .background(bg)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.width(200.dp)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = NumberFormatters.localizeDigitsOnly(item.code, numerals),
                            style = NumberTextStyle.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TableNumberText(NumberFormatters.formatCompact(item.currentAmount, numerals, currency), 110.dp, MaterialTheme.colorScheme.onSurface)
                    TableNumberText(NumberFormatters.formatCompact(item.previousAmount, numerals, currency), 110.dp, MaterialTheme.colorScheme.onSurfaceVariant)
                    TableNumberText(NumberFormatters.formatCompact(item.changeAmount, numerals), 110.dp, diffColor)
                    TableNumberText(NumberFormatters.formatPercent(item.changePercent, numerals, showSign = true), 86.dp, diffColor)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun StatementCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun ExpandableCategorySection(
    title: String,
    amount: Double,
    rows: List<TrialBalanceRow>,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    numerals: NumeralSystem,
    currency: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = rows.isNotEmpty(), onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (rows.isNotEmpty()) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = NumberFormatters.formatMoney(amount, numerals, currency),
                style = NumberTextStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                color = valueColor
            )
        }

        if (isExpanded && rows.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                rows.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${NumberFormatters.localizeDigitsOnly(row.code, numerals)}  ${row.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = NumberFormatters.formatMoney(row.naturalBalance(), numerals, currency),
                            style = NumberTextStyle.copy(fontSize = 11.5.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SimpleStatementRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = NumberTextStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = valueColor
        )
    }
}

@Composable
private fun StatementTotalRow(
    label: String,
    value: String,
    bgColor: Color,
    textColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = textColor,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = NumberTextStyle.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Bold),
            color = textColor
        )
    }
}

@Composable
private fun TableCellText(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    color: Color,
    bold: Boolean,
    align: TextAlign
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal),
        color = color,
        textAlign = align,
        maxLines = 1,
        modifier = Modifier.width(width)
    )
}

@Composable
private fun TableNumberText(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    color: Color
) {
    Text(
        text = text,
        style = NumberTextStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
        color = color,
        textAlign = TextAlign.End,
        maxLines = 1,
        modifier = Modifier.width(width)
    )
}
