package com.example.data

import android.content.Context
import android.net.Uri
import com.example.model.AccountCategory
import com.example.model.AppLanguage
import com.example.model.NumeralSystem
import com.example.model.ReportSettings
import com.example.model.TrialBalanceRow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object MappingTemplateStore {

    private const val SETTINGS_FILE = "mizan_report_settings.json"
    private const val DEFAULT_TEMPLATE_FILE = "mizan_mapping_template.json"

    fun exportTemplateJson(rows: List<TrialBalanceRow>): String {
        val root = JSONObject()
        root.put("format", "mizan_mapping_template_v1")
        root.put("count", rows.size)
        val arr = JSONArray()
        for (row in rows) {
            val obj = JSONObject()
            obj.put("code", row.code)
            obj.put("name", row.name)
            obj.put("category", row.category.name)
            obj.put("isCashAccount", row.isCashAccount)
            arr.put(obj)
        }
        root.put("mappings", arr)
        return root.toString(2)
    }

    fun applyTemplateJson(jsonString: String, currentRows: List<TrialBalanceRow>): Pair<List<TrialBalanceRow>, Int> {
        val root = JSONObject(jsonString)
        val arr = root.optJSONArray("mappings") ?: JSONArray()
        val byCode = mutableMapOf<String, Pair<AccountCategory, Boolean>>()
        val byName = mutableMapOf<String, Pair<AccountCategory, Boolean>>()

        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val code = obj.optString("code").trim()
            val name = obj.optString("name").trim().lowercase()
            val catName = obj.optString("category")
            val cat = runCatching { AccountCategory.valueOf(catName) }.getOrNull() ?: continue
            val isCash = obj.optBoolean("isCashAccount", false)
            if (code.isNotEmpty()) byCode[code] = cat to isCash
            if (name.isNotEmpty()) byName[name] = cat to isCash
        }

        var matched = 0
        val updated = currentRows.map { row ->
            val match = byCode[row.code.trim()] ?: byName[row.name.trim().lowercase()]
            if (match != null) {
                matched++
                row.copy(
                    category = match.first,
                    isCashAccount = match.second,
                    isManuallyClassified = true
                )
            } else {
                row
            }
        }
        return updated to matched
    }

    fun saveDefaultTemplateLocally(context: Context, rows: List<TrialBalanceRow>) {
        runCatching {
            val file = File(context.filesDir, DEFAULT_TEMPLATE_FILE)
            file.writeText(exportTemplateJson(rows), Charsets.UTF_8)
        }
    }

    fun readJsonFromUri(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                it.readBytes().toString(Charsets.UTF_8)
            }
        }.getOrNull()
    }

    fun writeJsonToUri(context: Context, uri: Uri, json: String): Boolean {
        return runCatching {
            context.contentResolver.openOutputStream(uri)?.use {
                it.write(json.toByteArray(Charsets.UTF_8))
                it.flush()
            } != null
        }.getOrDefault(false)
    }

    fun saveSettings(context: Context, settings: ReportSettings) {
        runCatching {
            val obj = JSONObject()
            obj.put("companyName", settings.companyName)
            obj.put("reportTitle", settings.reportTitle)
            obj.put("reportDate", settings.reportDate)
            obj.put("currencyLabel", settings.currencyLabel)
            obj.put("brandColorHex", settings.brandColorHex)
            obj.put("language", settings.language.name)
            obj.put("numeralSystem", settings.numeralSystem.name)
            obj.put("logoUri", settings.logoUri ?: JSONObject.NULL)
            if (settings.isDarkMode != null) {
                obj.put("isDarkMode", settings.isDarkMode)
            }
            File(context.filesDir, SETTINGS_FILE).writeText(obj.toString(2), Charsets.UTF_8)
        }
    }

    fun loadSettings(context: Context): ReportSettings {
        return runCatching {
            val file = File(context.filesDir, SETTINGS_FILE)
            if (!file.exists()) return ReportSettings()
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            ReportSettings(
                companyName = obj.optString("companyName", "شركة النور للتجارة والتقنية"),
                reportTitle = obj.optString("reportTitle", "التقرير المالي التحليلي"),
                reportDate = obj.optString("reportDate", "2026-12-31"),
                currencyLabel = obj.optString("currencyLabel", "ر.س"),
                brandColorHex = obj.optLong("brandColorHex", 0xFF0F5132L),
                language = runCatching { AppLanguage.valueOf(obj.optString("language", "AR")) }.getOrDefault(AppLanguage.AR),
                numeralSystem = runCatching { NumeralSystem.valueOf(obj.optString("numeralSystem", "WESTERN")) }.getOrDefault(NumeralSystem.WESTERN),
                logoUri = if (obj.isNull("logoUri")) null else obj.optString("logoUri"),
                isDarkMode = if (obj.has("isDarkMode")) obj.optBoolean("isDarkMode") else null
            )
        }.getOrDefault(ReportSettings())
    }
}
