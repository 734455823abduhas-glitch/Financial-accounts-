package com.example.data

import android.content.Context
import com.example.model.AccountCategory
import com.example.model.TrialBalanceRow

data class StoredMizanDataset(
    val metadata: ImportDatasetEntity,
    val rows: List<TrialBalanceRow>
)

class MizanRepository(context: Context) {
    private val dao = MizanDatabase.getInstance(context).mizanDao()

    suspend fun load(): StoredMizanDataset? {
        val metadata = dao.getDataset() ?: return null
        val rows = dao.getRows().map { it.toDomain() }
        if (rows.isEmpty()) return null
        return StoredMizanDataset(metadata, rows)
    }

    suspend fun save(
        rows: List<TrialBalanceRow>,
        sourceLabel: String,
        sourceAccountCount: Int = rows.size,
        currentPeriodLabel: String = "الفترة الحالية",
        previousPeriodLabel: String? = if (rows.any { it.hasPrevious }) "الفترة السابقة" else null,
        importedAtEpochMillis: Long = System.currentTimeMillis()
    ) {
        val metadata = ImportDatasetEntity(
            id = 1,
            sourceLabel = sourceLabel,
            currentPeriodLabel = currentPeriodLabel,
            previousPeriodLabel = previousPeriodLabel,
            importedAtEpochMillis = importedAtEpochMillis,
            sourceAccountCount = sourceAccountCount,
            importedAccountCount = rows.size
        )
        val entities = rows.mapIndexed { index, row ->
            TrialBalanceRowEntity(
                rowId = row.id,
                datasetId = 1,
                accountCode = row.code,
                accountName = row.name,
                debit = row.debit,
                credit = row.credit,
                previousDebit = row.prevDebit,
                previousCredit = row.prevCredit,
                hasPrevious = row.hasPrevious,
                categoryName = row.category.name,
                isCashAccount = row.isCashAccount,
                isManuallyClassified = row.isManuallyClassified,
                sortOrder = index
            )
        }
        dao.replaceDataset(metadata, entities)
    }

    suspend fun restore(dataset: StoredMizanDataset) {
        save(
            rows = dataset.rows,
            sourceLabel = dataset.metadata.sourceLabel,
            sourceAccountCount = dataset.metadata.sourceAccountCount,
            currentPeriodLabel = dataset.metadata.currentPeriodLabel,
            previousPeriodLabel = dataset.metadata.previousPeriodLabel,
            importedAtEpochMillis = dataset.metadata.importedAtEpochMillis
        )
    }

    suspend fun clear() {
        dao.clearDataset()
    }

    private fun TrialBalanceRowEntity.toDomain(): TrialBalanceRow =
        TrialBalanceRow(
            id = rowId,
            code = accountCode,
            name = accountName,
            debit = debit,
            credit = credit,
            prevDebit = previousDebit,
            prevCredit = previousCredit,
            hasPrevious = hasPrevious,
            category = runCatching { AccountCategory.valueOf(categoryName) }
                .getOrDefault(AccountCategory.UNMAPPED),
            isCashAccount = isCashAccount,
            isManuallyClassified = isManuallyClassified
        )
}
