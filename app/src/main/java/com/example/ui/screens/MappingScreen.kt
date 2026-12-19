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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.model.AccountCategory
import com.example.model.AppLanguage
import com.example.model.NumeralSystem
import com.example.model.TrialBalanceRow
import com.example.ui.MizanUiState
import com.example.ui.components.SectionHeader
import com.example.ui.theme.ChartEmerald
import com.example.ui.theme.ChartGold
import com.example.ui.theme.NumberTextStyle
import com.example.ui.theme.StatusNegative
import com.example.ui.theme.StatusPositive
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningSoft

@Composable
fun MappingScreen(
    state: MizanUiState,
    strings: AppStrings,
    onCategoryChange: (String, AccountCategory) -> Unit,
    onToggleCash: (String) -> Unit,
    onAutoMap: () -> Unit,
    onSaveTemplate: () -> Unit,
    onLoadTemplate: () -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (AccountCategory?, Boolean) -> Unit,
    onLoadSample: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = state.settings.language
    val numerals = state.settings.numeralSystem
    val currency = state.settings.currencyLabel
    val filteredRows = remember(state.rows, state.mappingSearchQuery, state.mappingFilterCategory, state.showOnlyUnmapped) {
        val q = state.mappingSearchQuery.trim().lowercase()
        state.rows.filter { row ->
            val matchQuery = q.isEmpty() || row.name.lowercase().contains(q) || row.code.lowercase().contains(q)
            val matchCat = when {
                state.showOnlyUnmapped -> row.category == AccountCategory.UNMAPPED
                state.mappingFilterCategory != null -> row.category == state.mappingFilterCategory
                else -> true
            }
            matchQuery && matchCat
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 960.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionHeader(
                    title = strings.mappingTitle,
                    subtitle = strings.mappingSubtitle
                )
            }

            if (state.rows.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(strings.emptyTitle, style = MaterialTheme.typography.titleMedium)
                            FilledTonalButton(onClick = onLoadSample) {
                                Text(strings.btnLoadSample)
                            }
                        }
                    }
                }
            } else {
                // Action Buttons Row (Auto-Map, Save JSON, Load JSON)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onAutoMap,
                            modifier = Modifier.testTag("auto_map_button")
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.btnAutoMap)
                        }
                        OutlinedButton(
                            onClick = onSaveTemplate,
                            modifier = Modifier.testTag("save_template_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.btnSaveTemplate)
                        }
                        OutlinedButton(
                            onClick = onLoadTemplate,
                            modifier = Modifier.testTag("load_template_button")
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.btnLoadTemplate)
                        }
                    }
                }

                // Search bar
                item {
                    OutlinedTextField(
                        value = state.mappingSearchQuery,
                        onValueChange = onSearchChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("mapping_search_input"),
                        placeholder = { Text(strings.searchHint) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.mappingSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = strings.btnClose)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                }

                // Category Filter Chips
                item {
                    val unmappedCount = state.rows.count { it.category == AccountCategory.UNMAPPED }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = state.mappingFilterCategory == null && !state.showOnlyUnmapped,
                            onClick = { onFilterChange(null, false) },
                            label = { Text("${strings.filterAll} (${state.rows.size})") }
                        )
                        if (unmappedCount > 0 || state.showOnlyUnmapped) {
                            FilterChip(
                                selected = state.showOnlyUnmapped,
                                onClick = { onFilterChange(null, true) },
                                label = { Text("${strings.filterUnmapped} ($unmappedCount)") }
                            )
                        }
                        AccountCategory.entries.filter { it != AccountCategory.UNMAPPED }.forEach { cat ->
                            val count = state.rows.count { it.category == cat }
                            FilterChip(
                                selected = state.mappingFilterCategory == cat && !state.showOnlyUnmapped,
                                onClick = { onFilterChange(cat, false) },
                                label = { Text("${cat.shortLabel(lang)} ($count)") }
                            )
                        }
                    }
                }

                // Account Cards
                items(filteredRows, key = { it.id }) { row ->
                    AccountMappingCard(
                        row = row,
                        lang = lang,
                        numerals = numerals,
                        currency = currency,
                        strings = strings,
                        onCategoryChange = { onCategoryChange(row.id, it) },
                        onToggleCash = { onToggleCash(row.id) }
                    )
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun AccountMappingCard(
    row: TrialBalanceRow,
    lang: AppLanguage,
    numerals: NumeralSystem,
    currency: String,
    strings: AppStrings,
    onCategoryChange: (AccountCategory) -> Unit,
    onToggleCash: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val isUnmapped = row.category == AccountCategory.UNMAPPED
    val badgeColor = when (row.category) {
        AccountCategory.CURRENT_ASSETS, AccountCategory.NON_CURRENT_ASSETS -> ChartEmerald
        AccountCategory.CURRENT_LIABILITIES, AccountCategory.NON_CURRENT_LIABILITIES -> Color(0xFFC2593F)
        AccountCategory.EQUITY -> ChartGold
        AccountCategory.REVENUE -> StatusPositive
        AccountCategory.COST_OF_SALES, AccountCategory.OPERATING_EXPENSES, AccountCategory.OTHER_EXPENSES -> Color(0xFF3E5278)
        AccountCategory.UNMAPPED -> StatusWarning
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isUnmapped) StatusWarningSoft else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isUnmapped) StatusWarning.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Code + Name
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = NumberFormatters.localizeDigitsOnly(row.code, numerals),
                        style = NumberTextStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Balances row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BalanceMiniPill(strings.debitCol, NumberFormatters.formatMoney(row.debit, numerals, currency, decimals = 0), StatusPositive)
                BalanceMiniPill(strings.creditCol, NumberFormatters.formatMoney(row.credit, numerals, currency, decimals = 0), StatusNegative)
                if (row.hasPrevious) {
                    val prevNet = row.previousNaturalBalance()
                    BalanceMiniPill(strings.prevCol, NumberFormatters.formatCompact(prevNet, numerals), MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Category Dropdown + Optional Cash Tag
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { expanded = true }
                            .testTag("category_dropdown_${row.code}"),
                        shape = RoundedCornerShape(12.dp),
                        color = badgeColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = row.category.label(lang),
                                style = MaterialTheme.typography.labelLarge,
                                color = badgeColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = badgeColor)
                        }
                    }

                    DropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        AccountCategory.entries.forEach { cat ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        cat.label(lang),
                                        fontWeight = if (cat == row.category) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    expanded = false
                                    onCategoryChange(cat)
                                }
                            )
                        }
                    }
                }

                if (row.category == AccountCategory.CURRENT_ASSETS) {
                    FilterChip(
                        selected = row.isCashAccount,
                        onClick = onToggleCash,
                        leadingIcon = {
                            Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(if (lang == AppLanguage.AR) "نقدية" else "Cash", maxLines = 1) },
                        modifier = Modifier.testTag("cash_chip_${row.code}")
                    )
                }
            }
        }
    }
}

@Composable
private fun BalanceMiniPill(label: String, value: String, color: Color) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = NumberTextStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
            color = color
        )
    }
}
