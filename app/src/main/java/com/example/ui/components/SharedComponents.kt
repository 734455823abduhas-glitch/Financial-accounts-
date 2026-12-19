package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.model.AlertSeverity
import com.example.model.AppLanguage
import com.example.model.FinancialSummary
import com.example.model.NumeralSystem
import com.example.model.SmartAlert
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
fun BalanceStatusBanner(
    summary: FinancialSummary,
    strings: AppStrings,
    numerals: NumeralSystem,
    currency: String,
    accountCount: Int,
    modifier: Modifier = Modifier
) {
    val balanced = summary.isTrialBalanced
    val bgColor = if (balanced) StatusPositiveSoft else StatusNegativeSoft
    val fgColor = if (balanced) StatusPositive else StatusNegative
    val icon = if (balanced) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        border = BorderStroke(1.dp, fgColor.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = if (balanced) strings.tbBalanced else strings.tbUnbalanced,
                    tint = fgColor,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = if (balanced) strings.tbBalanced else strings.tbUnbalanced,
                    style = MaterialTheme.typography.titleMedium,
                    color = fgColor,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White.copy(alpha = 0.85f)
                ) {
                    Text(
                        text = "${NumberFormatters.localizeDigitsOnly(accountCount.toString(), numerals)} ${strings.accountsCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = fgColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MiniTotalChip(
                    label = strings.totalDebit,
                    value = NumberFormatters.formatMoney(summary.totalDebit, numerals, currency, decimals = 0),
                    valueColor = Color(0xFF13221C)
                )
                MiniTotalChip(
                    label = strings.totalCredit,
                    value = NumberFormatters.formatMoney(summary.totalCredit, numerals, currency, decimals = 0),
                    valueColor = Color(0xFF13221C)
                )
                MiniTotalChip(
                    label = strings.difference,
                    value = NumberFormatters.formatMoney(summary.trialBalanceDiff, numerals, currency, decimals = 2),
                    valueColor = fgColor
                )
            }
        }
    }
}

@Composable
private fun MiniTotalChip(label: String, value: String, valueColor: Color) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF4B5C54)
        )
        Text(
            text = value,
            style = NumberTextStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun KpiMetricCard(
    label: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    deltaText: String? = null,
    deltaPositive: Boolean = true,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Text(
                text = value,
                style = NumberTextStyle.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (deltaText != null) {
                val badgeBg = if (deltaPositive) StatusPositiveSoft else StatusNegativeSoft
                val badgeFg = if (deltaPositive) StatusPositive else StatusNegative
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeBg
                ) {
                    Text(
                        text = deltaText,
                        style = NumberTextStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun AlertRowCard(
    alert: SmartAlert,
    language: AppLanguage,
    modifier: Modifier = Modifier
) {
    val (bg, fg, icon) = when (alert.severity) {
        AlertSeverity.ERROR -> Triple(StatusNegativeSoft, StatusNegative, Icons.Rounded.ErrorOutline)
        AlertSeverity.WARNING -> Triple(StatusWarningSoft, StatusWarning, Icons.Rounded.WarningAmber)
        AlertSeverity.INFO -> Triple(StatusInfoSoft, StatusInfo, Icons.Rounded.Info)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.22f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = alert.title(language),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = fg
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = alert.message(language),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF1F2A25)
                )
            }
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing?.invoke()
    }
}
