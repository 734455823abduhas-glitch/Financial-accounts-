package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccountingEngine
import com.example.data.MappingTemplateStore
import com.example.data.ParseResult
import com.example.data.SampleTrialBalance
import com.example.data.TrialBalanceParser
import com.example.export.PdfReportExporter
import com.example.export.PptxReportExporter
import com.example.export.SaveResult
import com.example.export.ShareHelper
import java.io.File
import com.example.model.AccountCategory
import com.example.model.AppLanguage
import com.example.model.FinancialSummary
import com.example.model.NumeralSystem
import com.example.model.ReportSettings
import com.example.model.TrialBalanceRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class MainTab {
    DASHBOARD, MAPPING, STATEMENTS, REPORTS
}

enum class StatementTab {
    BALANCE_SHEET, INCOME, CASH_FLOW, VARIANCE
}

data class MizanUiState(
    val rows: List<TrialBalanceRow> = emptyList(),
    val summary: FinancialSummary? = null,
    val settings: ReportSettings = ReportSettings(),
    val activeTab: MainTab = MainTab.DASHBOARD,
    val activeStatementTab: StatementTab = StatementTab.BALANCE_SHEET,
    val sourceLabel: String? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val showPasteDialog: Boolean = false,
    val showPreviewDialog: Boolean = false,
    val mappingSearchQuery: String = "",
    val mappingFilterCategory: AccountCategory? = null,
    val showOnlyUnmapped: Boolean = false,
    val pendingSafExport: Pair<File, String>? = null
)

class MizanViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        MizanUiState(
            settings = MappingTemplateStore.loadSettings(application)
        )
    )
    val uiState: StateFlow<MizanUiState> = _uiState.asStateFlow()

    private fun appContext() = getApplication<Application>()

    private fun isAr(): Boolean = _uiState.value.settings.language == AppLanguage.AR

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectStatementTab(tab: StatementTab) {
        _uiState.update { it.copy(activeStatementTab = tab) }
    }

    fun openPasteDialog(open: Boolean) {
        _uiState.update { it.copy(showPasteDialog = open) }
    }

    fun openPreviewDialog(open: Boolean) {
        _uiState.update { it.copy(showPreviewDialog = open) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun loadSampleData() {
        val sample = SampleTrialBalance.loadBalancedSample()
        val summary = AccountingEngine.analyze(sample)
        _uiState.update {
            it.copy(
                rows = sample,
                summary = summary,
                sourceLabel = if (isAr()) "عينة جاهزة — شركة النور (2025/2026)" else "Sample — Al-Noor Co. (2025/2026)",
                statusMessage = if (isAr()) "تم تحميل 26 حساباً مع مقارنة الفترة السابقة بنجاح." else "Loaded 26 accounts with prior period comparison.",
                errorMessage = null,
                activeTab = MainTab.DASHBOARD
            )
        }
    }

    fun clearAllData() {
        _uiState.update {
            it.copy(
                rows = emptyList(),
                summary = null,
                sourceLabel = null,
                mappingSearchQuery = "",
                mappingFilterCategory = null,
                showOnlyUnmapped = false,
                statusMessage = if (isAr()) "تم مسح البيانات المحلية." else "Local data cleared."
            )
        }
    }

    fun importFromUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                TrialBalanceParser.parseFromUri(appContext(), uri)
            }
            handleParseResult(result)
        }
    }

    fun importFromPastedText(rawText: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, showPasteDialog = false, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                TrialBalanceParser.parseCsvOrText(rawText, if (isAr()) "بيانات ملصقة" else "Pasted Data")
            }
            handleParseResult(result)
        }
    }

    private fun handleParseResult(result: ParseResult) {
        when (result) {
            is ParseResult.Success -> {
                val summary = AccountingEngine.analyze(result.rows)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        rows = result.rows,
                        summary = summary,
                        sourceLabel = result.sourceLabel,
                        activeTab = MainTab.DASHBOARD,
                        statusMessage = if (isAr()) {
                            "تم استيراد ${result.rows.size} حساباً محلياً بنجاح."
                        } else {
                            "Imported ${result.rows.size} accounts locally."
                        },
                        errorMessage = null
                    )
                }
            }
            is ParseResult.Error -> {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = if (isAr()) result.messageAr else result.messageEn
                    )
                }
            }
        }
    }

    fun updateRowCategory(rowId: String, category: AccountCategory) {
        val updated = _uiState.value.rows.map { row ->
            if (row.id == rowId) {
                val keepCash = if (category != AccountCategory.CURRENT_ASSETS) false else row.isCashAccount
                row.copy(category = category, isCashAccount = keepCash)
            } else row
        }
        val summary = AccountingEngine.analyze(updated)
        _uiState.update { it.copy(rows = updated, summary = summary) }
    }

    fun toggleCashAccount(rowId: String) {
        val updated = _uiState.value.rows.map { row ->
            if (row.id == rowId && row.category == AccountCategory.CURRENT_ASSETS) {
                row.copy(isCashAccount = !row.isCashAccount)
            } else row
        }
        val summary = AccountingEngine.analyze(updated)
        _uiState.update { it.copy(rows = updated, summary = summary) }
    }

    fun runAutoMapping() {
        val updated = _uiState.value.rows.map { row ->
            val cat = TrialBalanceParser.autoMapCategory(row.code, row.name)
            val isCash = TrialBalanceParser.detectCashAccount(row.code, row.name, cat)
            row.copy(category = cat, isCashAccount = isCash)
        }
        val summary = AccountingEngine.analyze(updated)
        _uiState.update {
            it.copy(
                rows = updated,
                summary = summary,
                statusMessage = if (isAr()) "تم تحديث التصنيف الذكي لجميع الحسابات." else "Smart auto-mapping applied to all accounts."
            )
        }
    }

    fun updateMappingSearch(query: String) {
        _uiState.update { it.copy(mappingSearchQuery = query) }
    }

    fun updateMappingFilter(category: AccountCategory?, onlyUnmapped: Boolean = false) {
        _uiState.update {
            it.copy(
                mappingFilterCategory = category,
                showOnlyUnmapped = onlyUnmapped
            )
        }
    }

    fun exportMappingTemplateToUri(uri: Uri) {
        viewModelScope.launch {
            val rows = _uiState.value.rows
            if (rows.isEmpty()) return@launch
            val ok = withContext(Dispatchers.IO) {
                val json = MappingTemplateStore.exportTemplateJson(rows)
                MappingTemplateStore.saveDefaultTemplateLocally(appContext(), rows)
                MappingTemplateStore.writeJsonToUri(appContext(), uri, json)
            }
            _uiState.update {
                it.copy(
                    statusMessage = if (ok) {
                        if (isAr()) "تم حفظ قالب التصنيف JSON بنجاح." else "Mapping template JSON saved."
                    } else null,
                    errorMessage = if (!ok) {
                        if (isAr()) "تعذّر حفظ ملف JSON." else "Failed to save JSON file."
                    } else null
                )
            }
        }
    }

    fun importMappingTemplateFromUri(uri: Uri) {
        viewModelScope.launch {
            val currentRows = _uiState.value.rows
            if (currentRows.isEmpty()) {
                _uiState.update {
                    it.copy(
                        errorMessage = if (isAr()) "استورد ميزان المراجعة أولاً قبل تطبيق قالب التصنيف." else "Import a Trial Balance first before applying a mapping template."
                    )
                }
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                val json = MappingTemplateStore.readJsonFromUri(appContext(), uri) ?: return@withContext null
                runCatching { MappingTemplateStore.applyTemplateJson(json, currentRows) }.getOrNull()
            }
            if (result != null) {
                val (updatedRows, matchedCount) = result
                val summary = AccountingEngine.analyze(updatedRows)
                _uiState.update {
                    it.copy(
                        rows = updatedRows,
                        summary = summary,
                        statusMessage = if (isAr()) "تم تطبيق القالب على $matchedCount حساباً." else "Template applied to $matchedCount accounts.",
                        errorMessage = null
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        errorMessage = if (isAr()) "ملف JSON غير صالح لقالب التصنيف." else "Invalid JSON mapping template file."
                    )
                }
            }
        }
    }

    fun updateSettings(transform: (ReportSettings) -> ReportSettings) {
        val updated = transform(_uiState.value.settings)
        _uiState.update { it.copy(settings = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            MappingTemplateStore.saveSettings(appContext(), updated)
        }
    }

    fun toggleLanguage() {
        updateSettings { s ->
            val next = if (s.language == AppLanguage.AR) AppLanguage.EN else AppLanguage.AR
            s.copy(
                language = next,
                reportTitle = if (next == AppLanguage.AR && s.reportTitle == "Financial Analysis Report") {
                    "التقرير المالي التحليلي"
                } else if (next == AppLanguage.EN && s.reportTitle == "التقرير المالي التحليلي") {
                    "Financial Analysis Report"
                } else s.reportTitle
            )
        }
    }

    fun setNumeralSystem(system: NumeralSystem) {
        updateSettings { it.copy(numeralSystem = system) }
    }

    fun persistLogoFromUri(uri: Uri) {
        viewModelScope.launch {
            val localPath = withContext(Dispatchers.IO) {
                ShareHelper.persistLogoLocally(appContext(), uri)
            }
            if (localPath != null) {
                updateSettings { it.copy(logoUri = localPath) }
                _uiState.update {
                    it.copy(statusMessage = if (isAr()) "تم حفظ شعار الشركة محلياً." else "Company logo saved locally.")
                }
            } else {
                _uiState.update {
                    it.copy(errorMessage = if (isAr()) "تعذّر حفظ الشعار، جرّب صورة أخرى." else "Could not save logo image.")
                }
            }
        }
    }

    fun clearPendingSafExport() {
        _uiState.update { it.copy(pendingSafExport = null) }
    }

    fun completeSafSave(destUri: Uri) {
        val pending = _uiState.value.pendingSafExport ?: return
        val (file, _) = pending
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                ShareHelper.copyFileToUri(appContext(), file, destUri)
            }
            _uiState.update {
                it.copy(
                    pendingSafExport = null,
                    statusMessage = if (ok) {
                        if (isAr()) "تم حفظ الملف بنجاح: ${file.name}" else "File saved: ${file.name}"
                    } else null,
                    errorMessage = if (!ok) {
                        if (isAr()) "فشل حفظ الملف في الموقع المحدد." else "Failed to save file."
                    } else null
                )
            }
        }
    }

    fun savePdfToDownloads() {
        val summary = _uiState.value.summary ?: return
        val settings = _uiState.value.settings
        val mime = "application/pdf"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = PdfReportExporter.export(appContext(), summary, settings)
                    file to ShareHelper.saveToDownloads(appContext(), file, mime)
                }
            }
            handleSaveResult(result, mime)
        }
    }

    fun savePptxToDownloads() {
        val summary = _uiState.value.summary ?: return
        val settings = _uiState.value.settings
        val mime = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = PptxReportExporter.export(appContext(), summary, settings)
                    file to ShareHelper.saveToDownloads(appContext(), file, mime)
                }
            }
            handleSaveResult(result, mime)
        }
    }

    private fun handleSaveResult(result: Result<Pair<File, SaveResult>>, mimeType: String) {
        result.fold(
            onSuccess = { (file, saveState) ->
                when (saveState) {
                    is SaveResult.SavedToDownloads -> _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = if (isAr()) {
                                "تم الحفظ في ${saveState.displayName}"
                            } else {
                                "Saved to ${saveState.displayName}"
                            }
                        )
                    }
                    is SaveResult.RequiresSafPicker -> _uiState.update {
                        it.copy(isBusy = false, pendingSafExport = file to mimeType)
                    }
                    is SaveResult.Error -> _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = if (isAr()) "فشل الحفظ: ${saveState.message}" else "Save failed: ${saveState.message}"
                        )
                    }
                }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = if (isAr()) "فشل توليد الملف: ${err.localizedMessage}" else "Export failed: ${err.localizedMessage}"
                    )
                }
            }
        )
    }

    fun printPdf() {
        val summary = _uiState.value.summary ?: return
        val settings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { PdfReportExporter.export(appContext(), summary, settings) }
            }
            result.fold(
                onSuccess = { file ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = if (isAr()) "تم تجهيز الملف للطباعة." else "PDF ready for printing."
                        )
                    }
                    runCatching {
                        ShareHelper.printPdfFile(appContext(), file, settings.reportTitle)
                    }.onFailure { err ->
                        _uiState.update {
                            it.copy(
                                errorMessage = if (isAr()) "تعذّر فتح خدمة الطباعة: ${err.localizedMessage}" else "Print service unavailable: ${err.localizedMessage}"
                            )
                        }
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = if (isAr()) "فشل توليد PDF: ${err.localizedMessage}" else "PDF generation failed: ${err.localizedMessage}"
                        )
                    }
                }
            )
        }
    }

    fun exportAndSharePdf() {
        val summary = _uiState.value.summary ?: return
        val settings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { PdfReportExporter.export(appContext(), summary, settings) }
            }
            result.fold(
                onSuccess = { file ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = if (isAr()) "تم إنشاء تقرير PDF بنجاح." else "PDF report generated successfully."
                        )
                    }
                    runCatching {
                        ShareHelper.shareFile(
                            appContext(),
                            file,
                            "application/pdf",
                            if (isAr()) "مشاركة تقرير PDF" else "Share PDF Report"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = if (isAr()) "فشل توليد PDF: ${err.localizedMessage}" else "PDF export failed: ${err.localizedMessage}"
                        )
                    }
                }
            )
        }
    }

    fun exportAndSharePptx() {
        val summary = _uiState.value.summary ?: return
        val settings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { PptxReportExporter.export(appContext(), summary, settings) }
            }
            result.fold(
                onSuccess = { file ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = if (isAr()) "تم إنشاء عرض PowerPoint (.pptx) بنجاح." else "PowerPoint (.pptx) generated successfully."
                        )
                    }
                    runCatching {
                        ShareHelper.shareFile(
                            appContext(),
                            file,
                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                            if (isAr()) "مشاركة عرض PowerPoint" else "Share PowerPoint Presentation"
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = if (isAr()) "فشل توليد PPTX: ${err.localizedMessage}" else "PPTX export failed: ${err.localizedMessage}"
                        )
                    }
                }
            )
        }
    }
}
