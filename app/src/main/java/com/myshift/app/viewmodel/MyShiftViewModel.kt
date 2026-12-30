package com.myshift.app.viewmodel

import android.app.Application
import android.net.Uri
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.myshift.app.data.local.ShiftEntryEntity
import com.myshift.app.data.local.ShiftTemplateEntity
import com.myshift.app.data.preferences.ThemeMode
import com.myshift.app.data.preferences.UserSettings
import com.myshift.app.data.preferences.WeekStart
import com.myshift.app.data.repository.ShiftRepository
import com.myshift.app.importer.ParsedShiftRow
import com.myshift.app.importer.RosterImporter
import com.myshift.app.importer.RosterParseResult
import com.myshift.app.notifications.NotificationHelper
import com.myshift.app.notifications.ShiftAlarmScheduler
import com.myshift.app.util.DateTimeUtils
import com.myshift.app.util.ShiftCatalog
import com.myshift.app.util.ShiftCategory
import com.myshift.app.widget.MyShiftWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class MyShiftViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repository = ShiftRepository(appContext)
    private val importer = RosterImporter(appContext)

    val shifts: StateFlow<List<ShiftEntryEntity>> = repository.allShiftsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val shiftsByDate: StateFlow<Map<LocalDate, ShiftEntryEntity>> = shifts
        .map { list -> list.associateBy { it.localDate } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val templates: StateFlow<List<ShiftTemplateEntity>> = repository.templatesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<UserSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _currentMonth = MutableStateFlow(YearMonth.now())
    val currentMonth: StateFlow<YearMonth> = _currentMonth.asStateFlow()

    private val _selectedDate = MutableStateFlow<LocalDate?>(LocalDate.now())
    val selectedDate: StateFlow<LocalDate?> = _selectedDate.asStateFlow()

    private val _uploadTargetMonth = MutableStateFlow(YearMonth.now())
    val uploadTargetMonth: StateFlow<YearMonth> = _uploadTargetMonth.asStateFlow()

    private val _lockUploadToMonth = MutableStateFlow(true)
    val lockUploadToMonth: StateFlow<Boolean> = _lockUploadToMonth.asStateFlow()

    private val _parseResult = MutableStateFlow<RosterParseResult?>(null)
    val parseResult: StateFlow<RosterParseResult?> = _parseResult.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _navigateToCalendarTrigger = MutableStateFlow(0)
    val navigateToCalendarTrigger: StateFlow<Int> = _navigateToCalendarTrigger.asStateFlow()

    init {
        viewModelScope.launch {
            NotificationHelper.ensureChannels(appContext)
            repository.ensureDefaultTemplates()
            rescheduleAlarmsAndWidget()
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun selectMonth(month: YearMonth) {
        _currentMonth.value = month
        _uploadTargetMonth.value = month
    }

    fun previousMonth() {
        val prev = _currentMonth.value.minusMonths(1)
        _currentMonth.value = prev
        _uploadTargetMonth.value = prev
    }

    fun nextMonth() {
        val next = _currentMonth.value.plusMonths(1)
        _currentMonth.value = next
        _uploadTargetMonth.value = next
    }

    fun jumpToToday() {
        val today = LocalDate.now()
        val ym = YearMonth.from(today)
        _currentMonth.value = ym
        _uploadTargetMonth.value = ym
        _selectedDate.value = today
    }

    fun setUploadTargetMonth(month: YearMonth) {
        _uploadTargetMonth.value = month
    }

    fun setLockUploadToMonth(locked: Boolean) {
        _lockUploadToMonth.value = locked
    }

    fun prepareUploadForCurrentMonth() {
        _uploadTargetMonth.value = _currentMonth.value
        _lockUploadToMonth.value = true
    }

    fun selectDate(date: LocalDate?) {
        _selectedDate.value = date
        if (date != null) {
            _currentMonth.value = YearMonth.from(date)
        }
    }

    fun saveShift(
        date: LocalDate,
        shiftCode: String,
        shiftName: String,
        startTime: String?,
        endTime: String?,
        category: ShiftCategory,
        customReminderMinutes: Int?,
        note: String,
        source: String = "manual"
    ) {
        viewModelScope.launch {
            val entry = ShiftEntryEntity(
                date = date.format(DateTimeUtils.isoDateFormatter),
                shiftCode = shiftCode,
                shiftName = shiftName,
                startTime = if (category == ShiftCategory.WORKING) startTime else null,
                endTime = if (category == ShiftCategory.WORKING) endTime else null,
                category = category.name,
                customReminderMinutes = customReminderMinutes,
                note = note.trim(),
                source = source
            )
            repository.upsertShift(entry)
            val scheduled = rescheduleAlarmsAndWidget()
            _statusMessage.value = "Saved $shiftCode on ${date.format(DateTimeUtils.shortDateFormatter)} • $scheduled reminder(s) active"
        }
    }

    fun deleteShift(date: LocalDate) {
        viewModelScope.launch {
            val existing = repository.getShiftByDate(date)
            if (existing != null) {
                ShiftAlarmScheduler.cancelForShift(appContext, existing)
                repository.deleteShiftByDate(existing.date)
                rescheduleAlarmsAndWidget()
                _statusMessage.value = "Deleted shift on ${date.format(DateTimeUtils.shortDateFormatter)}"
            }
        }
    }

    fun copyPreviousDayShift(targetDate: LocalDate) {
        viewModelScope.launch {
            val prev = repository.getShiftByDate(targetDate.minusDays(1))
            if (prev == null) {
                _statusMessage.value = "No shift found on ${targetDate.minusDays(1).format(DateTimeUtils.shortDateFormatter)} to copy."
                return@launch
            }
            val copy = prev.copy(
                date = targetDate.format(DateTimeUtils.isoDateFormatter),
                notificationId = targetDate.format(DateTimeUtils.isoDateFormatter)
                    .replace("-", "").toIntOrNull() ?: targetDate.hashCode(),
                source = "manual"
            )
            repository.upsertShift(copy)
            rescheduleAlarmsAndWidget()
            _statusMessage.value = "Copied ${copy.shiftCode} from previous day"
        }
    }

    fun importRosterFile(uri: Uri, overrideMonth: YearMonth? = null, forceLock: Boolean? = null) {
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val targetMonth = overrideMonth ?: _uploadTargetMonth.value
                val locked = forceLock ?: _lockUploadToMonth.value
                val tpls = repository.getTemplatesOnce()
                val preferredName = repository.preferences.getCurrentSettings().employeeNameFilter
                val result = importer.importFromUri(
                    uri = uri,
                    targetMonth = targetMonth,
                    lockToMonth = locked,
                    templates = tpls,
                    preferredEmployeeName = preferredName
                )
                val diffs = computeDiffsAgainstSaved(result.rows)
                _parseResult.value = result.copy(changedFromExisting = diffs)
                _uploadTargetMonth.value = result.targetMonth
                if (result.errorMessage != null) {
                    _statusMessage.value = result.errorMessage
                } else if (result.rows.isEmpty()) {
                    _statusMessage.value = "No shifts detected in ${result.fileName}. Check raw preview below."
                } else {
                    val who = result.selectedEmployeeIndex?.let { result.employeeCandidates.getOrNull(it)?.label }
                    val whoSuffix = if (!who.isNullOrBlank()) " for $who" else ""
                    _statusMessage.value = "Loaded ${result.validCount} shifts$whoSuffix (${result.targetMonth.format(DateTimeUtils.monthYearFormatter)})"
                }
            } catch (t: Throwable) {
                _statusMessage.value = "Upload error: ${t.message ?: t::class.java.simpleName}"
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun selectSheet(index: Int) {
        viewModelScope.launch {
            val current = _parseResult.value ?: return@launch
            val sheet = current.sheetOptions.getOrNull(index) ?: return@launch
            _parseResult.value = current.copy(
                selectedSheetIndex = index,
                targetMonth = sheet.targetMonth,
                rows = sheet.rows,
                employeeCandidates = sheet.employeeCandidates,
                selectedEmployeeIndex = if (sheet.employeeCandidates.isNotEmpty()) 0 else null,
                rawPreviewLines = sheet.rawPreviewLines,
                errorMessage = if (sheet.rows.isEmpty()) "No shifts detected on sheet '${sheet.sheetName}'." else null
            )
        }
    }

    fun importPastedRoster(rawText: String) {
        viewModelScope.launch {
            if (rawText.isBlank()) {
                _statusMessage.value = "Please paste your roster text first."
                return@launch
            }
            _isImporting.value = true
            try {
                val tpls = repository.getTemplatesOnce()
                val preferredName = repository.preferences.getCurrentSettings().employeeNameFilter
                val result = importer.parsePastedText(
                    rawText = rawText,
                    targetMonth = _uploadTargetMonth.value,
                    lockToMonth = _lockUploadToMonth.value,
                    templates = tpls,
                    preferredEmployeeName = preferredName
                )
                _parseResult.value = result
                if (result.rows.isEmpty()) {
                    _statusMessage.value = "Could not detect dates/shifts in pasted text. Example: 01-01-2027 M"
                }
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun loadSampleRoster() {
        viewModelScope.launch {
            val tpls = repository.getTemplatesOnce()
            val target = _uploadTargetMonth.value
            _parseResult.value = importer.createSampleRoster(target, tpls)
            _statusMessage.value = "Sample ${target.format(DateTimeUtils.monthYearFormatter)} loaded — review and Save!"
        }
    }

    fun selectEmployeeCandidate(index: Int) {
        viewModelScope.launch {
            val current = _parseResult.value ?: return@launch
            val candidate = current.employeeCandidates.getOrNull(index) ?: return@launch
            val tpls = repository.getTemplatesOnce()
            val rows = importer.buildRowsFromEmployeeCandidate(candidate, current.targetMonth, tpls)
            repository.preferences.setEmployeeNameFilter(candidate.label)
            val diffs = computeDiffsAgainstSaved(rows)
            _parseResult.value = current.copy(
                selectedEmployeeIndex = index,
                personalMatchFound = true,
                rows = rows,
                changedFromExisting = diffs,
                errorMessage = null
            )
            _statusMessage.value = "Showing ONLY ${candidate.label} (saved as My Name)"
        }
    }

    fun saveMyEmployeeName(name: String) {
        viewModelScope.launch {
            val trimmed = name.trim()
            repository.preferences.setEmployeeNameFilter(trimmed)
            _statusMessage.value = if (trimmed.isNotBlank()) {
                "My Name saved: $trimmed — uploads will extract only your shifts!"
            } else {
                "My Name cleared — uploads will show all employee rows."
            }
        }
    }

    fun removeUnrecognizedRows() {
        val current = _parseResult.value ?: return
        val cleaned = current.rows.filterNot { it.isUncertain }
        _parseResult.value = current.copy(rows = recomputeDuplicates(cleaned))
        _statusMessage.value = "Removed unrecognized rows."
    }

    fun changeParseTargetMonth(deltaMonths: Long) {
        viewModelScope.launch {
            val current = _parseResult.value ?: return@launch
            val newMonth = current.targetMonth.plusMonths(deltaMonths)
            val tpls = repository.getTemplatesOnce()
            val newRows = if (current.selectedEmployeeIndex != null) {
                val candidate = current.employeeCandidates.getOrNull(current.selectedEmployeeIndex)
                if (candidate != null) {
                    importer.buildRowsFromEmployeeCandidate(candidate, newMonth, tpls)
                } else current.rows
            } else {
                current.rows.map { row ->
                    val shiftedDate = row.date?.let { d ->
                        newMonth.atDay(d.dayOfMonth.coerceAtMost(newMonth.lengthOfMonth()))
                    }
                    row.copy(date = shiftedDate)
                }
            }
            val diffs = computeDiffsAgainstSaved(newRows)
            _parseResult.value = current.copy(
                targetMonth = newMonth,
                rows = recomputeDuplicates(newRows),
                changedFromExisting = diffs
            )
        }
    }

    private suspend fun computeDiffsAgainstSaved(
        rows: List<ParsedShiftRow>
    ): List<com.myshift.app.importer.ShiftDiffItem> {
        val existingMap = repository.getAllShiftsOnce().associateBy { it.localDate }
        return rows.mapNotNull { row ->
            val d = row.date ?: return@mapNotNull null
            if (row.isUncertain || row.isDuplicate) return@mapNotNull null
            val prev = existingMap[d] ?: return@mapNotNull null
            if (!prev.shiftCode.equals(row.shiftCode, ignoreCase = true)) {
                com.myshift.app.importer.ShiftDiffItem(
                    date = d,
                    oldCode = prev.shiftCode,
                    newCode = row.shiftCode
                )
            } else null
        }.sortedBy { it.date }
    }

    fun updateParsedRow(updated: ParsedShiftRow) {
        val current = _parseResult.value ?: return
        val newRows = current.rows.map { if (it.id == updated.id) updated else it }
        _parseResult.value = current.copy(rows = recomputeDuplicates(newRows))
    }

    fun removeParsedRow(rowId: String) {
        val current = _parseResult.value ?: return
        val newRows = current.rows.filterNot { it.id == rowId }
        _parseResult.value = current.copy(rows = recomputeDuplicates(newRows))
    }

    fun removeDuplicateRowsKeepLast() {
        val current = _parseResult.value ?: return
        val deduped = current.rows
            .groupBy { it.date }
            .flatMap { (date, list) ->
                if (date == null) list else listOf(list.last())
            }
            .sortedBy { it.date }
        _parseResult.value = current.copy(rows = recomputeDuplicates(deduped))
    }

    fun discardPreview() {
        _parseResult.value = null
    }

    fun savePreviewToCalendar() {
        viewModelScope.launch {
            val current = _parseResult.value ?: return@launch
            val validRows = current.rows.filter {
                it.date != null && it.shiftCode.isNotBlank() && !it.isUncertain && !it.isDuplicate
            }
            if (validRows.isEmpty()) {
                _statusMessage.value = "Fix uncertain or duplicate rows before saving."
                return@launch
            }

            val entities = validRows.map { row ->
                val date = row.date!!
                ShiftEntryEntity(
                    date = date.format(DateTimeUtils.isoDateFormatter),
                    shiftCode = row.shiftCode,
                    shiftName = row.shiftName,
                    startTime = if (row.category == ShiftCategory.WORKING) row.startTime else null,
                    endTime = if (row.category == ShiftCategory.WORKING) row.endTime else null,
                    category = row.category.name,
                    source = current.sourceType
                )
            }
            repository.upsertShifts(entities)
            val firstDate = validRows.mapNotNull { it.date }.minOrNull() ?: LocalDate.now()
            _currentMonth.value = YearMonth.from(firstDate)
            _selectedDate.value = firstDate
            _parseResult.value = null

            val scheduled = rescheduleAlarmsAndWidget()
            _navigateToCalendarTrigger.value = _navigateToCalendarTrigger.value + 1
            _statusMessage.value = "Saved ${entities.size} shifts to Calendar! $scheduled reminders scheduled."
        }
    }

    private fun recomputeDuplicates(rows: List<ParsedShiftRow>): List<ParsedShiftRow> {
        val counts = rows.mapNotNull { it.date }.groupingBy { it }.eachCount()
        return rows.map { row ->
            val dup = row.date != null && (counts[row.date] ?: 0) > 1
            val resolved = ShiftCatalog.findByCode(row.shiftCode)
            val uncertain = row.date == null || (resolved == null && row.category == ShiftCategory.UNKNOWN)
            val warning = buildList {
                if (row.date == null) add("Select a date")
                if (uncertain && row.date != null) add("Confirm shift code '${row.shiftCode}'")
                if (dup) add("Duplicate date")
            }.joinToString(" • ").ifBlank { null }

            row.copy(
                isDuplicate = dup,
                isUncertain = uncertain,
                warning = warning
            )
        }
    }

    // Settings updates
    fun setReminderMinutes(minutes: Int) {
        viewModelScope.launch {
            repository.preferences.setReminderMinutesBefore(minutes)
            val scheduled = rescheduleAlarmsAndWidget()
            val label = when (minutes) {
                0 -> "At shift start"
                60 -> "1 hour before"
                else -> "$minutes min before"
            }
            _statusMessage.value = "Default reminder: $label ($scheduled scheduled)"
        }
    }

    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.preferences.setRemindersEnabled(enabled)
            val scheduled = rescheduleAlarmsAndWidget()
            _statusMessage.value = if (enabled) "Reminders enabled ($scheduled scheduled)" else "Reminders paused"
        }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.preferences.setSoundEnabled(enabled)
        }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.preferences.setVibrationEnabled(enabled)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            repository.preferences.setThemeMode(mode)
        }
    }

    fun setWeekStart(weekStart: WeekStart) {
        viewModelScope.launch {
            repository.preferences.setWeekStart(weekStart)
        }
    }

    fun updateTemplateTiming(code: String, startTime: String, endTime: String) {
        viewModelScope.launch {
            val current = repository.getTemplatesOnce().firstOrNull { it.code == code } ?: return@launch
            repository.updateTemplate(current.copy(startTime = startTime, endTime = endTime))
            _statusMessage.value = "Updated default timing for $code ($startTime – $endTime)"
        }
    }

    fun sendTestNotification() {
        viewModelScope.launch {
            val currentSettings = repository.preferences.getCurrentSettings()
            val nowShift = repository.getShiftsFromDate(LocalDate.now())
                .firstOrNull { it.isWorkingShift }

            NotificationHelper.showShiftReminder(
                context = appContext,
                notificationId = 999999,
                shiftCode = nowShift?.shiftCode ?: "M",
                shiftName = nowShift?.shiftName ?: "Morning Shift",
                startTime = nowShift?.startTime ?: "06:00",
                endTime = nowShift?.endTime ?: "14:00",
                minutesBefore = currentSettings.reminderMinutesBefore,
                dateLabel = (nowShift?.localDate ?: LocalDate.now()).format(DateTimeUtils.fullDateFormatter),
                settings = currentSettings,
                isTest = true
            )
            _statusMessage.value = "Test reminder sent!"
        }
    }

    fun clearAllShifts() {
        viewModelScope.launch {
            val existing = repository.getAllShiftsOnce()
            existing.forEach { ShiftAlarmScheduler.cancelForShift(appContext, it) }
            repository.deleteAllShifts()
            runCatching { MyShiftWidget().updateAll(appContext) }
            _statusMessage.value = "All shifts cleared."
        }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val json = repository.exportBackupJson()
                appContext.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                _statusMessage.value = "Backup exported successfully!"
            } catch (e: Exception) {
                _statusMessage.value = "Backup export failed: ${e.message}"
            }
        }
    }

    fun restoreBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val json = appContext.contentResolver.openInputStream(uri)?.use { input ->
                    input.bufferedReader().use { it.readText() }
                } ?: throw IllegalStateException("Could not read file")
                val count = repository.importBackupJson(json)
                val scheduled = rescheduleAlarmsAndWidget()
                _statusMessage.value = "Restored $count shifts • $scheduled reminders scheduled."
            } catch (e: Exception) {
                _statusMessage.value = "Backup restore failed: ${e.message}"
            }
        }
    }

    private suspend fun rescheduleAlarmsAndWidget(): Int {
        val allShifts = repository.getAllShiftsOnce()
        val currentSettings = repository.preferences.getCurrentSettings()
        val count = ShiftAlarmScheduler.rescheduleAll(appContext, allShifts, currentSettings)
        runCatching { MyShiftWidget().updateAll(appContext) }
        return count
    }

    fun getNextUpcomingShiftInfo(
        allShifts: List<ShiftEntryEntity>,
        currentSettings: UserSettings
    ): Pair<ShiftEntryEntity, LocalDateTime>? {
        val now = LocalDateTime.now()
        return allShifts
            .filter { it.isWorkingShift }
            .mapNotNull { shift ->
                val start = shift.startLocalTime ?: return@mapNotNull null
                val startDt = LocalDateTime.of(shift.localDate, start)
                if (startDt.isAfter(now)) shift to startDt else null
            }
            .minByOrNull { it.second }
    }
}
