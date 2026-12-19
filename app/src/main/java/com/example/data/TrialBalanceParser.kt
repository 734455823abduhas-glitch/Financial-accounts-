package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import com.example.model.AccountCategory
import com.example.model.BalanceNature
import com.example.model.TrialBalanceRow
import com.example.localization.NumberFormatters
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

data class ParseIssue(
    val rowNumber: Int,
    val accountName: String,
    val columnName: String,
    val messageAr: String,
    val messageEn: String
) {
    fun toArabicText(): String = "الصف $rowNumber — الحساب: $accountName — العمود: $columnName — $messageAr"
    fun toEnglishText(): String = "Row $rowNumber — Account: $accountName — Column: $columnName — $messageEn"
}

sealed class ParseResult {
    data class Success(
        val rows: List<TrialBalanceRow>,
        val sourceLabel: String,
        val sourceAccountCount: Int = rows.size,
        val importedAccountCount: Int = rows.size
    ) : ParseResult()

    data class Error(
        val messageAr: String,
        val messageEn: String,
        val issues: List<ParseIssue> = emptyList()
    ) : ParseResult()
}

object TrialBalanceParser {
    private const val MAX_COMPRESSED_FILE_BYTES = 25 * 1024 * 1024
    private const val MAX_XLSX_UNCOMPRESSED_BYTES = 30 * 1024 * 1024
    private const val MAX_XLSX_ENTRY_BYTES = 8 * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 1_000
    private const val MAX_SHEETS = 50
    private const val MAX_WORKSHEET_ROWS = 100_000
    private const val MAX_WORKSHEET_COLUMNS = 512

    private data class SourceRow(val lineNumber: Int, val cells: List<String>)
    private data class SheetReference(val name: String, val relationshipId: String)

    fun parseFromUri(context: Context, uri: Uri): ParseResult {
        return try {
            val fileName = getDisplayName(context, uri) ?: "file"
            val bytes = context.contentResolver.openInputStream(uri)?.use {
                readBounded(it, MAX_COMPRESSED_FILE_BYTES)
            } ?: return ParseResult.Error(
                "تعذّر قراءة الملف المحدد.",
                "Unable to read the selected file."
            )

            if (bytes.isEmpty()) {
                return ParseResult.Error("الملف فارغ.", "The selected file is empty.")
            }

            val isZip = bytes.size >= 4 &&
                bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()
            val isOle2 = bytes.size >= 4 &&
                bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() &&
                bytes[2] == 0x11.toByte() && bytes[3] == 0xE0.toByte()

            when {
                isOle2 -> ParseResult.Error(
                    "ملفات Excel القديمة (.xls) غير مدعومة مباشرة. احفظها بصيغة .xlsx أو CSV ثم أعد الاستيراد.",
                    "Legacy binary .xls files are not supported. Save as .xlsx or CSV and import again."
                )
                isZip || fileName.endsWith(".xlsx", ignoreCase = true) -> {
                    val grid = parseXlsxToGrid(ByteArrayInputStream(bytes))
                    rowsFromGrid(grid, fileName)
                }
                else -> parseCsvOrText(bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF"), fileName)
            }
        } catch (error: Exception) {
            ParseResult.Error(
                "تعذّر استيراد الملف: ${error.localizedMessage ?: "صيغة غير مدعومة أو ملف تالف"}",
                "Unable to import file: ${error.localizedMessage ?: "Unsupported or damaged file"}"
            )
        }
    }

    fun parseCsvOrText(rawText: String, sourceLabel: String = "Pasted"): ParseResult {
        val cleaned = rawText.removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
        if (cleaned.isBlank()) {
            return ParseResult.Error(
                "لا توجد بيانات للتحليل. الصق ميزان المراجعة أو ارفع ملفاً.",
                "No data found. Paste a trial balance or upload a file."
            )
        }

        val delimiter = detectDelimiter(cleaned)
        val rows = cleaned.split("\n").mapIndexedNotNull { index, line ->
            if (line.isBlank()) null else SourceRow(index + 1, splitCsvLine(line, delimiter))
        }
        return rowsFromGrid(rows, sourceLabel)
    }

    private fun detectDelimiter(rawText: String): Char {
        val samples = rawText.lineSequence().filter { it.isNotBlank() }.take(5).toList()
        val tab = samples.sumOf { line -> line.count { it == '\t' } }
        val semicolon = samples.sumOf { line -> line.count { it == ';' } }
        val comma = samples.sumOf { line -> line.count { it == ',' } }
        return when {
            tab >= semicolon && tab >= comma && tab > 0 -> '\t'
            semicolon >= comma && semicolon > 0 -> ';'
            else -> ','
        }
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var index = 0
        while (index < line.length) {
            val character = line[index]
            when {
                character == '"' -> {
                    if (inQuotes && index + 1 < line.length && line[index + 1] == '"') {
                        current.append('"')
                        index++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                character == delimiter && !inQuotes -> {
                    result += current.toString().trim()
                    current.clear()
                }
                else -> current.append(character)
            }
            index++
        }
        result += current.toString().trim()
        return result
    }

    private fun parseXlsxToGrid(inputStream: InputStream): List<SourceRow> {
        val entries = linkedMapOf<String, ByteArray>()
        var totalUncompressed = 0
        var entryCount = 0

        ZipInputStream(inputStream).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_ZIP_ENTRIES) { "ملف Excel يحتوي على عدد مفرط من عناصر ZIP." }

                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8_192)
                var entryBytes = 0
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    entryBytes += count
                    totalUncompressed += count
                    require(entryBytes <= MAX_XLSX_ENTRY_BYTES) {
                        "أحد عناصر ملف Excel يتجاوز حد فك الضغط الآمن."
                    }
                    require(totalUncompressed <= MAX_XLSX_UNCOMPRESSED_BYTES) {
                        "حجم ملف Excel بعد فك الضغط يتجاوز الحد الآمن."
                    }
                    output.write(buffer, 0, count)
                }

                val name = entry.name.replace('\\', '/')
                val isRelevant = name == "xl/sharedStrings.xml" ||
                    name == "xl/workbook.xml" ||
                    name == "xl/_rels/workbook.xml.rels" ||
                    (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml"))
                if (isRelevant) entries[name] = output.toByteArray()
                zip.closeEntry()
            }
        }

        val sheetXmlEntries = entries.filterKeys {
            it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml")
        }
        require(sheetXmlEntries.isNotEmpty()) { "ملف XLSX لا يحتوي على أوراق عمل قابلة للقراءة." }
        require(sheetXmlEntries.size <= MAX_SHEETS) { "ملف XLSX يحتوي على عدد أوراق يتجاوز الحد المسموح." }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let(::parseSharedStrings).orEmpty()
        val relationships = entries["xl/_rels/workbook.xml.rels"]?.let(::parseWorkbookRelationships).orEmpty()
        val sheetReferences = entries["xl/workbook.xml"]?.let(::parseWorkbookSheets).orEmpty()

        val orderedPaths = if (sheetReferences.isNotEmpty()) {
            sheetReferences.mapNotNull { reference ->
                relationships[reference.relationshipId]?.let { target ->
                    reference to normalizeWorksheetPath(target)
                }
            }.filter { (_, path) -> path in sheetXmlEntries }
        } else {
            sheetXmlEntries.keys.sortedBy { sheetNumber(it) }.map { path ->
                SheetReference(path, path) to path
            }
        }

        val parsedSheets = orderedPaths.mapNotNull { (reference, path) ->
            val xml = sheetXmlEntries[path] ?: return@mapNotNull null
            val rows = parseWorksheetXml(xml, sharedStrings)
            if (rows.isEmpty()) null else Triple(reference, path, rows)
        }
        if (parsedSheets.isEmpty()) return emptyList()

        val workbookActiveTab = entries["xl/workbook.xml"]?.let(::parseActiveTab) ?: 0
        val activePath = orderedPaths.getOrNull(workbookActiveTab)?.second
        val activeSheet = parsedSheets.firstOrNull { it.second == activePath }
        val headerSheet = parsedSheets.firstOrNull { hasRecognizedHeader(it.third) }
        val selected = when {
            activeSheet != null && hasRecognizedHeader(activeSheet.third) -> activeSheet
            headerSheet != null -> headerSheet
            activeSheet != null -> activeSheet
            else -> parsedSheets.first()
        }
        return selected.third
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8_192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= maxBytes) { "حجم الملف يتجاوز الحد الآمن للاستيراد." }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun sheetNumber(path: String): Int =
        Regex("sheet(\\d+)\\.xml$").find(path)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE

    private fun normalizeWorksheetPath(target: String): String {
        val normalized = target.replace('\\', '/').removePrefix("/")
        return when {
            normalized.startsWith("xl/") -> normalized
            normalized.startsWith("../") -> "xl/" + normalized.removePrefix("../")
            else -> "xl/$normalized"
        }
    }

    private fun parseWorkbookRelationships(xmlBytes: ByteArray): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (!id.isNullOrBlank() && !target.isNullOrBlank()) result[id] = target
            }
            event = parser.next()
        }
        return result
    }

    private fun parseWorkbookSheets(xmlBytes: ByteArray): List<SheetReference> {
        val result = mutableListOf<SheetReference>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val name = parser.getAttributeValue(null, "name") ?: "Sheet"
                val relationshipId = parser.getAttributeValue(
                    "http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id"
                ) ?: parser.getAttributeValue(null, "r:id")
                if (!relationshipId.isNullOrBlank()) result += SheetReference(name, relationshipId)
            }
            event = parser.next()
        }
        return result.take(MAX_SHEETS)
    }

    private fun parseActiveTab(xmlBytes: ByteArray): Int {
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "workbookView") {
                return parser.getAttributeValue(null, "activeTab")?.toIntOrNull() ?: 0
            }
            event = parser.next()
        }
        return 0
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val strings = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var inString = false
        var inText = false
        val current = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> {
                        inString = true
                        current.clear()
                    }
                    "t" -> if (inString) inText = true
                }
                XmlPullParser.TEXT -> if (inString && inText) current.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "si" -> {
                        strings += current.toString()
                        inString = false
                    }
                }
            }
            event = parser.next()
        }
        return strings
    }

    private fun parseWorksheetXml(
        xmlBytes: ByteArray,
        sharedStrings: List<String>
    ): List<SourceRow> {
        val rows = mutableListOf<SourceRow>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var currentRow: MutableMap<Int, String>? = null
        var rowNumber = 0
        var cellColumn = 0
        var cellType = ""
        var inValue = false
        var inInlineText = false
        val cellText = StringBuilder()
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        rowNumber = parser.getAttributeValue(null, "r")?.toIntOrNull()
                            ?: (rows.size + 1)
                        require(rowNumber in 1..MAX_WORKSHEET_ROWS) {
                            "ورقة Excel تتجاوز الحد المسموح لعدد الصفوف."
                        }
                        currentRow = sortedMapOf()
                    }
                    "c" -> {
                        val reference = parser.getAttributeValue(null, "r") ?: ""
                        cellColumn = columnReferenceToIndex(reference)
                        require(cellColumn < MAX_WORKSHEET_COLUMNS) {
                            "ورقة Excel تتجاوز الحد المسموح لعدد الأعمدة."
                        }
                        cellType = parser.getAttributeValue(null, "t") ?: ""
                        cellText.clear()
                    }
                    "v" -> inValue = true
                    "t" -> if (cellType == "inlineStr") inInlineText = true
                }
                XmlPullParser.TEXT -> if (inValue || inInlineText) cellText.append(parser.text)
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                    "c" -> {
                        val raw = cellText.toString().trim()
                        val value = when (cellType) {
                            "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                            else -> raw
                        }
                        currentRow?.put(cellColumn, value)
                    }
                    "row" -> {
                        val cells = currentRow
                        if (cells != null && cells.values.any { it.isNotBlank() }) {
                            val maxColumn = cells.keys.maxOrNull() ?: 0
                            rows += SourceRow(rowNumber, List(maxColumn + 1) { cells[it].orEmpty() })
                        }
                        currentRow = null
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnReferenceToIndex(reference: String): Int {
        var result = 0
        for (character in reference) {
            when (character) {
                in 'A'..'Z' -> result = result * 26 + (character - 'A' + 1)
                in 'a'..'z' -> result = result * 26 + (character - 'a' + 1)
                else -> break
            }
        }
        return (result - 1).coerceAtLeast(0)
    }

    private fun hasRecognizedHeader(rows: List<SourceRow>): Boolean =
        rows.take(5).any { row ->
            val headers = row.cells.map(::normalizeHeader)
            headers.any(::isDebitHeader) && headers.any(::isCreditHeader) &&
                headers.any(::isNameHeader)
        }

    private fun rowsFromGrid(grid: List<SourceRow>, sourceLabel: String): ParseResult {
        val nonEmpty = grid.filter { row -> row.cells.any { it.isNotBlank() } }
        if (nonEmpty.isEmpty()) {
            return ParseResult.Error("لا توجد صفوف صالحة في الملف.", "No valid rows found in file.")
        }

        var headerIndex = -1
        var codeIndex = -1
        var nameIndex = -1
        var debitIndex = -1
        var creditIndex = -1
        var previousDebitIndex = -1
        var previousCreditIndex = -1
        var previousNetIndex = -1

        for (rowIndex in 0 until minOf(5, nonEmpty.size)) {
            val headers = nonEmpty[rowIndex].cells.map(::normalizeHeader)
            val debit = headers.indexOfFirst { isDebitHeader(it) && !isPreviousHeader(it) }
            val credit = headers.indexOfFirst { isCreditHeader(it) && !isPreviousHeader(it) }
            val name = headers.indexOfFirst(::isNameHeader)
            if (debit >= 0 || credit >= 0) {
                if (debit < 0 || credit < 0 || name < 0) {
                    return ParseResult.Error(
                        "تم العثور على صف عناوين، لكن أعمدة اسم الحساب والمدين والدائن غير مكتملة. راجع عناوين الملف.",
                        "A header row was found, but Account Name, Debit, and Credit columns are not all identifiable."
                    )
                }
                headerIndex = rowIndex
                debitIndex = debit
                creditIndex = credit
                nameIndex = name
                codeIndex = headers.indexOfFirst(::isCodeHeader)
                previousDebitIndex = headers.indexOfFirst { isDebitHeader(it) && isPreviousHeader(it) }
                previousCreditIndex = headers.indexOfFirst { isCreditHeader(it) && isPreviousHeader(it) }
                if (previousDebitIndex < 0 && previousCreditIndex < 0) {
                    previousNetIndex = headers.indexOfFirst {
                        (it.contains("previous") || it.contains("prior") || it.contains("سابق") ||
                            it.contains("مقارن")) && !isDebitHeader(it) && !isCreditHeader(it)
                    }
                }
                break
            }
        }

        if (headerIndex < 0) {
            val first = nonEmpty.first()
            val hasFourColumnShape = first.cells.size >= 4 &&
                first.cells.getOrNull(1).orEmpty().isNotBlank() &&
                hasNumericEvidence(first.cells.getOrNull(2), first.cells.getOrNull(3))
            val hasThreeColumnShape = first.cells.size == 3 &&
                first.cells[0].isNotBlank() &&
                hasNumericEvidence(first.cells.getOrNull(1), first.cells.getOrNull(2))

            when {
                hasFourColumnShape -> {
                    codeIndex = 0
                    nameIndex = 1
                    debitIndex = 2
                    creditIndex = 3
                    if (first.cells.size >= 6) {
                        previousDebitIndex = 4
                        previousCreditIndex = 5
                    }
                }
                hasThreeColumnShape -> {
                    nameIndex = 0
                    debitIndex = 1
                    creditIndex = 2
                }
                else -> return ParseResult.Error(
                    "تعذّر تحديد أعمدة الملف بأمان. أضف عناوين واضحة: اسم الحساب، مدين، دائن، ثم أعد الاستيراد.",
                    "Column mapping could not be established safely. Add clear Account Name, Debit, and Credit headers and import again."
                )
            }
        }

        val firstDataIndex = if (headerIndex >= 0) headerIndex + 1 else 0
        val parsed = mutableListOf<TrialBalanceRow>()
        val issues = mutableListOf<ParseIssue>()
        var sourceAccountCount = 0

        for (index in firstDataIndex until nonEmpty.size) {
            val sourceRow = nonEmpty[index]
            val columns = sourceRow.cells
            val code = if (codeIndex >= 0) columns.getOrNull(codeIndex)?.trim().orEmpty() else ""
            val name = columns.getOrNull(nameIndex)?.trim().orEmpty()
            val hasAnyValue = columns.any { it.isNotBlank() }
            if (!hasAnyValue) continue

            if (isTotalRow(name, code)) continue

            if (name.isBlank()) {
                if (columns.getOrNull(debitIndex).orEmpty().isNotBlank() ||
                    columns.getOrNull(creditIndex).orEmpty().isNotBlank()
                ) {
                    issues += ParseIssue(
                        sourceRow.lineNumber, code.ifBlank { "غير محدد" },
                        "اسم الحساب", "اسم الحساب مفقود.", "Account name is missing."
                    )
                }
                continue
            }

            sourceAccountCount++
            val debitRaw = columns.getOrNull(debitIndex)
            val creditRaw = columns.getOrNull(creditIndex)
            val debit = parseNumber(debitRaw)
            val credit = parseNumber(creditRaw)

            if (debit == null) issues += invalidNumberIssue(sourceRow.lineNumber, name, "مدين", debitRaw)
            if (credit == null) issues += invalidNumberIssue(sourceRow.lineNumber, name, "دائن", creditRaw)

            val category = autoMapCategory(code, name)
            val hasPreviousColumns = previousDebitIndex >= 0 ||
                previousCreditIndex >= 0 || previousNetIndex >= 0
            val previousDebitRaw = if (previousDebitIndex >= 0) columns.getOrNull(previousDebitIndex) else null
            val previousCreditRaw = if (previousCreditIndex >= 0) columns.getOrNull(previousCreditIndex) else null
            val previousDebitValue = if (previousDebitIndex >= 0) parseNumber(previousDebitRaw) else 0.0
            val previousCreditValue = if (previousCreditIndex >= 0) parseNumber(previousCreditRaw) else 0.0

            if (previousDebitIndex >= 0 && previousDebitValue == null) {
                issues += invalidNumberIssue(sourceRow.lineNumber, name, "مدين سابق", previousDebitRaw)
            }
            if (previousCreditIndex >= 0 && previousCreditValue == null) {
                issues += invalidNumberIssue(sourceRow.lineNumber, name, "دائن سابق", previousCreditRaw)
            }

            var resolvedPreviousDebit = previousDebitValue ?: 0.0
            var resolvedPreviousCredit = previousCreditValue ?: 0.0
            if (previousNetIndex >= 0 && previousDebitIndex < 0 && previousCreditIndex < 0) {
                val previousRaw = columns.getOrNull(previousNetIndex)
                val previousNet = parseNumber(previousRaw)
                if (previousNet == null) {
                    issues += invalidNumberIssue(sourceRow.lineNumber, name, "الرصيد السابق", previousRaw)
                } else if (category.normalNature == BalanceNature.DEBIT) {
                    resolvedPreviousDebit = previousNet.coerceAtLeast(0.0)
                    resolvedPreviousCredit = (-previousNet).coerceAtLeast(0.0)
                } else {
                    resolvedPreviousCredit = previousNet.coerceAtLeast(0.0)
                    resolvedPreviousDebit = (-previousNet).coerceAtLeast(0.0)
                }
            }

            if (debit != null && credit != null) {
                parsed += TrialBalanceRow(
                    id = UUID.randomUUID().toString(),
                    code = code.ifBlank { (parsed.size + 1).toString() },
                    name = name,
                    debit = debit,
                    credit = credit,
                    prevDebit = resolvedPreviousDebit,
                    prevCredit = resolvedPreviousCredit,
                    hasPrevious = hasPreviousColumns,
                    category = category,
                    isCashAccount = detectCashAccount(code, name, category)
                )
            }
        }

        if (issues.isNotEmpty()) {
            val details = issues.take(20)
            val moreCount = (issues.size - details.size).coerceAtLeast(0)
            val arabicDetails = details.joinToString("\n") { it.toArabicText() }
            val englishDetails = details.joinToString("\n") { it.toEnglishText() }
            val arabicTail = if (moreCount > 0) "\nوأخطاء أخرى: $moreCount" else ""
            val englishTail = if (moreCount > 0) "\nAdditional errors: $moreCount" else ""
            return ParseResult.Error(
                "تم رفض الاستيراد لوجود ${issues.size} خطأ في البيانات.\n$arabicDetails$arabicTail",
                "Import rejected because ${issues.size} data error(s) were found.\n$englishDetails$englishTail",
                issues
            )
        }

        if (parsed.isEmpty()) {
            return ParseResult.Error(
                "لم يتم العثور على صفوف حسابات صالحة.",
                "No valid account rows were extracted."
            )
        }

        if (parsed.size != sourceAccountCount) {
            return ParseResult.Error(
                "فشل التحقق من مطابقة عدد الحسابات. المصدر: $sourceAccountCount، المستورد: ${parsed.size}.",
                "Account count reconciliation failed. Source: $sourceAccountCount, imported: ${parsed.size}."
            )
        }

        return ParseResult.Success(
            rows = parsed,
            sourceLabel = sourceLabel,
            sourceAccountCount = sourceAccountCount,
            importedAccountCount = parsed.size
        )
    }

    private fun invalidNumberIssue(
        rowNumber: Int,
        accountName: String,
        columnName: String,
        raw: String?
    ) = ParseIssue(
        rowNumber = rowNumber,
        accountName = accountName,
        columnName = columnName,
        messageAr = "القيمة غير رقمية أو تحتوي على تنسيق غير مدعوم: ${raw.orEmpty()}",
        messageEn = "The value is not numeric or uses an unsupported format: ${raw.orEmpty()}"
    )

    private fun hasNumericEvidence(first: String?, second: String?): Boolean {
        fun isNumericOrBlank(raw: String?): Boolean =
            raw.isNullOrBlank() || (raw.any { it.isDigit() } && parseNumber(raw) != null)

        return isNumericOrBlank(first) && isNumericOrBlank(second) &&
            (first?.any { it.isDigit() } == true || second?.any { it.isDigit() } == true)
    }

    private fun normalizeHeader(value: String): String =
        value.lowercase().replace(Regex("\\s+"), " ").trim()

    private fun isDebitHeader(value: String): Boolean =
        value == "debit" || value.contains("debit") || value.contains("مدين")

    private fun isCreditHeader(value: String): Boolean =
        value == "credit" || value.contains("credit") || value.contains("دائن")

    private fun isPreviousHeader(value: String): Boolean =
        value.contains("سابق") || value.contains("previous") || value.contains("prior") ||
            value.contains("prev") || value.contains("مقارن")

    private fun isNameHeader(value: String): Boolean =
        value.contains("اسم") || value.contains("بيان") ||
            value == "account" || value == "name" ||
            value.contains("account name") || value.contains("account title") ||
            value.contains("account description")

    private fun isCodeHeader(value: String): Boolean =
        value.contains("رمز") || value.contains("رقم") || value.contains("كود") ||
            value.contains("code") || value == "id" || value == "no"

    private fun isTotalRow(name: String, code: String): Boolean {
        val normalized = normalizeArabic(name)
        return normalized in setOf("الاجمالي", "الاجمالى", "المجموع", "اجمالي", "total", "totals", "grand total") ||
            (normalized.startsWith("اجمالي ") && code.isBlank())
    }

    fun parseNumber(raw: String?): Double? {
        if (raw.isNullOrBlank()) return 0.0
        var value = NumberFormatters.normalizeDigits(raw).trim()
        val parenthesizedNegative = value.startsWith("(") && value.endsWith(")")
        if (parenthesizedNegative) value = value.substring(1, value.length - 1)

        value = value
            .replace("الريال اليمني", "", ignoreCase = true)
            .replace("ريال يمني", "", ignoreCase = true)
            .replace("ريال سعودي", "", ignoreCase = true)
            .replace("ر.ي.", "", ignoreCase = true)
            .replace("ر.ي", "", ignoreCase = true)
            .replace("ر.س.", "", ignoreCase = true)
            .replace("ر.س", "", ignoreCase = true)
            .replace("ريال", "", ignoreCase = true)
            .replace(Regex("(?i)\\b(YER|YR|SAR|USD|AED|EGP)\\b"), "")
            .replace("$", "")
            .replace("€", "")
            .replace("£", "")
            .replace("\u00A0", "")
            .replace(" ", "")
            .trim()

        if (value.isEmpty() || value == "-") return 0.0
        if (!Regex("[+-]?(?:\\d+|\\d{1,3}(?:,\\d{3})+)(?:\\.\\d+)?").matches(value)) {
            return null
        }
        val normalized = value.replace(",", "")
        val parsed = normalized.toDoubleOrNull() ?: return null
        if (!parsed.isFinite()) return null
        return if (parenthesizedNegative) -kotlin.math.abs(parsed) else parsed
    }

    fun autoMapCategory(code: String, name: String): AccountCategory {
        val normalizedName = normalizeArabic(name).lowercase()
        val normalizedCode = code.trim()

        // Specific liability and expense exceptions must precede generic words such as "bank" and "income".
        return when {
            containsAny(
                normalizedName,
                "bank overdraft", "overdraft", "short-term loan", "short term loan",
                "short term borrowing", "loan payable", "bank loan payable",
                "سحب على المكشوف", "قرض قصير الاجل", "قروض قصيرة الاجل",
                "تسهيلات بنكية قصيرة", "تمويل قصير الاجل"
            ) -> AccountCategory.CURRENT_LIABILITIES

            containsAny(
                normalizedName, "income tax payable", "tax payable", "ضريبة دخل مستحقة",
                "ضريبة الدخل المستحقة", "ضريبة مستحقة"
            ) -> AccountCategory.CURRENT_LIABILITIES

            containsAny(
                normalizedName, "income tax expense", "income tax", "tax expense",
                "مصروف ضريبة الدخل", "ضريبة الدخل", "ضريبة ارباح", "مصروف الزكاة",
                "فوائد", "interest expense", "finance cost", "bank charge", "bank fee",
                "zakat", "other expense", "مصروفات اخرى", "خسائر بيع"
            ) -> AccountCategory.OTHER_EXPENSES

            containsAny(
                normalizedName, "long-term loan", "long term loan", "long-term borrowing",
                "mortgage payable", "bond payable", "end of service", "lease liability",
                "قرض طويل الاجل", "قروض طويلة الاجل", "نهاية الخدمة",
                "مكافاة نهاية الخدمة", "سندات", "تمويل طويل الاجل"
            ) -> AccountCategory.NON_CURRENT_LIABILITIES

            containsAny(normalizedName, "loan", "borrowing", "قرض", "قروض", "تمويل") ->
                AccountCategory.UNMAPPED

            containsAny(
                normalizedName, "accounts payable", "trade payable", "supplier",
                "payable", "accrued", "vat payable", "overdue tax",
                "مورد", "ذمم دائنة", "مستحقة", "اوراق دفع", "قروض قصيرة",
                "التزامات متداولة", "ضريبة القيمة المضافة المستحقة"
            ) -> AccountCategory.CURRENT_LIABILITIES

            containsAny(
                normalizedName, "capital", "retained earning", "reserve", "equity",
                "shareholder", "owner", "راس المال", "ارباح مبقاة", "احتياطي",
                "جاري الشركاء", "حقوق الملكية"
            ) -> AccountCategory.EQUITY

            containsAny(
                normalizedName, "cost of sales", "cost of goods", "cogs",
                "direct cost", "purchases", "freight", "تكلفة المبيعات",
                "تكلفة البضاعة", "تكاليف مباشرة", "مشتريات", "شحن"
            ) -> AccountCategory.COST_OF_SALES

            containsAny(
                normalizedName, "revenue", "sales", "turnover", "service income",
                "ايراد", "مبيعات", "مقابل خدمات"
            ) && !containsAny(normalizedName, "discount", "خصم") -> AccountCategory.REVENUE

            containsAny(
                normalizedName, "building", "land", "equipment", "machinery",
                "vehicle", "furniture", "fixed asset", "ppe", "intangible",
                "software", "accumulated depreciation", "accumulated amortization",
                "اراضي", "مباني", "الات", "معدات", "سيارات", "اثاث",
                "اصول ثابتة", "مجمع اهلاك", "مجمع استهلاك", "برمجيات", "غير ملموس"
            ) -> AccountCategory.NON_CURRENT_ASSETS

            containsAny(
                normalizedName, "cash", "bank", "petty cash", "receivable",
                "inventory", "stock", "prepaid", "deposit", "treasury",
                "نقدية", "صندوق", "بنك", "خزينة", "ودائع", "عملاء",
                "ذمم مدينة", "مخزون", "مدفوعة مقدما", "ارصدة مدينة"
            ) -> AccountCategory.CURRENT_ASSETS

            containsAny(
                normalizedName, "salary", "wage", "rent", "marketing", "advert",
                "utilities", "maintenance", "depreciation expense", "admin",
                "operating expense", "رواتب", "اجور", "ايجار", "تسويق",
                "اعلان", "كهرباء", "مياه", "مرافق", "اتصالات", "صيانة",
                "مصروف", "اهلاك"
            ) -> AccountCategory.OPERATING_EXPENSES

            normalizedCode.startsWith("11") -> AccountCategory.CURRENT_ASSETS
            normalizedCode.startsWith("12") -> AccountCategory.NON_CURRENT_ASSETS
            normalizedCode.startsWith("21") -> AccountCategory.CURRENT_LIABILITIES
            normalizedCode.startsWith("22") -> AccountCategory.NON_CURRENT_LIABILITIES
            normalizedCode.startsWith("3") -> AccountCategory.EQUITY
            normalizedCode.startsWith("4") -> AccountCategory.REVENUE
            normalizedCode.startsWith("5") -> AccountCategory.COST_OF_SALES
            normalizedCode.startsWith("6") -> AccountCategory.OPERATING_EXPENSES
            normalizedCode.startsWith("7") -> AccountCategory.OTHER_EXPENSES
            else -> AccountCategory.UNMAPPED
        }
    }

    fun detectCashAccount(code: String, name: String, category: AccountCategory): Boolean {
        if (category != AccountCategory.CURRENT_ASSETS) return false
        val normalizedName = normalizeArabic(name).lowercase()

        val explicitlyCash = containsAny(
            normalizedName,
            "petty cash", "cash on hand", "cash at bank", "cash equivalent",
            "cash equivalents", "bank account", "current bank account",
            "checking account", "savings account", "current account",
            "نقدية", "نقد بالصندوق", "الصندوق", "صندوق", "خزينة",
            "حساب بنكي", "حساب مصرفي", "حساب جاري", "الحساب الجاري",
            "رصيد البنك", "رصيد المصرف", "نقدية بالبنك", "نقدية لدى البنك"
        ) || Regex("""\\bcash\\b""").containsMatchIn(normalizedName)

        if (explicitlyCash) return true

        // Do not classify a generic deposit as cash. Require a demand-deposit or
        // short-original-maturity/cash-equivalent qualifier.
        return containsAny(
            normalizedName,
            "demand deposit", "deposits at call", "deposit at call",
            "cash equivalent deposit", "cash-equivalent deposit",
            "original maturity up to three months",
            "original maturity of three months or less",
            "تحت الطلب", "قابلة للسحب الفوري", "وديعة تحت الطلب",
            "ودائع تحت الطلب", "معادلة للنقدية", "معادل للنقدية",
            "استحقاق اصلي لا يتجاوز ثلاثة اشهر",
            "استحقاق اصلي ثلاثة اشهر او اقل",
            "مدة اصلية لا تتجاوز ثلاثة اشهر"
        )
    }

    private fun normalizeArabic(value: String): String {
        val result = StringBuilder(value.length)
        for (character in value.lowercase()) {
            when (character) {
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit
                'أ', 'إ', 'آ', 'ٱ' -> result.append('ا')
                'ى' -> result.append('ي')
                'ة' -> result.append('ه')
                else -> result.append(character)
            }
        }
        return result.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean =
        keywords.any { text.contains(normalizeArabic(it), ignoreCase = true) }

    private fun getDisplayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }
}
