package com.example.data

import android.content.Context
import android.net.Uri
import com.example.model.AccountCategory
import com.example.model.TrialBalanceRow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

sealed class BackupDecodeResult {
    data class Success(val dataset: StoredMizanDataset) : BackupDecodeResult()
    data class Error(val message: String) : BackupDecodeResult()
}

object MizanBackupManager {
    private const val BACKUP_FORMAT = "mizan_trial_balance_backup"
    private const val BACKUP_VERSION = 1
    private const val MAX_BACKUP_BYTES = 15 * 1024 * 1024

    fun encode(dataset: StoredMizanDataset): String {
        val root = JSONObject()
            .put("format", BACKUP_FORMAT)
            .put("version", BACKUP_VERSION)
        val metadata = dataset.metadata
        root.put(
            "dataset",
            JSONObject()
                .put("sourceLabel", metadata.sourceLabel)
                .put("currentPeriodLabel", metadata.currentPeriodLabel)
                .put("previousPeriodLabel", metadata.previousPeriodLabel ?: JSONObject.NULL)
                .put("importedAtEpochMillis", metadata.importedAtEpochMillis)
                .put("sourceAccountCount", metadata.sourceAccountCount)
                .put("importedAccountCount", dataset.rows.size)
        )
        val rows = JSONArray()
        dataset.rows.forEach { row ->
            rows.put(
                JSONObject()
                    .put("id", row.id)
                    .put("code", row.code)
                    .put("name", row.name)
                    .put("debit", row.debit)
                    .put("credit", row.credit)
                    .put("prevDebit", row.prevDebit)
                    .put("prevCredit", row.prevCredit)
                    .put("hasPrevious", row.hasPrevious)
                    .put("category", row.category.name)
                    .put("isCashAccount", row.isCashAccount)
                    .put("isManuallyClassified", row.isManuallyClassified)
            )
        }
        root.put("rows", rows)
        return root.toString(2)
    }

    fun decode(json: String): BackupDecodeResult = try {
        val root = JSONObject(json)
        require(root.optString("format") == BACKUP_FORMAT) { "صيغة النسخة الاحتياطية غير معروفة." }
        require(root.optInt("version", -1) == BACKUP_VERSION) { "إصدار النسخة الاحتياطية غير مدعوم." }

        val meta = root.getJSONObject("dataset")
        val array = root.getJSONArray("rows")
        require(array.length() in 1..100_000) { "عدد الحسابات في النسخة الاحتياطية غير صالح." }

        val rows = ArrayList<TrialBalanceRow>(array.length())
        val ids = HashSet<String>()
        for (index in 0 until array.length()) {
            val obj = array.getJSONObject(index)
            val code = obj.optString("code").trim()
            val name = obj.optString("name").trim()
            require(code.isNotEmpty() && name.isNotEmpty()) {
                "الحساب رقم ${index + 1} يفتقد رمز الحساب أو اسمه."
            }
            val debit = finiteNumber(obj, "debit", index)
            val credit = finiteNumber(obj, "credit", index)
            val previousDebit = finiteNumber(obj, "prevDebit", index)
            val previousCredit = finiteNumber(obj, "prevCredit", index)
            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            require(ids.add(id)) { "معرّف حساب مكرر في النسخة الاحتياطية." }
            val category = runCatching {
                AccountCategory.valueOf(obj.optString("category", AccountCategory.UNMAPPED.name))
            }.getOrDefault(AccountCategory.UNMAPPED)

            rows += TrialBalanceRow(
                id = id,
                code = code,
                name = name,
                debit = debit,
                credit = credit,
                prevDebit = previousDebit,
                prevCredit = previousCredit,
                hasPrevious = obj.optBoolean("hasPrevious", false),
                category = category,
                isCashAccount = obj.optBoolean("isCashAccount", false),
                isManuallyClassified = obj.optBoolean("isManuallyClassified", false)
            )
        }

        val sourceCount = meta.optInt("sourceAccountCount", rows.size).coerceAtLeast(rows.size)
        val metadata = ImportDatasetEntity(
            id = 1,
            sourceLabel = meta.optString("sourceLabel", "Backup").ifBlank { "Backup" },
            currentPeriodLabel = meta.optString("currentPeriodLabel", "الفترة الحالية"),
            previousPeriodLabel = if (meta.isNull("previousPeriodLabel")) null
                else meta.optString("previousPeriodLabel").takeIf { it.isNotBlank() },
            importedAtEpochMillis = meta.optLong("importedAtEpochMillis", System.currentTimeMillis()),
            sourceAccountCount = sourceCount,
            importedAccountCount = rows.size
        )
        BackupDecodeResult.Success(StoredMizanDataset(metadata, rows))
    } catch (error: Exception) {
        BackupDecodeResult.Error(error.message ?: "تعذّر قراءة النسخة الاحتياطية.")
    }

    fun writeToUri(context: Context, uri: Uri, json: String): Boolean {
        return runCatching {
            val output = context.contentResolver.openOutputStream(uri)
                ?: return@runCatching false
            output.use {
                it.write(json.toByteArray(Charsets.UTF_8))
                it.flush()
            }
            true
        }.getOrDefault(false)
    }

    fun readFromUri(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_BACKUP_BYTES) { "حجم ملف النسخة الاحتياطية يتجاوز الحد المسموح." }
                output.write(buffer, 0, count)
            }
            output.toString(Charsets.UTF_8.name())
        }
    }.getOrNull()

    private fun finiteNumber(obj: JSONObject, key: String, rowIndex: Int): Double {
        val value = obj.optDouble(key, Double.NaN)
        require(value.isFinite()) { "قيمة $key غير صالحة في الحساب رقم ${rowIndex + 1}." }
        return value
    }
}
