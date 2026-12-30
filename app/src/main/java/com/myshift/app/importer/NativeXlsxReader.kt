package com.myshift.app.importer

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.time.LocalDate
import java.util.zip.ZipInputStream

data class XlsxSheetData(
    val name: String,
    val rows: List<List<String>>
)

/**
 * Pure-Android, zero-dependency .xlsx reader using built-in ZipInputStream + XmlPullParser.
 * Avoids StAX/Aalto/POI FactoryConfigurationError & NoClassDefFoundError crashes on Android,
 * and preserves exact column positions (A=0, B=1, ..., AA=26) even when cells are blank/merged.
 */
object NativeXlsxReader {

    private val excelEpoch: LocalDate = LocalDate.of(1899, 12, 30)

    fun readWorkbook(stream: InputStream): List<XlsxSheetData> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(stream).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val normalizedName = entry.name.replace('\\', '/').trimStart('/')
                    if (normalizedName == "xl/sharedStrings.xml" ||
                        normalizedName == "xl/workbook.xml" ||
                        normalizedName == "xl/_rels/workbook.xml.rels" ||
                        normalizedName == "xl/styles.xml" ||
                        (normalizedName.startsWith("xl/worksheets/") && normalizedName.endsWith(".xml"))
                    ) {
                        entries[normalizedName] = readBytesCapped(zip, maxBytes = 12 * 1024 * 1024)
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]
            ?.let { parseSharedStrings(it) }
            ?: emptyList()

        val dateStyleIndices = entries["xl/styles.xml"]
            ?.let { parseDateStyleIndices(it) }
            ?: emptySet()

        val rels = entries["xl/_rels/workbook.xml.rels"]
            ?.let { parseRelationships(it) }
            ?: emptyMap()

        val sheetMeta = entries["xl/workbook.xml"]
            ?.let { parseSheetNames(it, rels) }
            ?: entries.keys
                .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
                .sorted()
                .mapIndexed { idx, path -> "Sheet ${idx + 1}" to path }

        return sheetMeta.mapNotNull { (name, path) ->
            val xmlBytes = entries[path]
                ?: entries["xl/${path.trimStart('/')}"]
                ?: return@mapNotNull null
            val rows = parseWorksheet(xmlBytes, sharedStrings, dateStyleIndices)
            if (rows.isEmpty()) null else XlsxSheetData(name = name, rows = rows)
        }
    }

    private fun readBytesCapped(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalStateException("Spreadsheet XML exceeds safe size limit.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun newParser(bytes: ByteArray): XmlPullParser {
        return Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val parser = newParser(bytes)
        var inSi = false
        var inT = false
        var inRPh = false
        val current = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "si" -> {
                            inSi = true
                            current.clear()
                        }
                        "rPh" -> inRPh = true
                        "t" -> if (inSi && !inRPh) inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT && !inRPh) {
                        current.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localName(parser.name)) {
                        "t" -> inT = false
                        "rPh" -> inRPh = false
                        "si" -> {
                            result += current.toString().trim()
                            inSi = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseRelationships(bytes: ByteArray): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val parser = newParser(bytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localName(parser.name) == "Relationship") {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                    val normalized = target.replace('\\', '/').trimStart('/')
                    map[id] = if (normalized.startsWith("xl/")) normalized else "xl/$normalized"
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun parseSheetNames(bytes: ByteArray, rels: Map<String, String>): List<Pair<String, String>> {
        val sheets = mutableListOf<Pair<String, String>>()
        val parser = newParser(bytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localName(parser.name) == "sheet") {
                val name = parser.getAttributeValue(null, "name") ?: "Sheet ${sheets.size + 1}"
                val rid = parser.getAttributeValue(null, "r:id")
                    ?: (0 until parser.attributeCount).firstNotNullOfOrNull { idx ->
                        val attrName = parser.getAttributeName(idx)
                        if (attrName == "id" || attrName.endsWith(":id")) parser.getAttributeValue(idx) else null
                    }
                val target = rid?.let { rels[it] } ?: "xl/worksheets/sheet${sheets.size + 1}.xml"
                sheets += name to target
            }
            event = parser.next()
        }
        return sheets
    }

    /**
     * Finds cellXfs style indices that correspond to Excel date formats
     * (built-in IDs 14..22, 45..47, or custom numFmts containing y/m/d).
     */
    private fun parseDateStyleIndices(bytes: ByteArray): Set<Int> {
        val customDateFmtIds = mutableSetOf<Int>()
        val dateStyleIndices = mutableSetOf<Int>()
        val parser = newParser(bytes)
        var inCellXfs = false
        var xfIndex = 0

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "numFmt" -> {
                            val id = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull()
                            val code = parser.getAttributeValue(null, "formatCode").orEmpty().lowercase()
                            val looksLikeDate = (code.contains('d') && (code.contains('m') || code.contains('y'))) ||
                                (code.contains("mmm") || code.contains("yyyy"))
                            if (id != null && looksLikeDate) {
                                customDateFmtIds += id
                            }
                        }
                        "cellXfs" -> {
                            inCellXfs = true
                            xfIndex = 0
                        }
                        "xf" -> if (inCellXfs) {
                            val fmtId = parser.getAttributeValue(null, "numFmtId")?.toIntOrNull() ?: -1
                            if (fmtId in 14..22 || fmtId in 45..47 || fmtId in customDateFmtIds) {
                                dateStyleIndices += xfIndex
                            }
                            xfIndex++
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (localName(parser.name) == "cellXfs") inCellXfs = false
                }
            }
            event = parser.next()
        }
        return dateStyleIndices
    }

    private fun parseWorksheet(
        bytes: ByteArray,
        sharedStrings: List<String>,
        dateStyleIndices: Set<Int>
    ): List<List<String>> {
        val rowsMap = mutableListOf<Map<Int, String>>()
        var maxCol = 0

        val parser = newParser(bytes)
        var currentRow = mutableMapOf<Int, String>()
        var inRow = false
        var inCell = false
        var cellType = ""
        var cellStyle = -1
        var cellCol = 0
        var lastColInRow = -1
        var inValue = false
        var inInlineT = false
        val textBuf = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (localName(parser.name)) {
                        "row" -> {
                            inRow = true
                            currentRow = mutableMapOf()
                            lastColInRow = -1
                        }
                        "c" -> if (inRow) {
                            inCell = true
                            cellType = parser.getAttributeValue(null, "t").orEmpty()
                            cellStyle = parser.getAttributeValue(null, "s")?.toIntOrNull() ?: -1
                            val ref = parser.getAttributeValue(null, "r")
                            cellCol = if (!ref.isNullOrBlank()) {
                                colIndexFromRef(ref)
                            } else {
                                lastColInRow + 1
                            }
                            lastColInRow = cellCol
                            textBuf.clear()
                        }
                        "v" -> if (inCell) inValue = true
                        "t" -> if (inCell && cellType == "inlineStr") inInlineT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inValue || inInlineT) {
                        textBuf.append(parser.text.orEmpty())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (localName(parser.name)) {
                        "v" -> inValue = false
                        "t" -> inInlineT = false
                        "c" -> if (inCell) {
                            val raw = textBuf.toString().trim()
                            val value = decodeCellValue(raw, cellType, cellStyle, sharedStrings, dateStyleIndices)
                            if (value.isNotBlank()) {
                                currentRow[cellCol] = value
                                if (cellCol > maxCol) maxCol = cellCol
                            }
                            inCell = false
                        }
                        "row" -> if (inRow) {
                            if (currentRow.isNotEmpty()) {
                                rowsMap += currentRow
                            }
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        val boundedMaxCols = maxCol.coerceAtMost(80)
        return rowsMap.map { rowMap ->
            (0..boundedMaxCols).map { col -> rowMap[col].orEmpty() }
        }
    }

    private fun decodeCellValue(
        raw: String,
        cellType: String,
        cellStyle: Int,
        sharedStrings: List<String>,
        dateStyleIndices: Set<Int>
    ): String {
        if (raw.isBlank()) return ""
        return when (cellType) {
            "s" -> {
                val idx = raw.toIntOrNull()
                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else raw
            }
            "inlineStr", "str" -> raw
            "b" -> if (raw == "1") "TRUE" else "FALSE"
            else -> {
                val num = raw.toDoubleOrNull()
                if (num != null) {
                    val intVal = num.toLong()
                    // Convert Excel date serial numbers (years ~2015–2040) into ISO dates
                    val isDateSerial = num in 42000.0..55000.0 &&
                        (cellStyle in dateStyleIndices || (num == intVal.toDouble()))
                    if (isDateSerial && cellStyle in dateStyleIndices) {
                        return runCatching { excelEpoch.plusDays(intVal).toString() }.getOrDefault(raw)
                    }
                    // Strip trailing ".0" from integer numbers like "1.0" -> "1"
                    if (num == intVal.toDouble()) intVal.toString() else raw
                } else raw
            }
        }
    }

    private fun colIndexFromRef(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun localName(tag: String?): String {
        if (tag == null) return ""
        val idx = tag.indexOf(':')
        return if (idx >= 0) tag.substring(idx + 1) else tag
    }
}
