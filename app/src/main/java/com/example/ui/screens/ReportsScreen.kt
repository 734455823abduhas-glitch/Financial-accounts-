package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Upload
import java.io.File
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.localization.AppStrings
import com.example.localization.NumberFormatters
import com.example.model.AppLanguage
import com.example.model.NumeralSystem
import com.example.model.ReportSettings
import com.example.model.ReportApprovalPolicy
import com.example.model.ReportApprovalStatus
import com.example.ui.MizanUiState
import com.example.ui.components.SectionHeader
import com.example.ui.theme.BrandColorPresets
import com.example.ui.theme.NumberTextStyle
import com.example.ui.theme.StatusNegative
import com.example.ui.theme.StatusPositive
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningSoft

@Composable
fun ReportsScreen(
    state: MizanUiState,
    strings: AppStrings,
    onUpdateSettings: ((ReportSettings) -> ReportSettings) -> Unit,
    onApproveReport: () -> Unit,
    onPickLogo: () -> Unit,
    onExportPdf: () -> Unit,
    onSavePdfToDownloads: () -> Unit,
    onPrintPdf: () -> Unit,
    onExportPptx: () -> Unit,
    onSavePptxToDownloads: () -> Unit,
    onOpenPreview: () -> Unit,
    onLoadSample: () -> Unit,
    onCreateBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = state.settings
    val hasData = state.summary != null
    val reportSummary = state.summary
    val approvalStatus = reportSummary?.let { ReportApprovalPolicy.evaluate(it) }
    val isReportApproved = reportSummary != null &&
        ReportApprovalPolicy.canApprove(reportSummary) &&
        state.approvedReportFingerprint == ReportApprovalPolicy.fingerprint(state.rows, settings)
    val canApproveReport = reportSummary != null &&
        ReportApprovalPolicy.canApprove(reportSummary) &&
        !isReportApproved && !state.isBusy
    val context = LocalContext.current
    val logoBitmap = remember(settings.logoUri) {
        settings.logoUri?.let { uriStr ->
            runCatching {
                val localFile = File(uriStr)
                if (localFile.exists() && localFile.isFile) {
                    BitmapFactory.decodeFile(localFile.absolutePath)
                } else {
                    context.contentResolver.openInputStream(Uri.parse(uriStr))?.use {
                        BitmapFactory.decodeStream(it)
                    }
                }
            }.getOrNull()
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item { SectionHeader(title = strings.reportsTitle) }


            // Local database backup and restore
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            if (settings.language == AppLanguage.AR) "النسخ الاحتياطي والاستعادة" else "Local Backup & Restore",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            if (settings.language == AppLanguage.AR)
                                "يحفظ ميزان المراجعة والتصنيفات اليدوية والفترات ومصدر الاستيراد في ملف JSON واحد."
                            else
                                "Save the trial balance, manual mappings, financial periods, and import source in one JSON file.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (state.rows.isNotEmpty()) {
                            Text(
                                if (settings.language == AppLanguage.AR)
                                    "الحسابات المحفوظة: ${state.rows.size} — المصدر: ${state.sourceLabel ?: "محلي"}"
                                else
                                    "Saved accounts: ${state.rows.size} — Source: ${state.sourceLabel ?: "Local"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = onCreateBackup,
                                enabled = state.rows.isNotEmpty() && !state.isBusy,
                                modifier = Modifier.weight(1f).testTag("create_database_backup_button")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (settings.language == AppLanguage.AR) "إنشاء نسخة" else "Create backup")
                            }
                            OutlinedButton(
                                onClick = onRestoreBackup,
                                enabled = !state.isBusy,
                                modifier = Modifier.weight(1f).testTag("restore_database_backup_button")
                            ) {
                                Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (settings.language == AppLanguage.AR) "استعادة نسخة" else "Restore backup")
                            }
                        }
                    }
                }
            }

            // Export Actions Section
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(strings.exportSection, style = MaterialTheme.typography.titleMedium)

                        if (reportSummary != null && approvalStatus != null) {
                            val statusTitle = if (isReportApproved) {
                                if (settings.language == AppLanguage.AR) "معتمد لهذه البيانات" else "Approved for this data"
                            } else {
                                when (approvalStatus) {
                                    ReportApprovalStatus.COMPLETE_AND_BALANCED ->
                                        if (settings.language == AppLanguage.AR) "مكتمل ومتوازن — جاهز للاعتماد" else "Complete and balanced — ready for approval"
                                    ReportApprovalStatus.UNBALANCED ->
                                        if (settings.language == AppLanguage.AR) "غير متوازن" else "Unbalanced"
                                    ReportApprovalStatus.UNMAPPED_ACCOUNTS ->
                                        if (settings.language == AppLanguage.AR) "يحتوي على حسابات غير مصنفة (${reportSummary.unmappedCount})" else "Contains unmapped accounts (${reportSummary.unmappedCount})"
                                    ReportApprovalStatus.REVIEW_REQUIRED ->
                                        if (settings.language == AppLanguage.AR) "يحتاج إلى مراجعة" else "Requires review"
                                }
                            }
                            val statusDescription = when {
                                isReportApproved -> if (settings.language == AppLanguage.AR)
                                    "سيُصدر التقرير دون علامة المسودة ما دامت البيانات والإعدادات كما هي."
                                else "The report will be exported without a draft watermark while its data and settings remain unchanged."
                                approvalStatus == ReportApprovalStatus.UNBALANCED -> if (settings.language == AppLanguage.AR)
                                    "تحقق من توازن ميزان المراجعة والميزانية قبل الاعتماد."
                                else "Resolve trial-balance and balance-sheet differences before approval."
                                approvalStatus == ReportApprovalStatus.UNMAPPED_ACCOUNTS -> if (settings.language == AppLanguage.AR)
                                    "صنّف جميع الحسابات غير المصنفة ثم أعد التحليل."
                                else "Map all unmapped accounts, then analyze again."
                                approvalStatus == ReportApprovalStatus.REVIEW_REQUIRED -> if (settings.language == AppLanguage.AR)
                                    "راجع التنبيهات والتحذيرات قبل اعتماد التقرير."
                                else "Review warnings and alerts before approving."
                                else -> if (settings.language == AppLanguage.AR)
                                    "يظل التقرير مسودة حتى تضغط اعتماد التقرير صراحة."
                                else "The report remains a draft until you explicitly approve it."
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isReportApproved) StatusPositive.copy(alpha = 0.08f) else StatusWarningSoft,
                                border = BorderStroke(1.dp, if (isReportApproved) StatusPositive.copy(alpha = 0.30f) else StatusWarning.copy(alpha = 0.30f))
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        statusTitle,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isReportApproved) StatusPositive else StatusWarning
                                    )
                                    Text(
                                        statusDescription,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        FilledTonalButton(
                                            onClick = onApproveReport,
                                            enabled = canApproveReport,
                                            modifier = Modifier.testTag("approve_report_button")
                                        ) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isReportApproved) {
                                                if (settings.language == AppLanguage.AR) "تم الاعتماد" else "Approved"
                                            } else {
                                                if (settings.language == AppLanguage.AR) "اعتماد التقرير" else "Approve report"
                                            })
                                        }
                                    }
                                }
                            }
                        }

                        if (!hasData) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        strings.emptyTitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = onLoadSample) {
                                        Text(strings.btnLoadSample)
                                    }
                                }
                            }
                        }

                        // PDF Export Block
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.PictureAsPdf,
                                        contentDescription = null,
                                        tint = StatusNegative,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(strings.exportPdfTitle, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                        Text(strings.exportPdfDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = onOpenPreview,
                                        enabled = hasData && !state.isBusy,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("preview_report_button")
                                    ) {
                                        Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.previewBtn, maxLines = 1)
                                    }
                                    Button(
                                        onClick = onExportPdf,
                                        enabled = hasData && !state.isBusy,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("export_pdf_button")
                                    ) {
                                        Text(if (state.isBusy) strings.exportingText else strings.exportPdfBtn, maxLines = 1)
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = onSavePdfToDownloads,
                                        enabled = hasData && !state.isBusy,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("save_pdf_downloads_button")
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.savePdfDownloadsBtn, maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = onPrintPdf,
                                        enabled = hasData && !state.isBusy,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("print_pdf_button")
                                    ) {
                                        Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.printPdfBtn, maxLines = 1)
                                    }
                                }
                            }
                        }

                        // PowerPoint Export Block
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Slideshow,
                                        contentDescription = null,
                                        tint = Color(0xFFD24726),
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(strings.exportPptxTitle, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                        Text(strings.exportPptxDesc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = StatusWarningSoft,
                                    border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.25f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(16.dp))
                                        Text(
                                            strings.pptxFontNote,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFF543C08)
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = onSavePptxToDownloads,
                                        enabled = hasData && !state.isBusy,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("save_pptx_downloads_button")
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(strings.savePptxDownloadsBtn, maxLines = 1)
                                    }
                                    Button(
                                        onClick = onExportPptx,
                                        enabled = hasData && !state.isBusy,
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB54120)),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("export_pptx_button")
                                    ) {
                                        Icon(Icons.Rounded.Slideshow, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(if (state.isBusy) strings.exportingText else strings.exportPptxBtn, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Report Branding Settings
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(strings.brandingSection, style = MaterialTheme.typography.titleMedium)

                        OutlinedTextField(
                            value = settings.companyName,
                            onValueChange = { v -> onUpdateSettings { it.copy(companyName = v) } },
                            label = { Text(strings.companyNameLabel) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("company_name_input")
                        )

                        OutlinedTextField(
                            value = settings.reportTitle,
                            onValueChange = { v -> onUpdateSettings { it.copy(reportTitle = v) } },
                            label = { Text(strings.reportTitleLabel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = settings.reportDate,
                                onValueChange = { v -> onUpdateSettings { it.copy(reportDate = v) } },
                                label = { Text(strings.reportDateLabel) },
                                singleLine = true,
                                modifier = Modifier.weight(1.3f)
                            )
                            OutlinedTextField(
                                value = settings.currencyLabel,
                                onValueChange = { v -> onUpdateSettings { it.copy(currencyLabel = v) } },
                                label = { Text(strings.currencyLabel) },
                                singleLine = true,
                                modifier = Modifier.weight(0.7f)
                            )
                        }

                        // Brand Color Swatches
                        Text(strings.primaryColorLabel, style = MaterialTheme.typography.labelLarge)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BrandColorPresets.forEach { hex ->
                                val selected = settings.brandColorHex == hex
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable { onUpdateSettings { it.copy(brandColorHex = hex) } }
                                        .testTag("brand_color_${hex.toString(16)}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Logo Picker
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (logoBitmap != null) {
                                Image(
                                    bitmap = logoBitmap.asImageBitmap(),
                                    contentDescription = stringResource(id = R.string.cd_company_logo),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                                )
                            }
                            FilledTonalButton(
                                onClick = onPickLogo,
                                modifier = Modifier.testTag("pick_logo_button")
                            ) {
                                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(strings.pickLogoBtn)
                            }
                            if (settings.logoUri != null) {
                                TextButton(onClick = { onUpdateSettings { it.copy(logoUri = null) } }) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.removeLogoBtn)
                                }
                            }
                        }
                    }
                }
            }

            // Language, Numerals, Theme
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(strings.displaySection, style = MaterialTheme.typography.titleMedium)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(strings.languageLabel, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = settings.language == AppLanguage.AR,
                                onClick = { onUpdateSettings { it.copy(language = AppLanguage.AR) } },
                                label = { Text("العربية (RTL)") },
                                modifier = Modifier.testTag("lang_ar_chip")
                            )
                            FilterChip(
                                selected = settings.language == AppLanguage.EN,
                                onClick = { onUpdateSettings { it.copy(language = AppLanguage.EN) } },
                                label = { Text("English (LTR)") },
                                modifier = Modifier.testTag("lang_en_chip")
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Text(strings.numeralsLabel, style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = settings.numeralSystem == NumeralSystem.WESTERN,
                                onClick = { onUpdateSettings { it.copy(numeralSystem = NumeralSystem.WESTERN) } },
                                label = { Text(strings.westernNumerals) },
                                modifier = Modifier.testTag("numerals_western_chip")
                            )
                            FilterChip(
                                selected = settings.numeralSystem == NumeralSystem.ARABIC_INDIC,
                                onClick = { onUpdateSettings { it.copy(numeralSystem = NumeralSystem.ARABIC_INDIC) } },
                                label = { Text(strings.arabicNumerals) },
                                modifier = Modifier.testTag("numerals_arabic_chip")
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = settings.isDarkMode == false,
                                onClick = { onUpdateSettings { it.copy(isDarkMode = false) } },
                                leadingIcon = { Icon(Icons.Rounded.LightMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(if (settings.language == AppLanguage.AR) "فاتح" else "Light") }
                            )
                            FilterChip(
                                selected = settings.isDarkMode == true,
                                onClick = { onUpdateSettings { it.copy(isDarkMode = true) } },
                                leadingIcon = { Icon(Icons.Rounded.DarkMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(if (settings.language == AppLanguage.AR) "داكن" else "Dark") }
                            )
                            FilterChip(
                                selected = settings.isDarkMode == null,
                                onClick = { onUpdateSettings { it.copy(isDarkMode = null) } },
                                label = { Text(if (settings.language == AppLanguage.AR) "تلقائي" else "System") }
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
fun ReportPreviewDialog(
    state: MizanUiState,
    strings: AppStrings,
    onDismiss: () -> Unit,
    onExportPdf: () -> Unit
) {
    val summary = state.summary ?: return
    val settings = state.settings
    val numerals = settings.numeralSystem
    val currency = settings.currencyLabel
    val brandColor = Color(settings.brandColorHex)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(strings.previewBtn, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                    .background(Color.White)
            ) {
                // Branded Header Preview
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(brandColor)
                        .padding(14.dp)
                ) {
                    Text(settings.reportTitle, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(settings.companyName, style = MaterialTheme.typography.bodySmall, color = Color(0xFFE6F2EC))
                    Text(
                        NumberFormatters.localizeDigitsOnly(settings.reportDate, numerals),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFF5DF9D)
                    )
                }

                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PreviewRow(strings.kpiTotalAssets, NumberFormatters.formatMoney(summary.totalAssets, numerals, currency))
                    PreviewRow(strings.kpiTotalLiabilities, NumberFormatters.formatMoney(summary.totalLiabilities, numerals, currency))
                    PreviewRow(strings.kpiEquity, NumberFormatters.formatMoney(summary.totalEquityWithProfit, numerals, currency))
                    HorizontalDivider()
                    PreviewRow(strings.kpiRevenue, NumberFormatters.formatMoney(summary.revenue, numerals, currency))
                    PreviewRow(strings.grossProfit, NumberFormatters.formatMoney(summary.grossProfit, numerals, currency))
                    PreviewRow(
                        strings.kpiNetProfit,
                        NumberFormatters.formatMoney(summary.netProfit, numerals, currency),
                        valueColor = if (summary.netProfit >= 0) StatusPositive else StatusNegative
                    )
                    HorizontalDivider()
                    PreviewRow(strings.kpiCurrentRatio, NumberFormatters.formatRatio(summary.currentRatio, numerals))
                    PreviewRow(strings.kpiDebtRatio, NumberFormatters.formatPercent(summary.debtRatio, numerals))
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onDismiss()
                onExportPdf()
            }) {
                Text(strings.exportPdfBtn)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.btnClose) }
        }
    )
}

@Composable
private fun PreviewRow(label: String, value: String, valueColor: Color = Color(0xFF13221C)) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Color(0xFF4B5C54))
        Text(value, style = NumberTextStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold), color = valueColor)
    }
}
