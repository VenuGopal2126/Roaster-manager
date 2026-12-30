package com.myshift.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myshift.app.data.local.ShiftEntryEntity
import com.myshift.app.data.local.ShiftTemplateEntity
import com.myshift.app.data.preferences.UserSettings
import com.myshift.app.data.preferences.WeekStart
import com.myshift.app.notifications.ShiftAlarmScheduler
import com.myshift.app.util.DateTimeUtils
import com.myshift.app.util.ShiftCatalog
import com.myshift.app.util.ShiftCategory
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    currentMonth: YearMonth,
    selectedDate: LocalDate?,
    shiftsByDate: Map<LocalDate, ShiftEntryEntity>,
    templates: List<ShiftTemplateEntity>,
    settings: UserSettings,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onTodayClick: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onDirectUploadForMonth: (YearMonth, Uri) -> Unit,
    onAddShiftClick: (LocalDate) -> Unit,
    onQuickSaveShift: (
        date: LocalDate,
        code: String,
        name: String,
        startTime: String?,
        endTime: String?,
        category: ShiftCategory
    ) -> Unit,
    onDeleteShiftClick: (LocalDate) -> Unit
) {
    val today = LocalDate.now()
    val shortMonthLabel = currentMonth.format(DateTimeFormatter.ofPattern("MMM yyyy"))
    var sheetDate by remember { mutableStateOf<LocalDate?>(null) }

    val monthFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onDirectUploadForMonth(currentMonth, uri)
        }
    }

    val dayHeaders = if (settings.weekStart == WeekStart.MONDAY) {
        listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    } else {
        listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    }

    val firstOfMonth = currentMonth.atDay(1)
    val leadingEmpty = if (settings.weekStart == WeekStart.MONDAY) {
        firstOfMonth.dayOfWeek.value - 1
    } else {
        if (firstOfMonth.dayOfWeek == DayOfWeek.SUNDAY) 0 else firstOfMonth.dayOfWeek.value
    }
    val totalDays = currentMonth.lengthOfMonth()
    val totalCells = ((leadingEmpty + totalDays + 6) / 7) * 7
    val weeks = totalCells / 7

    val monthShifts = (1..totalDays).mapNotNull { shiftsByDate[currentMonth.atDay(it)] }
    val monthCounts = monthShifts.groupingBy { it.shiftCode }.eachCount()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Clean Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Calendar",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onTodayClick) {
                    Text("Today", fontWeight = FontWeight.SemiBold)
                }
                FilledTonalButton(
                    onClick = { monthFileLauncher.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Upload $shortMonthLabel", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Month Navigation Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPreviousMonth) {
                    Icon(Icons.Default.ChevronLeft, contentDescription = "Previous month")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = currentMonth.format(DateTimeUtils.monthYearFormatter),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (settings.employeeNameFilter.isNotBlank()) {
                        Text(
                            text = settings.employeeNameFilter,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                IconButton(onClick = onNextMonth) {
                    Icon(Icons.Default.ChevronRight, contentDescription = "Next month")
                }
            }
        }

        // Compact Monthly Count Pills (or legend if empty)
        if (monthCounts.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                monthCounts.entries.sortedByDescending { it.value }.forEach { (code, count) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ShiftCatalog.colorFor(code))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "$code: $count",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Weekday Headers
        Row(modifier = Modifier.fillMaxWidth()) {
            dayHeaders.forEach { dayName ->
                val isWeekend = dayName == "Sat" || dayName == "Sun"
                Text(
                    text = dayName,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isWeekend) Color(0xFFC62828).copy(alpha = 0.8f)
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Full Spacious Color-Coded Calendar Grid (NO cluttered permanent bottom box!)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (week in 0 until weeks) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (col in 0..6) {
                            val cellIndex = week * 7 + col
                            val dayNum = cellIndex - leadingEmpty + 1
                            if (dayNum in 1..totalDays) {
                                val cellDate = currentMonth.atDay(dayNum)
                                val shift = shiftsByDate[cellDate]
                                val isToday = cellDate == today
                                val isSelected = cellDate == selectedDate
                                val isWeekend = cellDate.dayOfWeek == DayOfWeek.SATURDAY ||
                                    cellDate.dayOfWeek == DayOfWeek.SUNDAY
                                val shiftColor = shift?.let { Color(it.colorHex) }
                                val shortLabel = shift?.let {
                                    ShiftCatalog.findByCode(it.shiftCode)?.shortName ?: it.shiftName
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(78.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            when {
                                                shiftColor != null -> shiftColor.copy(alpha = 0.16f)
                                                isWeekend -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                                            }
                                        )
                                        .border(
                                            width = if (isToday) 2.dp else if (isSelected) 1.5.dp else 0.6.dp,
                                            color = when {
                                                isToday -> MaterialTheme.colorScheme.primary
                                                isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                                                shiftColor != null -> shiftColor.copy(alpha = 0.45f)
                                                else -> Color.Transparent
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable {
                                            onSelectDate(cellDate)
                                            sheetDate = cellDate
                                        }
                                        .padding(horizontal = 3.dp, vertical = 4.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent)
                                                .padding(horizontal = 6.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = dayNum.toString(),
                                                fontSize = 12.sp,
                                                fontWeight = if (isToday) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                color = if (isToday) Color.White else MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        if (shift != null && shiftColor != null) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .background(shiftColor)
                                                    .padding(vertical = 3.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = shift.shiftCode,
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    maxLines = 1
                                                )
                                            }
                                            Text(
                                                text = shortLabel.orEmpty(),
                                                fontSize = 8.sp,
                                                color = shiftColor,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Clip
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.height(16.dp))
                                        }
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.weight(1f).height(78.dp))
                            }
                        }
                    }
                }
            }
        }

        if (monthShifts.isEmpty()) {
            Button(
                onClick = { monthFileLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Upload Roster for $shortMonthLabel", fontWeight = FontWeight.Bold)
            }
        } else {
            Text(
                text = "Tap any date to change its shift.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Add Shift action moved cleanly into Calendar
        FilledTonalButton(
            onClick = { onAddShiftClick(selectedDate ?: today) },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Add Shift", fontWeight = FontWeight.SemiBold)
        }
    }

    // Pop-up Bottom Sheet: Tap any date -> instantly pick/change shift in 1 tap!
    sheetDate?.let { date ->
        val existingShift = shiftsByDate[date]
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val options = remember(templates) {
            if (templates.isNotEmpty()) templates else ShiftCatalog.defaults.map {
                ShiftTemplateEntity(
                    code = it.code,
                    name = it.name,
                    startTime = DateTimeUtils.formatTime24(it.startTime),
                    endTime = DateTimeUtils.formatTime24(it.endTime),
                    category = it.category.name,
                    colorHex = it.colorHex
                )
            }
        }

        ModalBottomSheet(
            onDismissRequest = { sheetDate = null },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = date.format(DateTimeUtils.fullDateFormatter),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        if (existingShift != null) {
                            val reminderDt = ShiftAlarmScheduler.reminderDateTimeFor(existingShift, settings)
                            Text(
                                text = if (existingShift.isWorkingShift) {
                                    "${existingShift.shiftName} • ${DateTimeUtils.formatTimeRange(existingShift.startTime, existingShift.endTime)}"
                                } else {
                                    "${existingShift.shiftName} • No alert"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(existingShift.colorHex),
                                fontWeight = FontWeight.SemiBold
                            )
                            if (reminderDt != null) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.NotificationsActive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Alert at ${reminderDt.toLocalTime().format(DateTimeUtils.time12Formatter)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Choose a shift for this day:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (existingShift != null) {
                        IconButton(
                            onClick = {
                                onDeleteShiftClick(date)
                                sheetDate = null
                            }
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Clear shift",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                // Clean 3x3 grid of ALL shift options — 1 tap to change!
                options.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { tpl ->
                            val isSelected = existingShift?.shiftCode.equals(tpl.code, ignoreCase = true)
                            val c = Color(tpl.colorHex)
                            val cat = runCatching { ShiftCategory.valueOf(tpl.category) }
                                .getOrDefault(ShiftCategory.WORKING)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) c else c.copy(alpha = 0.14f))
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = c,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        onQuickSaveShift(
                                            date,
                                            tpl.code,
                                            tpl.name,
                                            tpl.startTime,
                                            tpl.endTime,
                                            cat
                                        )
                                        sheetDate = null
                                    }
                                    .padding(vertical = 12.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = tpl.code,
                                    color = if (isSelected) Color.White else c,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = ShiftCatalog.findByCode(tpl.code)?.shortName ?: tpl.name,
                                    color = if (isSelected) Color.White.copy(alpha = 0.9f) else c,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
