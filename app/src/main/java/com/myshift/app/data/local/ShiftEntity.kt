package com.myshift.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.myshift.app.util.DateTimeUtils
import com.myshift.app.util.ShiftCatalog
import com.myshift.app.util.ShiftCategory
import java.time.LocalDate
import java.time.LocalTime

@Entity(tableName = "shift_entries")
data class ShiftEntryEntity(
    @PrimaryKey
    val date: String, // ISO-8601 format: yyyy-MM-dd (prevents duplicate dates in DB)
    val shiftCode: String, // M, A, N, G/S, W/O, C/O, S/L, LOP, H, or custom
    val shiftName: String,
    val startTime: String? = null, // HH:mm (24h)
    val endTime: String? = null, // HH:mm (24h)
    val category: String = ShiftCategory.WORKING.name,
    val customReminderMinutes: Int? = null, // Null means use default setting (60 min / 1 hr)
    val notificationId: Int = date.replace("-", "").toIntOrNull() ?: date.hashCode(),
    val note: String = "",
    val source: String = "manual" // manual, excel, pdf, image, sample
) {
    val localDate: LocalDate
        get() = DateTimeUtils.parseLocalDate(date) ?: LocalDate.now()

    val startLocalTime: LocalTime?
        get() = DateTimeUtils.parseLocalTime(startTime)

    val endLocalTime: LocalTime?
        get() = DateTimeUtils.parseLocalTime(endTime)

    val shiftCategory: ShiftCategory
        get() = runCatching { ShiftCategory.valueOf(category) }.getOrDefault(ShiftCategory.WORKING)

    val isWorkingShift: Boolean
        get() = shiftCategory == ShiftCategory.WORKING && startLocalTime != null

    val colorHex: Long
        get() = ShiftCatalog.colorHexFor(shiftCode)
}

@Entity(tableName = "shift_templates")
data class ShiftTemplateEntity(
    @PrimaryKey
    val code: String,
    val name: String,
    val startTime: String? = null, // HH:mm
    val endTime: String? = null, // HH:mm
    val category: String = ShiftCategory.WORKING.name,
    val colorHex: Long
) {
    val isWorkingShift: Boolean
        get() = category == ShiftCategory.WORKING.name && !startTime.isNullOrBlank()
}
