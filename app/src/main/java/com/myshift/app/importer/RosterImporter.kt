package com.myshift.app.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.myshift.app.data.local.ShiftTemplateEntity
import com.myshift.app.util.DateTimeUtils
import com.myshift.app.util.ShiftCatalog
import com.myshift.app.util.ShiftCategory
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class RosterImporter(private val context: Context) {

    // Applied ONLY to the isolated employee-name label (NEVER to side-by-side legend columns!)
    private val ignoredEmployeeLabelKeywords = listOf(
        "total", "grand total", "sub total", "subtotal", "no. of users", "no of users",
        "number of users", "headcount", "head count", "count", "summary", "employee name",
        "emp name", "emp id", "s.no", "sl no", "sr no", "sr.no", "working days",
        "present", "absent", "remarks", "labels", "legend", "shift code", "date", "day"
    )

    // Applied ONLY to vertical/line-by-line rows
    private val ignoredVerticalKeywords = listOf(
        "total", "grand total", "no. of users", "no of users", "employee name",
        "shift code", "labels", "legend", "summary", "remarks", "working days"
    )

    private val ignoredCellWords = setOf(
        "-", "--", "na", "n/a", "nil", "none", "", ".", "day", "date",
        "mon", "tue", "wed", "thu", "thur", "thurs", "fri", "sat", "sun",
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
        "total", "count", "remarks", "working days"
    )

    private val employeeNameHeaderKeywords = listOf(
        "employee name", "emp name", "emp. name", "associate name", "staff name",
        "resource name", "member name", "user name", "username", "name"
    )

    fun getFileName(uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "roster"
    }

    suspend fun importFromUri(
        uri: Uri,
        targetMonth: YearMonth,
        lockToMonth: Boolean,
        templates: List<ShiftTemplateEntity>,
        preferredEmployeeName: String = ""
    ): RosterParseResult = withContext(Dispatchers.IO) {
        val fileName = getFileName(uri)
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
        val lowerName = fileName.lowercase(Locale.ROOT)

        try {
            // Sniff real file magic bytes so even WhatsApp/renamed files without extensions work automatically!
            val headerBytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(12)
                val n = stream.read(buf)
                if (n > 0) buf.copyOf(n) else ByteArray(0)
            } ?: return@withContext errorResult("error", fileName, targetMonth, lockToMonth, "Could not open file.")

            val isZipXlsx = headerBytes.size >= 4 &&
                headerBytes[0] == 0x50.toByte() && headerBytes[1] == 0x4B.toByte() &&
                headerBytes[2] == 0x03.toByte() && headerBytes[3] == 0x04.toByte()
            val isPdf = headerBytes.size >= 4 &&
                headerBytes[0] == '%'.code.toByte() && headerBytes[1] == 'P'.code.toByte() &&
                headerBytes[2] == 'D'.code.toByte() && headerBytes[3] == 'F'.code.toByte()
            val isPng = headerBytes.size >= 4 &&
                headerBytes[0] == 0x89.toByte() && headerBytes[1] == 0x50.toByte() &&
                headerBytes[2] == 0x4E.toByte() && headerBytes[3] == 0x47.toByte()
            val isJpeg = headerBytes.size >= 3 &&
                headerBytes[0] == 0xFF.toByte() && headerBytes[1] == 0xD8.toByte() &&
                headerBytes[2] == 0xFF.toByte()
            val isWebp = headerBytes.size >= 12 &&
                String(headerBytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(headerBytes, 8, 4, Charsets.US_ASCII) == "WEBP"
            val isOleXls = headerBytes.size >= 4 &&
                headerBytes[0] == 0xD0.toByte() && headerBytes[1] == 0xCF.toByte() &&
                headerBytes[2] == 0x11.toByte() && headerBytes[3] == 0xE0.toByte()

            when {
                isZipXlsx || lowerName.endsWith(".xlsx") || mime.contains("spreadsheetml") -> {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        parseExcel(stream, fileName, targetMonth, lockToMonth, templates, preferredEmployeeName)
                    } ?: errorResult("excel", fileName, targetMonth, lockToMonth, "Could not open Excel file.")
                }

                isOleXls || lowerName.endsWith(".xls") -> {
                    errorResult(
                        "excel",
                        fileName,
                        targetMonth,
                        lockToMonth,
                        "Old binary .xls format detected. Open it in Excel and Save As .xlsx (or share as PDF/screenshot)."
                    )
                }

                isPdf || lowerName.endsWith(".pdf") || mime.contains("pdf") -> {
                    // Try text PDF first; if it's a scanned/image PDF, automatically fall back to offline OCR!
                    val textResult = context.contentResolver.openInputStream(uri)?.use { stream ->
                        parsePdfText(stream, fileName, targetMonth, lockToMonth, templates, preferredEmployeeName)
                    }
                    if (textResult != null && textResult.rows.isNotEmpty()) {
                        textResult
                    } else {
                        parseScannedPdfWithOcr(uri, fileName, targetMonth, lockToMonth, templates, preferredEmployeeName)
                    }
                }

                isPng || isJpeg || isWebp || lowerName.endsWith(".png") || lowerName.endsWith(".jpg") ||
                    lowerName.endsWith(".jpeg") || lowerName.endsWith(".webp") || mime.startsWith("image/") -> {
                    parseImageOcr(uri, fileName, targetMonth, lockToMonth, templates, preferredEmployeeName)
                }

                else -> {
                    // Treat any other file as CSV/TSV/plain text roster
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val text = stream.bufferedReader().use { it.readText() }.removePrefix("\uFEFF")
                        val lines = text.lines().filter { it.isNotBlank() }
                        val grid = lines.map { line -> splitCsvLine(line) }
                        parseGridAndText(
                            sourceType = "text",
                            fileName = fileName,
                            grid = grid,
                            plainLines = lines,
                            targetMonth = targetMonth,
                            lockToMonth = lockToMonth,
                            templates = templates,
                            preferredEmployeeName = preferredEmployeeName
                        )
                    } ?: errorResult("text", fileName, targetMonth, lockToMonth, "Could not open file.")
                }
            }
        } catch (t: Throwable) {
            errorResult(
                sourceType = "error",
                fileName = fileName,
                targetMonth = targetMonth,
                lockToMonth = lockToMonth,
                message = "Could not read $fileName: ${t.message ?: t::class.java.simpleName}"
            )
        }
    }

    fun parsePastedText(
        rawText: String,
        targetMonth: YearMonth,
        lockToMonth: Boolean,
        templates: List<ShiftTemplateEntity>,
        preferredEmployeeName: String = ""
    ): RosterParseResult {
        val cleanedText = rawText.removePrefix("\uFEFF")
        val lines = cleanedText.lines().map { it.trim() }.filter { it.isNotBlank() }
        val grid = lines.map { line ->
            when {
                line.contains('\t') -> line.split('\t').map { it.trim() }
                line.contains(',') -> splitCsvLine(line)
                line.contains('|') -> line.split('|').map { it.trim() }
                else -> line.split("\\s+".toRegex()).filter { it.isNotBlank() }
            }
        }
        return parseGridAndText(
            sourceType = "text",
            fileName = "Pasted Roster",
            grid = grid,
            plainLines = lines,
            targetMonth = targetMonth,
            lockToMonth = lockToMonth,
            templates = templates,
            preferredEmployeeName = preferredEmployeeName
        )
    }

    fun buildRowsFromEmployeeCandidate(
        candidate: EmployeeRowCandidate,
        targetMonth: YearMonth,
        templates: List<ShiftTemplateEntity>,
        legendOverrides: Map<String, Pair<String, Pair<String?, String?>>> = emptyMap()
    ): List<ParsedShiftRow> {
        val rows = candidate.rowEntries.mapNotNull { (day, rawCode) ->
            if (day !in 1..targetMonth.lengthOfMonth()) return@mapNotNull null
            val trimmed = rawCode.trim()
            if (trimmed.lowercase(Locale.ROOT) in ignoredCellWords) return@mapNotNull null
            val date = targetMonth.atDay(day)
            buildParsedShiftRow(
                date = date,
                rawShift = trimmed,
                rawLine = "Day $day: $trimmed",
                templates = templates,
                legendOverrides = legendOverrides,
                allowLineFallback = false
            )
        }.sortedBy { it.date }
        return markDuplicates(rows)
    }

    fun createSampleRoster(month: YearMonth, templates: List<ShiftTemplateEntity>): RosterParseResult {
        val pattern = listOf(
            "M", "M", "M", "A", "A", "W/O", "G/S",
            "G/S", "N", "N", "N", "W/O", "C/O", "M",
            "M", "A", "A", "A", "W/O", "G/S", "H",
            "N", "N", "W/O", "S/L", "M", "M", "A",
            "A", "W/O", "G/S"
        )
        val rows = (1..month.lengthOfMonth()).map { day ->
            val code = pattern[(day - 1) % pattern.size]
            val date = month.atDay(day)
            buildParsedShiftRow(
                date = date,
                rawShift = code,
                rawLine = "${date.format(DateTimeUtils.isoDateFormatter)}  $code",
                templates = templates,
                allowLineFallback = false
            )
        }
        return RosterParseResult(
            sourceType = "sample",
            fileName = "Sample ${month.format(DateTimeUtils.monthYearFormatter)} Roster",
            targetMonth = month,
            lockedToMonth = true,
            rows = markDuplicates(rows),
            rawPreviewLines = listOf("Sample roster generated for ${month.format(DateTimeUtils.monthYearFormatter)}.")
        )
    }

    private fun parseExcel(
        stream: InputStream,
        fileName: String,
        targetMonth: YearMonth,
        lockToMonth: Boolean,
        templates: List<ShiftTemplateEntity>,
        preferredEmployeeName: String
    ): RosterParseResult {
        val sheets = NativeXlsxReader.readWorkbook(stream)
        if (sheets.isEmpty()) {
            return errorResult("excel", fileName, targetMonth, lockToMonth, "No readable sheets found in $fileName.")
        }

        val sheetOptions = sheets.map { sheet ->
            val plainLines = sheet.rows.map { r ->
                r.filter { it.isNotBlank() }.joinToString(" | ")
            }
            val effectiveFallback = if (lockToMonth) {
                targetMonth
            } else {
                detectMonthYear(sheet.name, plainLines) ?: targetMonth
            }
            val parsed = parseGridAndText(
                sourceType = "excel",
                fileName = "$fileName (${sheet.name})",
                grid = sheet.rows,
                plainLines = plainLines,
                targetMonth = effectiveFallback,
                lockToMonth = lockToMonth,
                templates = templates,
                preferredEmployeeName = preferredEmployeeName
            )
            SheetParseOption(
                sheetName = sheet.name,
                targetMonth = if (lockToMonth) targetMonth else parsed.targetMonth,
                rows = parsed.rows,
                employeeCandidates = parsed.employeeCandidates,
                rawPreviewLines = parsed.rawPreviewLines
            )
        }

        val bestIdx = if (lockToMonth) {
            val monthShort = targetMonth.month.name.take(3).lowercase(Locale.ROOT)
            val monthFull = targetMonth.month.name.lowercase(Locale.ROOT)
            val matchingNameIdx = sheetOptions.indexOfFirst { opt ->
                val lower = opt.sheetName.lowercase(Locale.ROOT)
                opt.score > 0 && (lower.contains(monthFull) || Regex("""\b$monthShort\b""").containsMatchIn(lower))
            }
            if (matchingNameIdx >= 0) matchingNameIdx
            else sheetOptions.indices.maxByOrNull { sheetOptions[it].score } ?: 0
        } else {
            sheetOptions.indices.maxByOrNull { sheetOptions[it].score } ?: 0
        }

        val best = sheetOptions[bestIdx]
        val matchIdx = findPreferredEmployeeIndex(best.employeeCandidates, preferredEmployeeName)
        val personalMatched = preferredEmployeeName.isBlank() || matchIdx != null
        val finalRows = when {
            best.employeeCandidates.isNotEmpty() && matchIdx != null -> {
                buildRowsFromEmployeeCandidate(best.employeeCandidates[matchIdx], best.targetMonth, templates)
            }
            best.employeeCandidates.isNotEmpty() && preferredEmployeeName.isNotBlank() -> {
                // Safety: NEVER silently load a coworker's shifts when user's name wasn't found!
                emptyList()
            }
            else -> best.rows
        }

        return RosterParseResult(
            sourceType = "excel",
            fileName = fileName,
            targetMonth = best.targetMonth,
            lockedToMonth = lockToMonth,
            rows = finalRows,
            employeeCandidates = best.employeeCandidates,
            selectedEmployeeIndex = matchIdx,
            personalMatchFound = personalMatched,
            sheetOptions = sheetOptions,
            selectedSheetIndex = bestIdx,
            rawPreviewLines = best.rawPreviewLines,
            errorMessage = when {
                !personalMatched -> "Could not find \"$preferredEmployeeName\" in $fileName. Tap 'Switch person' below to pick your row."
                finalRows.isEmpty() -> "No valid shift schedule detected in $fileName. Check the extracted preview lines below."
                else -> null
            }
        )
    }

    private fun parsePdfText(
        stream: InputStream,
        fileName: String,
        targetMonth: YearMonth,
        lockToMonth: Boolean,
        templates: List<ShiftTemplateEntity>,
        preferredEmployeeName: String
    ): RosterParseResult {
        val text = PDDocument.load(stream).use { doc ->
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            stripper.getText(doc)
        }.removePrefix("\uFEFF")
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) {
            return errorResult("pdf", fileName, targetMonth, lockToMonth, "No text layer in PDF.")
        }
        val grid = lines.map { line ->
            when {
                line.contains('|') -> line.split('|').map { it.trim() }
                line.contains('\t') -> line.split('\t').map { it.trim() }
                else -> line.split("\\s{2,}|\\s+".toRegex()).map { it.trim() }
            }
        }
        return parseGridAndText(
            sourceType = "pdf",
            fileName = fileName,
            grid = grid,
            plainLines = lines,
            targetMonth = targetMonth,
            lockToMonth = lockToMonth,
            templates = templates,
            preferredEmployeeName = preferredEmployeeName
        )
    }

    /**
     * Automatic fallback for scanned / image-only PDFs using Android's built-in PdfRenderer
     * + bundled offline ML Kit OCR (up to first 3 pages).
     */
    private suspend fun parseScannedPdfWithOcr(
        uri: Uri,
        fileName: String,
        targetMonth: YearMonth,
        lockToMonth: Boolean,
        templates: List<ShiftTemplateEntity>,
        preferredEmployeeName: String
    ): RosterParseResult {
        val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
            ?: return errorResult("pdf", fileName, targetMonth, lockToMonth, "Could not open PDF for OCR.")

        val allPlainLines = mutableListOf<String>()
        val allGrid = mutableListOf<List<String>>()
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        try {
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val pageCount = renderer.pageCount.coerceAtMost(3)
                    for (pageIdx in 0 until pageCount) {
                        renderer.openPage(pageIdx).use { page ->
                            val scale = 2.0f.coerceAtMost(2000f / maxOf(page.width, page.height).toFloat())
                            val bmpW = (page.width * scale).toInt().coerceAtLeast(1)
                            val bmpH = (page.height * scale).toInt().coerceAtLeast(1)
                            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            try {
                                val image = InputImage.fromBitmap(bmp, 0)
                                val recognized = suspendCancellableCoroutine<com.google.mlkit.vision.text.Text> { cont ->
                                    recognizer.process(image)
                                        .addOnSuccessListener { result -> cont.resume(result) }
                                        .addOnFailureListener { err -> cont.resumeWithException(err) }
                                }
                                val (grid, plainLines) = extractRowsFromOcr(recognized)
                                allGrid += grid
                                allPlainLines += plainLines
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                    }
                }
            }
        } finally {
            recognizer.close()
        }

        if (allPlainLines.isEmpty()) {
            return errorResult("pdf", fileName, targetMonth, lockToMonth, "No readable text found in PDF.")
        }

        return parseGridAndText(
            sourceType = "pdf_ocr",
            fileName = fileName,
            grid = allGrid,
            plainLines = allPlainLines,
            targetMonth = targetMonth,
            lockToMonth = lockToMonth,
            templates = templates,
            preferredEmployeeName = preferredEmployeeName
        )
    }

    private fun extractRowsFromOcr(
        recognized: com.google.mlkit.vision.text.Text
    ): Pair<List<List<String>>, List<String>> {
        val allLines = recognized.textBlocks
            .flatMap { it.lines }
            .sortedBy { it.boundingBox?.top ?: 0 }

        val groupedRows = mutableListOf<MutableList<com.google.mlkit.vision.text.Text.Line>>()
        val rowThresholdPx = 18
        for (line in allLines) {
            val top = line.boundingBox?.top ?: 0
            val existingRow = groupedRows.lastOrNull()
            val refTop = existingRow?.firstOrNull()?.boundingBox?.top ?: -1000
            if (existingRow != null && kotlin.math.abs(top - refTop) <= rowThresholdPx) {
                existingRow += line
            } else {
                groupedRows += mutableListOf(line)
            }
        }

        val grid = groupedRows.map { row ->
            row.sortedBy { it.boundingBox?.left ?: 0 }
                .flatMap { it.text.trim().split("\\s+".toRegex()) }
                .filter { it.isNotBlank() }
        }
        val plainLines = groupedRows.map { row ->
            row.sortedBy { it.boundingBox?.left ?: 0 }
                .joinToString("  ") { it.text.trim() }
        }
        return grid to plainLines
    }

    private suspend fun parseImageOcr(
        uri: Uri,
        fileName: String,
        targetMonth: YearMonth,
        lockToMonth: Boolean,
        templates: List<ShiftTemplateEntity>,
        preferredEmployeeName: String
    ): RosterParseResult {
        val bitmap = decodeScaledBitmap(uri, maxDimension = 2000)
            ?: return errorResult("image", fileName, targetMonth, lockToMonth, "Could not decode image.")

        val image = InputImage.fromBitmap(bitmap, 0)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

        val recognized = try {
            suspendCancellableCoroutine<com.google.mlkit.vision.text.Text> { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result -> cont.resume(result) }
                    .addOnFailureListener { err -> cont.resumeWithException(err) }
            }
        } finally {
            recognizer.close()
            if (!bitmap.isRecycled) bitmap.recycle()
        }

        val allLines = recognized.textBlocks
            .flatMap { it.lines }
            .sortedBy { it.boundingBox?.top ?: 0 }

        val groupedRows = mutableListOf<MutableList<com.google.mlkit.vision.text.Text.Line>>()
        val rowThresholdPx = 18
        for (line in allLines) {
            val top = line.boundingBox?.top ?: 0
            val existingRow = groupedRows.lastOrNull()
            val refTop = existingRow?.firstOrNull()?.boundingBox?.top ?: -1000
            if (existingRow != null && kotlin.math.abs(top - refTop) <= rowThresholdPx) {
                existingRow += line
            } else {
                groupedRows += mutableListOf(line)
            }
        }

        val grid = groupedRows.map { row ->
            row.sortedBy { it.boundingBox?.left ?: 0 }
                .flatMap { it.text.trim().split("\\s+".toRegex()) }
                .filter { it.isNotBlank() }
        }
        val plainLines = groupedRows.map { row ->
            row.sortedBy { it.boundingBox?.left ?: 0 }
                .joinToString("  ") { it.text.trim() }
        }

        return parseGridAndText(
            sourceType = "image",
            fileName = fileName,
            grid = grid,
            plainLines = plainLines,
            targetMonth = targetMonth,
            lockToMonth = lockToMonth,
            templates = templates,
            preferredEmployeeName = preferredEmployeeName
        )
    }

    private fun decodeScaledBitmap(uri: Uri, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDimension || bounds.outHeight / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
    }

    private fun parseGridAndText(
        sourceType: String,
        fileName: String,
        grid: List<List<String>>,
        plainLines: List<String>,
        targetMonth: YearMonth,
        lockToMonth: Boolean,
        templates: List<ShiftTemplateEntity>,
        preferredEmployeeName: String
    ): RosterParseResult {
        val resolvedMonth = if (lockToMonth) {
            targetMonth
        } else {
            detectMonthYear(fileName, plainLines) ?: targetMonth
        }

        // Strategy 1: Strict Matrix / Horizontal Roster Table (handles side-by-side LABELS legend!)
        val matrixResult = tryParseMatrixRoster(grid, resolvedMonth, lockToMonth)
        if (matrixResult != null && matrixResult.candidates.isNotEmpty()) {
            val finalMonth = if (lockToMonth) targetMonth else (matrixResult.detectedMonth ?: resolvedMonth)
            val matchIdx = findPreferredEmployeeIndex(matrixResult.candidates, preferredEmployeeName)
            val personalMatched = preferredEmployeeName.isBlank() || matchIdx != null
            val defaultRows = if (matchIdx != null) {
                buildRowsFromEmployeeCandidate(
                    candidate = matrixResult.candidates[matchIdx],
                    targetMonth = finalMonth,
                    templates = templates,
                    legendOverrides = matrixResult.legendOverrides
                )
            } else {
                emptyList()
            }
            return RosterParseResult(
                sourceType = sourceType,
                fileName = fileName,
                targetMonth = finalMonth,
                lockedToMonth = lockToMonth,
                rows = defaultRows,
                employeeCandidates = matrixResult.candidates,
                selectedEmployeeIndex = matchIdx,
                personalMatchFound = personalMatched,
                rawPreviewLines = plainLines.take(20),
                errorMessage = if (!personalMatched) {
                    "Could not find \"$preferredEmployeeName\" in $fileName. Tap 'Switch person' below to pick your row."
                } else null
            )
        }

        // Strategy 2: Vertical / Line-by-line roster (Date | Shift)
        val verticalRows = tryParseVerticalRows(grid, plainLines, resolvedMonth, lockToMonth, templates)
        return RosterParseResult(
            sourceType = sourceType,
            fileName = fileName,
            targetMonth = resolvedMonth,
            lockedToMonth = lockToMonth,
            rows = markDuplicates(verticalRows.sortedBy { it.date }),
            rawPreviewLines = plainLines.take(20)
        )
    }

    private data class MatrixParseOutput(
        val detectedMonth: YearMonth?,
        val candidates: List<EmployeeRowCandidate>,
        val legendOverrides: Map<String, Pair<String, Pair<String?, String?>>>
    )

    /**
     * Handles real-world company sheets including side-by-side LABELS legends like:
     *   LABELS           | | S.No | Employee Name | Tue | Wed | ... | Thu | Working days
     *   M | Morning | 6-2| |      |               | 15  | 16  | ... | 31  |
     *   A | Aftern  | 2-10 | 1    | Shivakumara   | G/S | M   | ... | G/S | 13
     *   ...
     *   | | | | | No. of users | 7 | 8 | ... | 6
     *
     * Key fixes:
     * 1. Detects the exact Employee Name column from the header rows (e.g. "Employee Name")
     *    OR stops at the first blank gap column to the left of the days so side-by-side legends
     *    NEVER pollute employee names or cause employees to be dropped!
     * 2. Reads any embedded legend timings (e.g. "6am - 2pm") cleanly.
     * 3. Requires >= 50% recognized shift codes in the day columns so summary/footer rows
     *    like "No. of users | 7 | 8 | ..." are always excluded!
     */
    private fun tryParseMatrixRoster(
        grid: List<List<String>>,
        targetMonth: YearMonth,
        lockToMonth: Boolean
    ): MatrixParseOutput? {
        var bestHeaderIdx = -1
        var bestHeaderScore = 0
        var bestDayColMap: LinkedHashMap<Int, Int> = linkedMapOf()
        var bestMonthFromDates: YearMonth? = null

        grid.forEachIndexed { rowIdx, row ->
            val dayColMap = linkedMapOf<Int, Int>()
            val seenDays = mutableSetOf<Int>()
            val detectedMonths = mutableListOf<YearMonth>()
            var sequentialPairs = 0
            var prevDay = -1

            row.forEachIndexed { colIdx, cell ->
                val trimmed = cell.trim()
                if (trimmed.isBlank()) return@forEachIndexed
                val lower = trimmed.lowercase(Locale.ROOT)
                if (dayColMap.size >= 5 && (
                        lower.contains("total") || lower.contains("count") ||
                            lower.contains("remark") || lower.contains("working day")
                        )
                ) {
                    return@forEachIndexed
                }

                val fullDate = extractDateFromText(trimmed, targetMonth)
                val day = fullDate?.dayOfMonth ?: parseHeaderDayNumber(trimmed)
                if (day != null && day in 1..31 && day !in seenDays) {
                    dayColMap[colIdx] = day
                    seenDays += day
                    if (fullDate != null) detectedMonths += YearMonth.from(fullDate)
                    if (prevDay != -1 && day == prevDay + 1) sequentialPairs++
                    prevDay = day
                }
            }

            // Supports both full-month (1..31) and partial-month (e.g. 15..31) sequential schedules!
            val isGoodHeader = dayColMap.size >= 5 && (sequentialPairs >= 4 || detectedMonths.size >= 5)
            val score = dayColMap.size * 2 + sequentialPairs * 4 + detectedMonths.size * 3
            if (isGoodHeader && score > bestHeaderScore) {
                bestHeaderScore = score
                bestHeaderIdx = rowIdx
                bestDayColMap = dayColMap
                bestMonthFromDates = if (lockToMonth) null else {
                    detectedMonths.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                }
            }
        }

        if (bestHeaderIdx < 0 || bestDayColMap.size < 5) return null

        val minDayCol = bestDayColMap.keys.minOrNull() ?: 0

        // Step A: Find exact Employee Name column index from header row or row right above it!
        val explicitNameCol = findEmployeeNameColumn(grid, bestHeaderIdx, minDayCol)

        // Step B: Find left boundary of the roster table (stop at blank gap column separating side-by-side LEGEND!)
        val tableStartCol = if (explicitNameCol != null) {
            explicitNameCol
        } else {
            detectRosterTableStartCol(grid, bestHeaderIdx, minDayCol)
        }

        // Step C: Extract optional embedded legend definitions from columns strictly to the left of tableStartCol
        val legendOverrides = extractSideLegend(grid, (tableStartCol - 1).coerceAtLeast(0))

        // Step D: Parse every employee row accurately
        val candidates = mutableListOf<EmployeeRowCandidate>()
        for (r in (bestHeaderIdx + 1) until grid.size) {
            val row = grid[r]

            // Extract ONLY the isolated employee name (NEVER legend columns!)
            val isolatedName = if (explicitNameCol != null) {
                row.getOrNull(explicitNameCol)?.trim().orEmpty()
            } else {
                (tableStartCol until minDayCol.coerceAtMost(row.size))
                    .map { row[it].trim() }
                    .filter { it.isNotBlank() && !isWeekdayLabel(it) && it.toIntOrNull() == null }
                    .joinToString(" ")
                    .trim()
            }

            // If label explicitly says "No. of users", "Total", etc., skip immediately!
            val lowerName = isolatedName.lowercase(Locale.ROOT)
            if (isolatedName.isNotBlank() && ignoredEmployeeLabelKeywords.any { lowerName.contains(it) }) {
                continue
            }

            val entries = mutableListOf<Pair<Int, String>>()
            var recognizedCount = 0

            bestDayColMap.forEach { (colIdx, day) ->
                if (colIdx < row.size) {
                    val value = row[colIdx].trim()
                    val lowerVal = value.lowercase(Locale.ROOT)
                    if (value.isNotBlank() && lowerVal !in ignoredCellWords) {
                        entries += day to value
                        val knownByLegend = legendOverrides.containsKey(ShiftCatalog.normalizeToken(value))
                        if (knownByLegend || ShiftCatalog.resolveTokenStrict(value) != null) {
                            recognizedCount++
                        }
                    }
                }
            }

            if (entries.isEmpty()) continue
            val accuracy = recognizedCount.toFloat() / entries.size.toFloat()

            // Must have >= 3 valid shifts AND >= 50% recognized shift codes (eliminates "7,8,8,5,5,5..." count rows!)
            if (recognizedCount >= 3 && accuracy >= 0.50f) {
                val cleanLabel = isolatedName.ifBlank { "Employee ${candidates.size + 1}" }
                candidates += EmployeeRowCandidate(
                    label = cleanLabel,
                    rowEntries = entries,
                    recognizedCount = recognizedCount
                )
            }
        }

        return MatrixParseOutput(
            detectedMonth = bestMonthFromDates,
            candidates = candidates,
            legendOverrides = legendOverrides
        )
    }

    private fun findEmployeeNameColumn(
        grid: List<List<String>>,
        headerRowIdx: Int,
        minDayCol: Int
    ): Int? {
        // Check headerRowIdx and up to 2 rows above (e.g. weekday row right above day-number row!)
        val searchRows = (maxOf(0, headerRowIdx - 2)..headerRowIdx).reversed()
        for (r in searchRows) {
            val row = grid[r]
            for (c in (minDayCol - 1) downTo 0) {
                val cell = row.getOrNull(c)?.trim()?.lowercase(Locale.ROOT).orEmpty()
                if (cell.isBlank()) continue
                if (employeeNameHeaderKeywords.any { cell.contains(it) }) {
                    return c
                }
            }
        }
        return null
    }

    /**
     * Walks left from minDayCol across up to 4 rows to find the blank separator column
     * that divides a side-by-side legend table (cols 0..2) from the roster table (cols 4..).
     */
    private fun detectRosterTableStartCol(
        grid: List<List<String>>,
        headerRowIdx: Int,
        minDayCol: Int
    ): Int {
        if (minDayCol <= 1) return 0
        val sampleRows = grid.subList(
            maxOf(0, headerRowIdx - 1),
            minOf(grid.size, headerRowIdx + 6)
        )
        for (c in (minDayCol - 1) downTo 0) {
            val isBlankSeparator = sampleRows.all { row -> row.getOrNull(c).isNullOrBlank() }
            if (isBlankSeparator) {
                return (c + 1).coerceAtMost(minDayCol)
            }
        }
        return (minDayCol - 2).coerceAtLeast(0)
    }

    /**
     * Extracts optional side-by-side shift legend rows like:
     *   M | Morning Shift | 6am - 2pm
     *   G/S | Genral Shift | 9am - 6pm
     *   W/O | Week off |
     */
    private fun extractSideLegend(
        grid: List<List<String>>,
        maxLegendColInclusive: Int
    ): Map<String, Pair<String, Pair<String?, String?>>> {
        val map = mutableMapOf<String, Pair<String, Pair<String?, String?>>>()
        if (maxLegendColInclusive < 1) return map
        for (row in grid) {
            val codeRaw = row.getOrNull(0)?.trim().orEmpty()
            val nameRaw = row.getOrNull(1)?.trim().orEmpty()
            val timingRaw = row.getOrNull(2)?.trim().orEmpty()
            if (codeRaw.isBlank() || nameRaw.isBlank() || codeRaw.equals("labels", ignoreCase = true)) continue
            if (codeRaw.length > 6 || codeRaw.toIntOrNull() != null) continue
            val normCode = ShiftCatalog.normalizeToken(codeRaw)
            val parsedTimes = extractTimeRange(timingRaw)
            map[normCode] = nameRaw to (
                parsedTimes?.first?.let { DateTimeUtils.formatTime24(it) } to
                    parsedTimes?.second?.let { DateTimeUtils.formatTime24(it) }
                )
        }
        return map
    }

    private fun tryParseVerticalRows(
        grid: List<List<String>>,
        plainLines: List<String>,
        targetMonth: YearMonth,
        lockToMonth: Boolean,
        templates: List<ShiftTemplateEntity>
    ): List<ParsedShiftRow> {
        val results = mutableListOf<ParsedShiftRow>()

        for (row in grid) {
            val nonBlank = row.filter { it.isNotBlank() }
            if (nonBlank.size < 2) continue
            val joined = nonBlank.joinToString(" ")
            val lowerJoined = joined.lowercase(Locale.ROOT)
            if (ignoredVerticalKeywords.any { lowerJoined.contains(it) }) continue

            val rawDate = extractDateFromCells(nonBlank, targetMonth)
                ?: extractDateFromText(joined, targetMonth)
                ?: continue

            val date = if (lockToMonth) {
                if (rawDate.year == targetMonth.year && rawDate.month == targetMonth.month) {
                    rawDate
                } else {
                    targetMonth.atDay(rawDate.dayOfMonth.coerceAtMost(targetMonth.lengthOfMonth()))
                }
            } else rawDate

            val exactShiftCell = nonBlank.firstOrNull { cell ->
                ShiftCatalog.resolveTokenStrict(cell) != null
            } ?: continue

            val customTimes = extractTimeRange(joined)
            results += buildParsedShiftRow(
                date = date,
                rawShift = exactShiftCell,
                rawLine = joined,
                templates = templates,
                overrideStart = customTimes?.first,
                overrideEnd = customTimes?.second,
                allowLineFallback = false
            )
        }

        if (results.isNotEmpty()) return results

        for (line in plainLines) {
            val lowerLine = line.lowercase(Locale.ROOT)
            if (ignoredVerticalKeywords.any { lowerLine.contains(it) }) continue
            val rawDate = extractDateFromText(line, targetMonth) ?: continue
            val date = if (lockToMonth) {
                targetMonth.atDay(rawDate.dayOfMonth.coerceAtMost(targetMonth.lengthOfMonth()))
            } else rawDate
            val shiftToken = extractShiftTokenFromLine(line) ?: continue
            val customTimes = extractTimeRange(line)
            results += buildParsedShiftRow(
                date = date,
                rawShift = shiftToken,
                rawLine = line,
                templates = templates,
                overrideStart = customTimes?.first,
                overrideEnd = customTimes?.second,
                allowLineFallback = false
            )
        }
        return results
    }

    private fun buildParsedShiftRow(
        date: LocalDate?,
        rawShift: String,
        rawLine: String,
        templates: List<ShiftTemplateEntity>,
        legendOverrides: Map<String, Pair<String, Pair<String?, String?>>> = emptyMap(),
        overrideStart: LocalTime? = null,
        overrideEnd: LocalTime? = null,
        allowLineFallback: Boolean = false
    ): ParsedShiftRow {
        val normKey = ShiftCatalog.normalizeToken(rawShift)
        val resolved = ShiftCatalog.resolveTokenStrict(rawShift)
            ?: if (allowLineFallback) ShiftCatalog.resolveToken(rawLine) else null

        val legendInfo = legendOverrides[normKey]
        val matchedTemplate = resolved?.let { res ->
            templates.firstOrNull { it.code.equals(res.code, ignoreCase = true) }
        }

        val code = resolved?.code ?: rawShift.trim().uppercase(Locale.ROOT).take(6)
        val name = matchedTemplate?.name ?: resolved?.name ?: legendInfo?.first ?: "Check '$rawShift'"
        val category = resolved?.category ?: when {
            legendInfo?.second?.first != null -> ShiftCategory.WORKING
            else -> ShiftCategory.UNKNOWN
        }
        val startTime = overrideStart?.let { DateTimeUtils.formatTime24(it) }
            ?: matchedTemplate?.startTime
            ?: legendInfo?.second?.first
            ?: DateTimeUtils.formatTime24(resolved?.startTime)
        val endTime = overrideEnd?.let { DateTimeUtils.formatTime24(it) }
            ?: matchedTemplate?.endTime
            ?: legendInfo?.second?.second
            ?: DateTimeUtils.formatTime24(resolved?.endTime)

        val isUncertain = (resolved == null && legendInfo == null) || date == null
        val warning = when {
            date == null -> "Date not clear — select a date"
            isUncertain -> "Unrecognized code '$rawShift' — tap to fix or delete"
            else -> null
        }

        return ParsedShiftRow(
            date = date,
            shiftCode = code,
            shiftName = name,
            startTime = startTime,
            endTime = endTime,
            category = category,
            rawText = rawLine,
            isUncertain = isUncertain,
            warning = warning
        )
    }

    /**
     * Smart personal-name matcher:
     * - If no preferred name is set, returns 0 (first employee) so user can pick.
     * - If preferred name IS set, scores candidates by exact, spaceless, substring, and word-token match
     *   (e.g. "VenuGopal Naidu" or "venu naidu" matches "VenuGopal Naidu Karri" cleanly!).
     * - Returns null when NO candidate matches, preventing accidental import of a coworker's shifts!
     */
    private fun findPreferredEmployeeIndex(
        candidates: List<EmployeeRowCandidate>,
        preferredName: String
    ): Int? {
        if (candidates.isEmpty()) return null
        if (preferredName.isBlank()) return 0

        val targetRaw = preferredName.trim().lowercase(Locale.ROOT)
        val targetCompact = targetRaw.replace("\\s+".toRegex(), "")
        val targetTokens = targetRaw.split("\\s+".toRegex()).filter { it.length >= 2 }

        var bestIdx: Int? = null
        var bestScore = 0

        candidates.forEachIndexed { idx, candidate ->
            val candRaw = candidate.label.trim().lowercase(Locale.ROOT)
            val candCompact = candRaw.replace("\\s+".toRegex(), "")
            val score = when {
                candRaw == targetRaw || candCompact == targetCompact -> 100
                candRaw.contains(targetRaw) || candCompact.contains(targetCompact) -> 85
                targetRaw.contains(candRaw) && candCompact.length >= 4 -> 75
                targetTokens.isNotEmpty() && targetTokens.all { tok ->
                    candRaw.contains(tok) || candCompact.contains(tok)
                } -> 70
                else -> {
                    val matchedTokens = targetTokens.count { tok ->
                        candRaw.contains(tok) || candCompact.contains(tok)
                    }
                    if (matchedTokens >= 2 || (targetTokens.size == 1 && matchedTokens == 1)) {
                        40 + matchedTokens * 10
                    } else 0
                }
            }
            if (score > bestScore) {
                bestScore = score
                bestIdx = idx
            }
        }
        return bestIdx
    }

    private fun markDuplicates(rows: List<ParsedShiftRow>): List<ParsedShiftRow> {
        val counts = rows.mapNotNull { it.date }.groupingBy { it }.eachCount()
        return rows.map { row ->
            val dup = row.date != null && (counts[row.date] ?: 0) > 1
            row.copy(
                isDuplicate = dup,
                warning = if (dup) {
                    val base = row.warning?.let { "$it • " }.orEmpty()
                    "${base}Duplicate date"
                } else row.warning
            )
        }
    }

    private fun parseBareDayNumber(value: String): Int? {
        val trimmed = value.trim().removeSuffix(".").removeSuffix(".0")
        val num = trimmed.toIntOrNull() ?: return null
        return if (num in 1..31 && trimmed.length <= 2) num else null
    }

    private fun parseHeaderDayNumber(value: String): Int? {
        parseBareDayNumber(value)?.let { return it }
        val trimmed = value.trim()
        Regex(
            """^(?:day\s*)?0?([1-9]|[12]\d|3[01])(?:st|nd|rd|th)?(?:\s*[-/(]?\s*(?:mon|tue|wed|thu|thur|thurs|fri|sat|sun)[a-z]*\)?)?$""",
            RegexOption.IGNORE_CASE
        ).find(trimmed)?.let { return it.groupValues[1].toIntOrNull() }
        return null
    }

    private fun isWeekdayLabel(value: String): Boolean {
        val v = value.trim().lowercase(Locale.ROOT)
        return v in setOf(
            "mon", "tue", "wed", "thu", "thur", "thurs", "fri", "sat", "sun",
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
            "t", "w", "f", "s"
        )
    }

    private fun detectMonthYear(fileName: String, lines: List<String>): YearMonth? {
        val sample = (listOf(fileName) + lines.take(10)).joinToString(" ")
        val year = Regex("""(20\d{2})""").find(sample)?.groupValues?.get(1)?.toIntOrNull()

        val monthMap = Month.entries.associateBy {
            it.name.lowercase(Locale.ROOT)
        } + Month.entries.associateBy {
            it.name.take(3).lowercase(Locale.ROOT)
        }

        val lower = sample.lowercase(Locale.ROOT)
        val matchedMonth = monthMap.entries
            .sortedByDescending { it.key.length }
            .firstOrNull { (token, _) ->
                Regex("""\b${Regex.escape(token)}\b""").containsMatchIn(lower)
            }?.value

        if (matchedMonth != null && year != null) return YearMonth.of(year, matchedMonth)
        if (matchedMonth != null) return YearMonth.of(LocalDate.now().year, matchedMonth)

        val ymNumeric = Regex("""(20\d{2})[-_/ ](0?[1-9]|1[0-2])\b""").find(sample)
        if (ymNumeric != null) {
            return YearMonth.of(
                ymNumeric.groupValues[1].toInt(),
                ymNumeric.groupValues[2].toInt()
            )
        }
        return null
    }

    private fun extractDateFromCells(cells: List<String>, fallbackMonth: YearMonth): LocalDate? {
        for (cell in cells) {
            extractDateFromText(cell, fallbackMonth)?.let { return it }
        }
        for (cell in cells) {
            val bareDay = parseBareDayNumber(cell)
            if (bareDay != null && bareDay <= fallbackMonth.lengthOfMonth()) {
                return fallbackMonth.atDay(bareDay)
            }
        }
        return null
    }

    private fun extractDateFromText(text: String, fallbackMonth: YearMonth): LocalDate? {
        val cleaned = text.trim()

        Regex("""\b(20\d{2})[-/](\d{1,2})[-/](\d{1,2})\b""").find(cleaned)?.let { m ->
            return safeDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }

        Regex("""\b(\d{1,2})[-/](\d{1,2})[-/](20\d{2}|\d{2})\b""").find(cleaned)?.let { m ->
            val d = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val rawY = m.groupValues[3].toInt()
            val y = if (rawY < 100) 2000 + rawY else rawY
            return safeDate(y, mo, d)
        }

        val monthFormatters = listOf(
            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
        )
        Regex("""\b(\d{1,2})[\s-]([A-Za-z]{3,9})[\s-]?(20\d{2})?\b""").find(cleaned)?.let { m ->
            val day = m.groupValues[1]
            val mon = m.groupValues[2]
            val year = m.groupValues[3].ifBlank { fallbackMonth.year.toString() }
            val candidate = "$day $mon $year"
            for (fmt in monthFormatters) {
                runCatching { LocalDate.parse(candidate, fmt) }.getOrNull()?.let { return it }
            }
        }

        Regex("""^(\d{1,2})[-/](\d{1,2})$""").find(cleaned)?.let { m ->
            return safeDate(fallbackMonth.year, m.groupValues[2].toInt(), m.groupValues[1].toInt())
        }

        return null
    }

    private fun extractShiftTokenFromLine(line: String): String? {
        val tokens = line.split("\\s+|[,|;]".toRegex()).filter { it.isNotBlank() }
        return tokens.firstOrNull { ShiftCatalog.resolveTokenStrict(it) != null }
    }

    private fun extractTimeRange(text: String): Pair<LocalTime, LocalTime>? {
        val regex = Regex(
            """(\d{1,2}(?::\d{2})?\s*(?:am|pm)?)\s*(?:-|–|to)\s*(\d{1,2}(?::\d{2})?\s*(?:am|pm)?)""",
            RegexOption.IGNORE_CASE
        )
        val match = regex.find(text) ?: return null
        val start = parseFlexibleTime(match.groupValues[1]) ?: return null
        val end = parseFlexibleTime(match.groupValues[2]) ?: return null
        return start to end
    }

    private fun parseFlexibleTime(raw: String): LocalTime? {
        val s = raw.trim().lowercase(Locale.ROOT).replace("\\s+".toRegex(), "")
        val hasAm = s.endsWith("am")
        val hasPm = s.endsWith("pm")
        val core = s.removeSuffix("am").removeSuffix("pm")
        val parts = core.split(":")
        var hour = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
        if (hasAm && hour == 12) hour = 0
        if (hasPm && hour in 1..11) hour += 12
        return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
    }

    private fun splitCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                (ch == ',' || ch == ';' || ch == '\t') && !inQuotes -> {
                    out += cur.toString().trim()
                    cur.clear()
                }
                else -> cur.append(ch)
            }
        }
        out += cur.toString().trim()
        return out
    }

    private fun safeDate(year: Int, month: Int, day: Int): LocalDate? =
        runCatching { LocalDate.of(year, month, day) }.getOrNull()

    private fun errorResult(
        sourceType: String,
        fileName: String,
        targetMonth: YearMonth,
        lockToMonth: Boolean,
        message: String
    ) = RosterParseResult(
        sourceType = sourceType,
        fileName = fileName,
        targetMonth = targetMonth,
        lockedToMonth = lockToMonth,
        rows = emptyList(),
        errorMessage = message
    )
}
