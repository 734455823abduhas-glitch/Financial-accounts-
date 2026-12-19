package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import com.example.localization.NumberFormatters
import com.example.model.AccountCategory
import com.example.model.TrialBalanceRow
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

sealed class ParseResult {
    data class Success(val rows: List<TrialBalanceRow>, val sourceLabel: String) : ParseResult()
    data class Error(val messageAr: String, val messageEn: String) : ParseResult()
}

object TrialBalanceParser {

    fun parseFromUri(context: Context, uri: Uri): ParseResult {
        return try {
            val fileName = getDisplayName(context, uri) ?: "file"
            val lower = fileName.lowercase()
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return ParseResult.Error(
                    "تعذّر قراءة الملف المحدد.",
                    "Unable to read the selected file."
                )

            if (bytes.isEmpty()) {
                return ParseResult.Error("الملف فارغ.", "The selected file is empty.")
            }

            // Detect ZIP/OOXML magic header (PK\x03\x04) for .xlsx
            val isZip = bytes.size >= 4 &&
                bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()

            // Detect legacy OLE2 binary Excel (.xls) magic header (D0 CF 11 E0)
            val isOle2 = bytes.size >= 4 &&
                bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() &&
                bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte()

            when {
                isZip || lower.endsWith(".xlsx") -> {
                    val grid = parseXlsxToGrid(ByteArrayInputStream(bytes))
                    rowsFromGrid(grid, fileName)
                }
                isOle2 -> ParseResult.Error(
                    "ملفات Excel القديمة (.xls ثنائية) تحتاج تحويلها إلى .xlsx أو CSV من تطبيق Excel أو Google Sheets ثم رفعها.",
                    "Legacy binary .xls files should be saved as .xlsx or CSV from Excel or Google Sheets before uploading."
                )
                else -> {
                    val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
                    parseCsvOrText(text, fileName)
                }
            }
        } catch (e: Exception) {
            ParseResult.Error(
                "حدث خطأ أثناء قراءة الملف: ${e.localizedMessage ?: "صيغة غير مدعومة"}",
                "Failed to parse file: ${e.localizedMessage ?: "Unsupported format"}"
            )
        }
    }

    fun parseCsvOrText(rawText: String, sourceLabel: String = "Pasted"): ParseResult {
        val cleaned = rawText.removePrefix("\uFEFF").trim()
        if (cleaned.isBlank()) {
            return ParseResult.Error(
                "لا توجد بيانات للتحليل. الصق بيانات ميزان المراجعة أو ارفع ملفاً.",
                "No data found. Paste your trial balance or upload a file."
            )
        }

        val lines = cleaned
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .split("\n")
            .map { it.trimEnd() }
            .filter { it.isNotBlank() }

        if (lines.isEmpty()) {
            return ParseResult.Error("البيانات فارغة.", "No rows found.")
        }

        // Detect delimiter across the first few lines
        val sampleLines = lines.take(5)
        val tabScore = sampleLines.sumOf { line -> line.count { it == '\t' } }
        val semiScore = sampleLines.sumOf { line -> line.count { it == ';' } }
        val commaScore = sampleLines.sumOf { line -> line.count { it == ',' } }
        val delimiter = when {
            tabScore >= semiScore && tabScore >= commaScore && tabScore > 0 -> '\t'
            semiScore >= commaScore && semiScore > 0 -> ';'
            else -> ','
        }

        val grid = lines.map { splitCsvLine(it, delimiter) }
        return rowsFromGrid(grid, sourceLabel)
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    result.add(current.toString().trim())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString().trim())
        return result
    }

    private fun parseXlsxToGrid(inputStream: InputStream): List<List<String>> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/')
                if (name == "xl/sharedStrings.xml" || name.startsWith("xl/worksheets/sheet")) {
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    var len: Int
                    while (zis.read(buffer).also { len = it } != -1) {
                        out.write(buffer, 0, len)
                    }
                    entries[name] = out.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val sheetKey = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()
            .firstOrNull() ?: return emptyList()

        return entries[sheetKey]?.let { parseWorksheetXml(it, sharedStrings) } ?: emptyList()
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var event = parser.eventType
        var insideSi = false
        var insideT = false
        val current = StringBuilder()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> {
                            insideSi = true
                            current.clear()
                        }
                        "t" -> if (insideSi) insideT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideSi && insideT) current.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> insideT = false
                        "si" -> {
                            list.add(current.toString())
                            insideSi = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetXml(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var event = parser.eventType
        var currentRow: MutableMap<Int, String>? = null
        var cellCol = 0
        var cellType = ""
        var insideV = false
        var insideT = false
        val cellText = StringBuilder()

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = sortedMapOf()
                        "c" -> {
                            val ref = parser.getAttributeValue(null, "r") ?: ""
                            cellCol = colRefToIndex(ref)
                            cellType = parser.getAttributeValue(null, "t") ?: ""
                            cellText.clear()
                        }
                        "v" -> insideV = true
                        "t" -> if (cellType == "inlineStr") insideT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (insideV || insideT) cellText.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> insideV = false
                        "t" -> insideT = false
                        "c" -> {
                            val raw = cellText.toString().trim()
                            val value = when (cellType) {
                                "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                                else -> raw
                            }
                            currentRow?.put(cellCol, value.trim())
                        }
                        "row" -> {
                            val map = currentRow
                            if (map != null && map.values.any { it.isNotBlank() }) {
                                val maxCol = map.keys.maxOrNull() ?: 0
                                val rowList = MutableList(maxCol + 1) { idx -> map[idx] ?: "" }
                                rows.add(rowList)
                            }
                            currentRow = null
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun colRefToIndex(ref: String): Int {
        var result = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                result = result * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                result = result * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (result - 1).coerceAtLeast(0)
    }

    private fun rowsFromGrid(grid: List<List<String>>, sourceLabel: String): ParseResult {
        val nonEmpty = grid.filter { row -> row.any { it.isNotBlank() } }
        if (nonEmpty.isEmpty()) {
            return ParseResult.Error("لا توجد صفوف صالحة في الملف.", "No valid rows found in file.")
        }

        // Detect header row among first 3 rows
        var headerIndex = -1
        var codeIdx = -1
        var nameIdx = -1
        var debitIdx = -1
        var creditIdx = -1
        var prevDebitIdx = -1
        var prevCreditIdx = -1
        var prevNetIdx = -1

        for (r in 0 until minOf(3, nonEmpty.size)) {
            val row = nonEmpty[r]
            val lower = row.map { it.lowercase().trim() }
            val dIdx = lower.indexOfFirst { (it.contains("مدين") || it.contains("debit")) && !it.contains("سابق") && !it.contains("prev") && !it.contains("prior") }
            val cIdx = lower.indexOfFirst { (it.contains("دائن") || it.contains("credit")) && !it.contains("سابق") && !it.contains("prev") && !it.contains("prior") }
            if (dIdx >= 0 && cIdx >= 0) {
                headerIndex = r
                debitIdx = dIdx
                creditIdx = cIdx
                codeIdx = lower.indexOfFirst { it.contains("رمز") || it.contains("رقم") || it.contains("كود") || it.contains("code") || it.contains("id") || it == "no" }
                nameIdx = lower.indexOfFirst { it.contains("اسم") || it.contains("حساب") || it.contains("بيان") || it.contains("account") || it.contains("name") || it.contains("title") }
                prevDebitIdx = lower.indexOfFirst { (it.contains("مدين") || it.contains("debit")) && (it.contains("سابق") || it.contains("prev") || it.contains("prior")) }
                prevCreditIdx = lower.indexOfFirst { (it.contains("دائن") || it.contains("credit")) && (it.contains("سابق") || it.contains("prev") || it.contains("prior")) }
                if (prevDebitIdx < 0 && prevCreditIdx < 0) {
                    prevNetIdx = lower.indexOfFirst { it.contains("سابق") || it.contains("prev") || it.contains("prior") || it.contains("مقارن") }
                }
                break
            }
        }

        // Positional fallback if no header row matched
        if (headerIndex < 0) {
            val firstColCount = nonEmpty.first().size
            if (firstColCount >= 4) {
                codeIdx = 0
                nameIdx = 1
                debitIdx = 2
                creditIdx = 3
                if (firstColCount >= 6) {
                    prevDebitIdx = 4
                    prevCreditIdx = 5
                }
            } else if (firstColCount == 3) {
                nameIdx = 0
                debitIdx = 1
                creditIdx = 2
            } else {
                return ParseResult.Error(
                    "تعذّر التعرف على الأعمدة. تأكد من وجود أعمدة: اسم الحساب، مدين، دائن.",
                    "Could not detect columns. Ensure Account Name, Debit, and Credit columns are present."
                )
            }
        }

        val startRow = if (headerIndex >= 0) headerIndex + 1 else 0
        val parsed = mutableListOf<TrialBalanceRow>()

        for (r in startRow until nonEmpty.size) {
            val cols = nonEmpty[r]
            val code = if (codeIdx >= 0) cols.getOrNull(codeIdx)?.trim().orEmpty() else ""
            val name = if (nameIdx >= 0) cols.getOrNull(nameIdx)?.trim().orEmpty() else ""
            val resolvedName = if (name.isBlank()) code else name
            if (resolvedName.isBlank()) continue

            // Skip grand total rows
            val checkName = resolvedName.lowercase()
            if (checkName == "الإجمالي" || checkName == "الاجمالي" || checkName == "المجموع" ||
                checkName == "total" || checkName == "totals" || checkName == "grand total" ||
                checkName.startsWith("إجمالي ") && code.isBlank()
            ) continue

            val debit = parseNumber(cols.getOrNull(debitIdx))
            val credit = parseNumber(cols.getOrNull(creditIdx))
            val hasPrevCols = prevDebitIdx >= 0 || prevCreditIdx >= 0 || prevNetIdx >= 0
            val prevDebit = if (prevDebitIdx >= 0) parseNumber(cols.getOrNull(prevDebitIdx)) else 0.0
            val prevCredit = if (prevCreditIdx >= 0) parseNumber(cols.getOrNull(prevCreditIdx)) else 0.0

            val category = autoMapCategory(code, resolvedName)
            val isCash = detectCashAccount(code, resolvedName, category)

            val resolvedPrevDebit: Double
            val resolvedPrevCredit: Double
            if (prevNetIdx >= 0 && prevDebitIdx < 0 && prevCreditIdx < 0) {
                val net = parseNumber(cols.getOrNull(prevNetIdx))
                if (category.normalNature == com.example.model.BalanceNature.DEBIT) {
                    resolvedPrevDebit = if (net >= 0) net else 0.0
                    resolvedPrevCredit = if (net < 0) -net else 0.0
                } else {
                    resolvedPrevCredit = if (net >= 0) net else 0.0
                    resolvedPrevDebit = if (net < 0) -net else 0.0
                }
            } else {
                resolvedPrevDebit = prevDebit
                resolvedPrevCredit = prevCredit
            }

            parsed.add(
                TrialBalanceRow(
                    id = UUID.randomUUID().toString(),
                    code = code.ifBlank { (parsed.size + 1).toString() },
                    name = resolvedName,
                    debit = debit,
                    credit = credit,
                    prevDebit = resolvedPrevDebit,
                    prevCredit = resolvedPrevCredit,
                    hasPrevious = hasPrevCols,
                    category = category,
                    isCashAccount = isCash
                )
            )
        }

        if (parsed.isEmpty()) {
            return ParseResult.Error(
                "لم يتم العثور على صفوف حسابات صالحة.",
                "No valid account rows were extracted."
            )
        }

        return ParseResult.Success(parsed, sourceLabel)
    }

    fun parseNumber(raw: String?): Double {
        if (raw.isNullOrBlank()) return 0.0
        var s = NumberFormatters.normalizeDigits(raw).trim()
        val isParenNeg = s.startsWith("(") && s.endsWith(")")
        if (isParenNeg) s = s.substring(1, s.length - 1)
        s = s.replace(",", "")
            .replace(" ", "")
            .replace("ر.س", "")
            .replace("SAR", "", ignoreCase = true)
            .replace("USD", "", ignoreCase = true)
            .replace("AED", "", ignoreCase = true)
            .replace("EGP", "", ignoreCase = true)
            .replace("$", "")
            .replace("€", "")
            .replace("£", "")
            .trim()
        if (s.isEmpty() || s == "-") return 0.0
        val value = s.toDoubleOrNull() ?: 0.0
        return if (isParenNeg) -kotlin.math.abs(value) else value
    }

    fun autoMapCategory(code: String, name: String): AccountCategory {
        val n = name.lowercase().trim()
        val c = code.trim()

        // High-confidence Arabic & English keywords first
        return when {
            containsAny(n, "نقدية", "صندوق", "بنك", "خزينة", "ودائع", "عملاء", "ذمم مدينة", "مخزون", "مدفوعة مقدما", "مدفوعة مقدماً", "أرصدة مدينة", "cash", "bank", "petty", "receivable", "inventory", "stock", "prepaid", "deposit", "short-term") ->
                AccountCategory.CURRENT_ASSETS

            containsAny(n, "مباني", "أراضي", "اراضي", "آلات", "الات", "معدات", "سيارات", "أثاث", "اثاث", "مجمع إهلاك", "مجمع اهلاك", "برمجيات", "غير ملموس", "أصول ثابتة", "اصول ثابتة", "land", "building", "equipment", "machinery", "vehicle", "furniture", "depreciation", "intangible", "software", "property", "fixed asset", "ppe") ->
                AccountCategory.NON_CURRENT_ASSETS

            containsAny(n, "مورد", "ذمم دائنة", "مستحقة", "ضريبة", "قيمة مضافة", "أوراق دفع", "قروض قصيرة", "أرصدة دائنة", "payable", "accrued", "vat", "tax payable", "short-term loan", "overdraft", "deferred revenue") ->
                AccountCategory.CURRENT_LIABILITIES

            containsAny(n, "قرض", "قروض طويلة", "نهاية الخدمة", "مكافأة نهاية", "سندات", "تمويل طويل", "long-term", "mortgage", "end of service", "bond", "non-current liab", "lease liab") ->
                AccountCategory.NON_CURRENT_LIABILITIES

            containsAny(n, "رأس المال", "راس المال", "أرباح مبقاة", "ارباح مبقاة", "احتياطي", "جاري الشركاء", "حقوق الملكية", "capital", "retained earning", "reserve", "equity", "shareholder", "owner") ->
                AccountCategory.EQUITY

            containsAny(n, "إيراد", "ايراد", "مبيعات", "مقابل خدمات", "revenue", "sales", "turnover", "service income", "income") && !containsAny(n, "تكلفة", "cost", "خصم", "discount") ->
                AccountCategory.REVENUE

            containsAny(n, "تكلفة المبيعات", "تكلفة البضاعة", "تكاليف مباشرة", "مشتريات", "شحن", "cogs", "cost of sales", "cost of goods", "direct cost", "purchases", "freight") ->
                AccountCategory.COST_OF_SALES

            containsAny(n, "فوائد", "تمويل", "زكاة", "ضريبة دخل", "خسائر بيع", "مصروفات أخرى", "مصروفات اخرى", "interest", "finance cost", "zakat", "income tax", "other expense", "bank charge") ->
                AccountCategory.OTHER_EXPENSES

            containsAny(n, "رواتب", "أجور", "اجور", "إيجار", "ايجار", "تسويق", "إعلان", "اعلان", "كهرباء", "مياه", "مرافق", "اتصالات", "صيانة", "إهلاك", "اهلاك", "مصروف", "salary", "wage", "rent", "marketing", "advert", "utilities", "maintenance", "depreciation exp", "admin", "operating") ->
                AccountCategory.OPERATING_EXPENSES

            // Standard chart-of-accounts prefix fallback
            c.startsWith("11") -> AccountCategory.CURRENT_ASSETS
            c.startsWith("12") -> AccountCategory.NON_CURRENT_ASSETS
            c.startsWith("21") -> AccountCategory.CURRENT_LIABILITIES
            c.startsWith("22") -> AccountCategory.NON_CURRENT_LIABILITIES
            c.startsWith("3") -> AccountCategory.EQUITY
            c.startsWith("4") -> AccountCategory.REVENUE
            c.startsWith("5") -> AccountCategory.COST_OF_SALES
            c.startsWith("6") -> AccountCategory.OPERATING_EXPENSES
            c.startsWith("7") -> AccountCategory.OTHER_EXPENSES
            else -> AccountCategory.UNMAPPED
        }
    }

    fun detectCashAccount(code: String, name: String, category: AccountCategory): Boolean {
        if (category != AccountCategory.CURRENT_ASSETS) return false
        val n = name.lowercase()
        return containsAny(n, "نقدية", "صندوق", "بنك", "خزينة", "ودائع", "cash", "bank", "petty", "deposit", "treasury")
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean =
        keywords.any { text.contains(it) }

    private fun getDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
