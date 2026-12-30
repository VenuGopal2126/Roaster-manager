package com.myshift.app.importer

import com.myshift.app.util.ShiftCategory
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

data class ParsedShiftRow(
    val id: String = UUID.randomUUID().toString(),
    val date: LocalDate?,
    val shiftCode: String,
    val shiftName: String,
    val startTime: String?, // HH:mm
    val endTime: String?,   // HH:mm
    val category: ShiftCategory,
    val rawText: String,
    val isUncertain: Boolean = false,
    val isDuplicate: Boolean = false,
    val warning: String? = null
)

data class EmployeeRowCandidate(
    val label: String,
    val rowEntries: List<Pair<Int, String>>, // dayOfMonth -> rawCellText
    val recognizedCount: Int = 0
)

data class SheetParseOption(
    val sheetName: String,
    val targetMonth: YearMonth,
    val rows: List<ParsedShiftRow>,
    val employeeCandidates: List<EmployeeRowCandidate>,
    val rawPreviewLines: List<String>
) {
    val score: Int
        get() {
            val validRows = rows.count { !it.isUncertain }
            val candidateScore = employeeCandidates.sumOf { it.recognizedCount }
            return validRows * 12 + candidateScore
        }
}

data class RosterParseResult(
    val sourceType: String, // excel, pdf, image, text, sample
    val fileName: String,
    val targetMonth: YearMonth,
    val lockedToMonth: Boolean = false,
    val rows: List<ParsedShiftRow>,
    val employeeCandidates: List<EmployeeRowCandidate> = emptyList(),
    val selectedEmployeeIndex: Int? = null,
    val personalMatchFound: Boolean = true,
    val sheetOptions: List<SheetParseOption> = emptyList(),
    val selectedSheetIndex: Int = 0,
    val rawPreviewLines: List<String> = emptyList(),
    val changedFromExisting: List<ShiftDiffItem> = emptyList(),
    val errorMessage: String? = null
) {
    val duplicateCount: Int get() = rows.count { it.isDuplicate }
    val uncertainCount: Int get() = rows.count { it.isUncertain }
    val validCount: Int get() = rows.count { it.date != null && it.shiftCode.isNotBlank() && !it.isUncertain && !it.isDuplicate }
    val shiftBreakdown: Map<String, Int>
        get() = rows.filter { !it.isUncertain }
            .groupingBy { it.shiftCode }
            .eachCount()
}

data class ShiftDiffItem(
    val date: LocalDate,
    val oldCode: String,
    val newCode: String
)
