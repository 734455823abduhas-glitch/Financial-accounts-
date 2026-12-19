package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AccountingEngine
import com.example.data.AccountingValidationException
import com.example.data.MappingTemplateStore
import com.example.data.BackupDecodeResult
import com.example.data.MizanBackupManager
import com.example.data.MizanRepository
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
import com.example.model.ReportApprovalPolicy
import com.example.model.ReportApprovalStatus
import com.example.model.TrialBalanceRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    val sourceAccountCount: Int = 0,
    val currentPeriodLabel: String = "الفترة الحالية",
    val previousPeriodLabel: String? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val showPasteDialog: Boolean = false,
    val showPreviewDialog: Boolean = false,
    val mappingSearchQuery: String = "",
    val mappingFilterCategory: AccountCategory? = null,
    val showOnlyUnmapped: Boolean = false,
    val pendingSafExport: Pair<File, String>? = null,
    val approvedReportFingerprint: String? = null
)

class MizanViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        MizanUiState(
            settings = MappingTemplateStore.loadSettings(application)
        )
    )
    val uiState: StateFlow<MizanUiState> = _uiState.asStateFlow()

    private val repository = MizanRepository(application)
    private val persistenceMutex = Mutex()

    init {
        viewModelScope.launch {
            val stored = runCatching {
                withContext(Dispatchers.IO) { repository.load() }
            }.getOrNull()
            if (stored != null) {
                val analysis = runCatching { AccountingEngine.analyze(stored.rows) }
                _uiState.update {
                    if (analysis.isSuccess) {
                        it.copy(
                            rows = stored.rows,
                            summary = analysis.getOrThrow(),
                            sourceLabel = stored.metadata.sourceLabel,
                            sourceAccountCount = stored.metadata.sourceAccountCount,
                            currentPeriodLabel = stored.metadata.currentPeriodLabel,
                            previousPeriodLabel = stored.metadata.previousPeriodLabel,
                            statusMessage = if (isAr()) {
                                "تمت استعادة ${stored.rows.size} حساباً محفوظاً محلياً."
                            } else {
                                "Restored ${stored.rows.size} locally saved accounts."
                            }
                        )
                    } else {
                        it.copy(
                            rows = stored.rows,
                            summary = null,
                            sourceLabel = stored.metadata.sourceLabel,
                            sourceAccountCount = stored.metadata.sourceAccountCount,
                            errorMessage = if (isAr()) {
                                "تعذّر تحليل البيانات المحفوظة: ${analysis.exceptionOrNull()?.message}"
                            } else {
                                "Saved data failed validation: ${analysis.exceptionOrNull()?.message}"
                            }
                        )
                    }
                }
            }
        }
    }

    private fun persistDataset(
        rows: List<TrialBalanceRow>,
        sourceLabel: String?,
        sourceAccountCount: Int,
        currentPeriodLabel: String,
        previousPeriodLabel: String?
    ) {
        val safeSource = sourceLabel ?: "Local dataset"
        viewModelScope.launch {
            runCatching {
                persistenceMutex.withLock {
                    withContext(Dispatchers.IO) {
                        repository.save(
                            rows = rows,
                            sourceLabel = safeSource,
                            sourceAccountCount = sourceAccountCount.coerceAtLeast(rows.size),
                            currentPeriodLabel = currentPeriodLabel,
                            previousPeriodLabel = previousPeriodLabel
                        )
                    }
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        errorMessage = if (isAr()) {
                            "تعذّر حفظ البيانات في قاعدة البيانات المحلية: ${error.localizedMessage}"
                        } else {
                            "Could not save local database: ${error.localizedMessage}"
                        }
                    )
                }
            }
        }
    }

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
                sourceAccountCount = sample.size,
                currentPeriodLabel = "2026",
                previousPeriodLabel = "2025",
                statusMessage = if (isAr()) "تم تحميل 26 حساباً مع مقارنة الفترة السابقة بنجاح." else "Loaded 26 accounts with prior period comparison.",
                errorMessage = null,
                activeTab = MainTab.DASHBOARD
            )
        }
        persistDataset(
            rows = sample,
            sourceLabel = if (isAr()) "عينة جاهزة — شركة النور (2025/2026)" else "Sample — Al-Noor Co. (2025/2026)",
            sourceAccountCount = sample.size,
            currentPeriodLabel = "2026",
            previousPeriodLabel = "2025"
        )
    }

    fun clearAllData() {
        _uiState.update {
            it.copy(
                rows = emptyList(),
                summary = null,
                sourceLabel = null,
                sourceAccountCount = 0,
                currentPeriodLabel = "الفترة الحالية",
                previousPeriodLabel = null,
                mappingSearchQuery = "",
                mappingFilterCategory = null,
                showOnlyUnmapped = false,
                statusMessage = if (isAr()) "تم مسح البيانات المحلية." else "Local data cleared."
            )
        }
        viewModelScope.launch {
            runCatching {
                persistenceMutex.withLock {
                    withContext(Dispatchers.IO) { repository.clear() }
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(errorMessage = if (isAr()) {
                        "تعذّر مسح قاعدة البيانات: ${error.localizedMessage}"
                    } else {
                        "Could not clear local database: ${error.localizedMessage}"
                    })
                }
            }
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

    private suspend fun handleParseResult(result: ParseResult) {
        when (result) {
            is ParseResult.Success -> {
                val summary = try {
                    AccountingEngine.analyze(result.rows)
                } catch (error: AccountingValidationException) {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            statusMessage = null,
                            errorMessage = if (isAr()) {
                                "رُفض الاستيراد بسبب أخطاء في ميزان المراجعة:\n${error.message}"
                            } else {
                                "Import rejected because the trial balance contains invalid rows:\n${error.message}"
                            }
                        )
                    }
                    return
                }
                val persistenceError = runCatching {
                    persistenceMutex.withLock {
                        withContext(Dispatchers.IO) {
                            repository.save(
                                rows = result.rows,
                            sourceLabel = result.sourceLabel,
                            sourceAccountCount = result.sourceAccountCount,
                            currentPeriodLabel = if (result.rows.any { it.hasPrevious }) "الفترة الحالية" else "الفترة المستوردة",
                                previousPeriodLabel = if (result.rows.any { it.hasPrevious }) "الفترة السابقة" else null
                            )
                        }
                    }
                }.exceptionOrNull()
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        rows = result.rows,
                        summary = summary,
                        sourceLabel = result.sourceLabel,
                        sourceAccountCount = result.sourceAccountCount,
                        currentPeriodLabel = if (result.rows.any { row -> row.hasPrevious }) "الفترة الحالية" else "الفترة المستوردة",
                        previousPeriodLabel = if (result.rows.any { row -> row.hasPrevious }) "الفترة السابقة" else null,
                        activeTab = MainTab.DASHBOARD,
                        statusMessage = if (isAr()) {
                            "تم استيراد ومطابقة ${result.importedAccountCount} من ${result.sourceAccountCount} حساباً."
                        } else {
                            "Imported and reconciled ${result.importedAccountCount} of ${result.sourceAccountCount} accounts."
                        },
                        errorMessage = persistenceError?.let { error ->
                            if (isAr()) "تم الاستيراد لكن تعذّر حفظ البيانات محلياً: ${error.localizedMessage}"
                            else "Import succeeded but local persistence failed: ${error.localizedMessage}"
                        }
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

    fun approveCurrentReport() {
        val snapshot = _uiState.value
        val summary = snapshot.summary ?: return
        if (!ReportApprovalPolicy.canApprove(summary)) {
            val message = when (ReportApprovalPolicy.evaluate(summary)) {
                ReportApprovalStatus.UNBALANCED ->
                    if (isAr()) "لا يمكن اعتماد التقرير قبل معالجة عدم التوازن." else "The report cannot be approved while it is unbalanced."
                ReportApprovalStatus.UNMAPPED_ACCOUNTS ->
                    if (isAr()) "لا يمكن اعتماد التقرير قبل تصنيف جميع الحسابات." else "Classify all accounts before approving the report."
                ReportApprovalStatus.REVIEW_REQUIRED ->
                    if (isAr()) "توجد تنبيهات تتطلب المراجعة قبل الاعتماد." else "Review the outstanding alerts before approving the report."
                ReportApprovalStatus.COMPLETE_AND_BALANCED -> ""
            }
            _uiState.update { it.copy(errorMessage = message, statusMessage = null) }
            return
        }

        val approvedFingerprint = ReportApprovalPolicy.fingerprint(snapshot.rows, snapshot.settings)
        _uiState.update { current ->
            val currentFingerprint = ReportApprovalPolicy.fingerprint(current.rows, current.settings)
            if (currentFingerprint != approvedFingerprint || current.summary == null ||
                !ReportApprovalPolicy.canApprove(current.summary)
            ) {
                current.copy(errorMessage = if (isAr()) {
                    "تغيرت البيانات أثناء الاعتماد؛ راجع حالة التقرير ثم أعد المحاولة."
                } else {
                    "The report changed during approval. Review its status and try again."
                })
            } else {
                current.copy(
                    approvedReportFingerprint = approvedFingerprint,
                    statusMessage = if (isAr()) "تم اعتماد التقرير لهذه البيانات والإعدادات." else "This report version has been approved."
                )
            }
        }
    }

    private fun isSnapshotApproved(snapshot: MizanUiState): Boolean {
        val summary = snapshot.summary ?: return false
        return ReportApprovalPolicy.canApprove(summary) &&
            snapshot.approvedReportFingerprint == ReportApprovalPolicy.fingerprint(snapshot.rows, snapshot.settings)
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
        persistCurrentSnapshot(updated)
    }

    fun toggleCashAccount(rowId: String) {
        val updated = _uiState.value.rows.map { row ->
            if (row.id == rowId && row.category == AccountCategory.CURRENT_ASSETS) {
                row.copy(isCashAccount = !row.isCashAccount)
            } else row
        }
        val summary = AccountingEngine.analyze(updated)
        _uiState.update { it.copy(rows = updated, summary = summary) }
        persistCurrentSnapshot(updated)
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
        persistCurrentSnapshot(updated)
    }

    private fun persistCurrentSnapshot(rows: List<TrialBalanceRow>) {
        val state = _uiState.value
        if (rows.isEmpty()) return
        persistDataset(
            rows = rows,
            sourceLabel = state.sourceLabel,
            sourceAccountCount = state.sourceAccountCount.coerceAtLeast(rows.size),
            currentPeriodLabel = state.currentPeriodLabel,
            previousPeriodLabel = state.previousPeriodLabel
        )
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
                persistCurrentSnapshot(updatedRows)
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


    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stored = persistenceMutex.withLock {
                        withContext(Dispatchers.IO) { repository.load() }
                    } ?: return@runCatching false
                    val json = MizanBackupManager.encode(stored)
                    MizanBackupManager.writeToUri(appContext(), uri, json)
                }
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    statusMessage = if (result.getOrDefault(false)) {
                        if (isAr()) "تم إنشاء النسخة الاحتياطية للحسابات والتصنيفات." else "Account and mapping backup created."
                    } else null,
                    errorMessage = if (result.isFailure || !result.getOrDefault(false)) {
                        if (isAr()) "تعذّر إنشاء النسخة الاحتياطية أو لا توجد بيانات محفوظة." else "Backup failed or there is no saved dataset."
                    } else null
                )
            }
        }
    }

    fun restoreBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val decoded = withContext(Dispatchers.IO) {
                val json = MizanBackupManager.readFromUri(appContext(), uri)
                    ?: return@withContext BackupDecodeResult.Error("تعذّر قراءة ملف النسخة الاحتياطية.")
                MizanBackupManager.decode(json)
            }

            when (decoded) {
                is BackupDecodeResult.Error -> _uiState.update {
                    it.copy(isBusy = false, errorMessage = decoded.message)
                }
                is BackupDecodeResult.Success -> {
                    val stored = decoded.dataset
                    val restoredSummary = try {
                        AccountingEngine.analyze(stored.rows)
                    } catch (error: AccountingValidationException) {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                errorMessage = if (isAr()) {
                                    "رُفضت النسخة الاحتياطية لوجود بيانات محاسبية غير صالحة:\n${error.message}"
                                } else {
                                    "Backup rejected because it contains invalid accounting data:\n${error.message}"
                                }
                            )
                        }
                        return@launch
                    }
                    val saveResult = runCatching {
                        persistenceMutex.withLock {
                            withContext(Dispatchers.IO) { repository.restore(stored) }
                        }
                    }
                    if (saveResult.isSuccess) {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                rows = stored.rows,
                                summary = restoredSummary,
                                sourceLabel = stored.metadata.sourceLabel,
                                sourceAccountCount = stored.metadata.sourceAccountCount,
                                currentPeriodLabel = stored.metadata.currentPeriodLabel,
                                previousPeriodLabel = stored.metadata.previousPeriodLabel,
                                activeTab = MainTab.DASHBOARD,
                                statusMessage = if (isAr()) {
                                    "تمت استعادة ${stored.rows.size} حساباً وتصنيفاتها بنجاح."
                                } else {
                                    "Restored ${stored.rows.size} accounts and their mappings."
                                },
                                errorMessage = null
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isBusy = false,
                                errorMessage = if (isAr()) {
                                    "تعذّرت كتابة النسخة الاحتياطية إلى قاعدة البيانات."
                                } else {
                                    "Could not restore backup into the local database."
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    fun savePdfToDownloads() {
        val snapshot = _uiState.value
        val summary = snapshot.summary ?: return
        val settings = snapshot.settings
        val isApproved = isSnapshotApproved(snapshot)
        val mime = "application/pdf"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = PdfReportExporter.export(appContext(), summary, settings, isApproved)
                    file to ShareHelper.saveToDownloads(appContext(), file, mime)
                }
            }
            handleSaveResult(result, mime)
        }
    }

    fun savePptxToDownloads() {
        val snapshot = _uiState.value
        val summary = snapshot.summary ?: return
        val settings = snapshot.settings
        val isApproved = isSnapshotApproved(snapshot)
        val mime = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = PptxReportExporter.export(appContext(), summary, settings, isApproved)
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
        val snapshot = _uiState.value
        val summary = snapshot.summary ?: return
        val settings = snapshot.settings
        val isApproved = isSnapshotApproved(snapshot)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { PdfReportExporter.export(appContext(), summary, settings, isApproved) }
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
        val snapshot = _uiState.value
        val summary = snapshot.summary ?: return
        val settings = snapshot.settings
        val isApproved = isSnapshotApproved(snapshot)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { PdfReportExporter.export(appContext(), summary, settings, isApproved) }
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
        val snapshot = _uiState.value
        val summary = snapshot.summary ?: return
        val settings = snapshot.settings
        val isApproved = isSnapshotApproved(snapshot)
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { PptxReportExporter.export(appContext(), summary, settings, isApproved) }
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
