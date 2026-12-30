package com.myshift.app.util

import androidx.compose.ui.graphics.Color
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ShiftCategory {
    WORKING,
    WEEK_OFF,
    LEAVE,
    HOLIDAY,
    UNKNOWN
}

data class ShiftTemplate(
    val code: String,
    val name: String,
    val shortName: String,
    val startTime: LocalTime?,
    val endTime: LocalTime?,
    val category: ShiftCategory,
    val colorHex: Long,
    val aliases: List<String> = emptyList()
) {
    val isWorkingShift: Boolean
        get() = category == ShiftCategory.WORKING && startTime != null

    val color: Color
        get() = Color(colorHex)
}

object ShiftCatalog {
    // Exact user-specified shift codes, timings, and accessible colors
    val defaults: List<ShiftTemplate> = listOf(
        ShiftTemplate(
            code = "M",
            name = "Morning Shift",
            shortName = "Morning",
            startTime = LocalTime.of(6, 0),
            endTime = LocalTime.of(14, 0),
            category = ShiftCategory.WORKING,
            colorHex = 0xFF2E7D32, // Green
            aliases = listOf("M", "MOR", "MORN", "MORNING", "EARLY", "EARLY MORNING", "MS", "M1", "6-2", "6AM-2PM", "06:00-14:00")
        ),
        ShiftTemplate(
            code = "A",
            name = "Afternoon Shift",
            shortName = "Afternoon",
            startTime = LocalTime.of(14, 0),
            endTime = LocalTime.of(22, 0),
            category = ShiftCategory.WORKING,
            colorHex = 0xFFEF6C00, // Orange
            aliases = listOf("A", "AFT", "AFTERNOON", "EVE", "EVENING", "AS", "A1", "2-10", "2PM-10PM", "14:00-22:00")
        ),
        ShiftTemplate(
            code = "N",
            name = "Night Shift",
            shortName = "Night",
            startTime = LocalTime.of(22, 0),
            endTime = LocalTime.of(6, 0),
            category = ShiftCategory.WORKING,
            colorHex = 0xFF6A1B9A, // Purple
            aliases = listOf("N", "NIGHT", "NS", "N1", "10-6", "10PM-6AM", "22:00-06:00", "21:00-06:00")
        ),
        ShiftTemplate(
            code = "G/S",
            name = "General Shift",
            shortName = "General",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(18, 0),
            category = ShiftCategory.WORKING,
            colorHex = 0xFF1565C0, // Blue
            aliases = listOf("G/S", "GS", "G", "GEN", "GENERAL", "GENERAL SHIFT", "GENRAL SHIFT", "DAY", "9-6", "9AM-6PM", "09:00-18:00")
        ),
        ShiftTemplate(
            code = "W/O",
            name = "Week Off",
            shortName = "Off",
            startTime = null,
            endTime = null,
            category = ShiftCategory.WEEK_OFF,
            colorHex = 0xFF607D8B, // Grey / Blue Grey
            aliases = listOf("W/O", "WO", "WEEK OFF", "WEEKLY OFF", "WEEKOFF", "OFF", "W-O", "W.O", "W/0")
        ),
        ShiftTemplate(
            code = "C/O",
            name = "Comp Off Leave",
            shortName = "Comp Off",
            startTime = null,
            endTime = null,
            category = ShiftCategory.LEAVE,
            colorHex = 0xFF00838F, // Teal
            aliases = listOf("C/O", "CO", "COMP OFF", "COMPOFF", "COMP OFF LEAVE", "C-O", "C.O", "C/0")
        ),
        ShiftTemplate(
            code = "S/L",
            name = "Sick Leave",
            shortName = "Sick",
            startTime = null,
            endTime = null,
            category = ShiftCategory.LEAVE,
            colorHex = 0xFFC08A00, // Deep Amber
            aliases = listOf("S/L", "SL", "SICK", "SICK LEAVE", "S-L", "S.L", "MEDICAL")
        ),
        ShiftTemplate(
            code = "LOP",
            name = "Unpaid Leave",
            shortName = "Unpaid",
            startTime = null,
            endTime = null,
            category = ShiftCategory.LEAVE,
            colorHex = 0xFF546E7A, // Slate
            aliases = listOf("LOP", "L/O/P", "UNPAID", "UNPAID LEAVE", "LWP")
        ),
        ShiftTemplate(
            code = "H",
            name = "Holiday",
            shortName = "Holiday",
            startTime = null,
            endTime = null,
            category = ShiftCategory.HOLIDAY,
            colorHex = 0xFFC62828, // Red
            aliases = listOf("H", "HOL", "HOLIDAY", "PH", "PUBLIC HOLIDAY", "NH")
        )
    )

    val byCode: Map<String, ShiftTemplate> = defaults.associateBy { it.code.uppercase(Locale.ROOT) }

    fun findByCode(code: String): ShiftTemplate? =
        byCode[normalizeToken(code)] ?: resolveToken(code)

    fun normalizeToken(raw: String): String {
        return raw.trim()
            .uppercase(Locale.ROOT)
            .replace("\\s+".toRegex(), " ")
            .replace("–", "-")
            .replace("—", "-")
            .replace("|", "/")
            .replace("\\", "/")
    }

    /**
     * Strict cell matcher for Excel/PDF/table cells: matches ONLY exact codes, known aliases,
     * and tight OCR fixes — NEVER guesses from random prose/sentences!
     */
    fun resolveTokenStrict(raw: String): ShiftTemplate? {
        val cleaned = normalizeToken(raw)
        if (cleaned.isBlank() || cleaned.length > 22) return null

        defaults.firstOrNull { template ->
            template.code.uppercase(Locale.ROOT) == cleaned ||
                template.aliases.any { it.uppercase(Locale.ROOT) == cleaned }
        }?.let { return it }

        // Tight OCR confusions only for short cells (<= 4 chars)
        if (cleaned.length <= 4) {
            val ocrFixed = cleaned
                .replace("W0", "W/O")
                .replace("W/0", "W/O")
                .replace("C0", "C/O")
                .replace("C/0", "C/O")
                .replace("G5", "G/S")
                .replace("G/5", "G/S")
                .replace("6/S", "G/S")
                .replace("S1", "S/L")
                .replace("S/1", "S/L")
                .replace("L0P", "LOP")
            if (ocrFixed != cleaned) {
                defaults.firstOrNull { it.code.uppercase(Locale.ROOT) == ocrFixed }?.let { return it }
            }
        }
        return null
    }

    /**
     * Resolves a raw roster cell token (e.g. "M", "w/o", "G/S", "Morning", "06:00-14:00")
     * into a known ShiftTemplate, or null if uncertain.
     */
    fun resolveToken(raw: String): ShiftTemplate? {
        resolveTokenStrict(raw)?.let { return it }
        val cleaned = normalizeToken(raw)
        if (cleaned.isBlank()) return null

        // Prefix/contains phrase match for longer descriptions
        if (cleaned.length >= 3) {
            return when {
                cleaned.contains("EARLY MORNING") || cleaned.contains("MORNING") -> findExact("M")
                cleaned.contains("AFTERNOON") || cleaned.contains("EVENING") -> findExact("A")
                cleaned.contains("NIGHT") -> findExact("N")
                cleaned.contains("GENERAL") || cleaned.contains("GENRAL") -> findExact("G/S")
                cleaned.contains("WEEK OFF") || cleaned.contains("WEEKLY OFF") || cleaned.contains("WEEKOFF") -> findExact("W/O")
                cleaned.contains("COMP OFF") || cleaned.contains("COMPOFF") -> findExact("C/O")
                cleaned.contains("SICK") -> findExact("S/L")
                cleaned.contains("UNPAID") || cleaned.contains("LOP") || cleaned.contains("LWP") -> findExact("LOP")
                cleaned.contains("HOLIDAY") -> findExact("H")
                else -> null
            }
        }
        return null
    }

    private fun findExact(code: String): ShiftTemplate =
        defaults.first { it.code == code }

    fun colorFor(code: String): Color =
        findByCode(code)?.color ?: Color(0xFF757575)

    fun colorHexFor(code: String): Long =
        findByCode(code)?.colorHex ?: 0xFF757575
}

object DateTimeUtils {
    val isoDateFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    val time24Formatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    val time12Formatter: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
    val fullDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, dd MMM yyyy", Locale.getDefault())
    val shortDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.getDefault())
    val monthYearFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
    val dayShortFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.getDefault())

    fun parseLocalDate(iso: String): LocalDate? =
        runCatching { LocalDate.parse(iso, isoDateFormatter) }.getOrNull()

    fun parseLocalTime(value: String?): LocalTime? {
        if (value.isNullOrBlank()) return null
        val trimmed = value.trim()
        return runCatching { LocalTime.parse(trimmed, time24Formatter) }.getOrNull()
            ?: runCatching { LocalTime.parse(trimmed.uppercase(Locale.ROOT), time12Formatter) }.getOrNull()
            ?: runCatching { LocalTime.parse(trimmed) }.getOrNull()
    }

    fun formatTime12(value: String?): String {
        val time = parseLocalTime(value) ?: return "—"
        return time.format(time12Formatter)
    }

    fun formatTimeRange(start: String?, end: String?): String {
        val s = formatTime12(start)
        val e = formatTime12(end)
        return if (s == "—" && e == "—") "No shift timing" else "$s – $e"
    }

    fun formatTime24(time: LocalTime?): String? =
        time?.format(time24Formatter)
}
