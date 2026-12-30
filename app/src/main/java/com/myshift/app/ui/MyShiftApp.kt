package com.myshift.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.myshift.app.ui.components.ShiftEditorDialog
import com.myshift.app.ui.screens.CalendarScreen
import com.myshift.app.ui.screens.HomeScreen
import com.myshift.app.ui.screens.RosterScreen
import com.myshift.app.ui.screens.SettingsScreen
import com.myshift.app.ui.theme.MyShiftTheme
import com.myshift.app.viewmodel.MyShiftViewModel
import java.time.LocalDate

enum class AppTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    CALENDAR("Calendar", Icons.Default.CalendarMonth),
    ROSTER("Roster", Icons.Default.UploadFile),
    SETTINGS("Settings", Icons.Default.Settings)
}

@Composable
fun MyShiftApp(viewModel: MyShiftViewModel = viewModel()) {
    val context = LocalContext.current
    val shifts by viewModel.shifts.collectAsStateWithLifecycle()
    val shiftsByDate by viewModel.shiftsByDate.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val currentMonth by viewModel.currentMonth.collectAsStateWithLifecycle()
    val selectedDate by viewModel.selectedDate.collectAsStateWithLifecycle()
    val uploadTargetMonth by viewModel.uploadTargetMonth.collectAsStateWithLifecycle()
    val lockUploadToMonth by viewModel.lockUploadToMonth.collectAsStateWithLifecycle()
    val parseResult by viewModel.parseResult.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val navToCalTrigger by viewModel.navigateToCalendarTrigger.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    var editorDate by remember { mutableStateOf<LocalDate?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Ask notification permission once on Android 13+
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Automatically jump to Calendar right after saving an uploaded roster
    LaunchedEffect(navToCalTrigger) {
        if (navToCalTrigger > 0) {
            currentTab = AppTab.CALENDAR
        }
    }

    MyShiftTheme(themeMode = settings.themeMode) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    AppTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = { currentTab = tab },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentTab) {
                    AppTab.HOME -> HomeScreen(
                        shiftsByDate = shiftsByDate,
                        allShifts = shifts,
                        settings = settings,
                        onUploadRosterClick = { currentTab = AppTab.ROSTER },
                        onAddShiftClick = { date -> editorDate = date },
                        onOpenDateInCalendar = { date ->
                            viewModel.selectDate(date)
                            currentTab = AppTab.CALENDAR
                        },
                        onTestNotification = viewModel::sendTestNotification
                    )

                    AppTab.CALENDAR -> CalendarScreen(
                        currentMonth = currentMonth,
                        selectedDate = selectedDate,
                        shiftsByDate = shiftsByDate,
                        templates = templates,
                        settings = settings,
                        onPreviousMonth = viewModel::previousMonth,
                        onNextMonth = viewModel::nextMonth,
                        onTodayClick = viewModel::jumpToToday,
                        onSelectDate = viewModel::selectDate,
                        onDirectUploadForMonth = { month, uri ->
                            viewModel.setUploadTargetMonth(month)
                            viewModel.setLockUploadToMonth(true)
                            viewModel.importRosterFile(uri, overrideMonth = month, forceLock = true)
                            currentTab = AppTab.ROSTER
                        },
                        onAddShiftClick = { date -> editorDate = date },
                        onQuickSaveShift = { date, code, name, start, end, category ->
                            viewModel.saveShift(
                                date = date,
                                shiftCode = code,
                                shiftName = name,
                                startTime = start,
                                endTime = end,
                                category = category,
                                customReminderMinutes = null,
                                note = ""
                            )
                        },
                        onDeleteShiftClick = viewModel::deleteShift
                    )

                    AppTab.ROSTER -> RosterScreen(
                        parseResult = parseResult,
                        isImporting = isImporting,
                        templates = templates,
                        uploadTargetMonth = uploadTargetMonth,
                        lockUploadToMonth = lockUploadToMonth,
                        rememberedEmployeeName = settings.employeeNameFilter,
                        onChangeUploadMonth = viewModel::setUploadTargetMonth,
                        onToggleLockMonth = viewModel::setLockUploadToMonth,
                        onSaveMyName = viewModel::saveMyEmployeeName,
                        onFilePicked = { uri -> viewModel.importRosterFile(uri) },
                        onPasteRoster = viewModel::importPastedRoster,
                        onLoadSampleRoster = viewModel::loadSampleRoster,
                        onSelectSheet = viewModel::selectSheet,
                        onSelectEmployee = viewModel::selectEmployeeCandidate,
                        onChangeTargetMonth = viewModel::changeParseTargetMonth,
                        onUpdateRow = viewModel::updateParsedRow,
                        onRemoveRow = viewModel::removeParsedRow,
                        onRemoveDuplicates = viewModel::removeDuplicateRowsKeepLast,
                        onRemoveUnrecognized = viewModel::removeUnrecognizedRows,
                        onSavePreview = viewModel::savePreviewToCalendar,
                        onDiscardPreview = viewModel::discardPreview
                    )

                    AppTab.SETTINGS -> SettingsScreen(
                        settings = settings,
                        templates = templates,
                        onReminderMinutesChange = viewModel::setReminderMinutes,
                        onRemindersEnabledChange = viewModel::setRemindersEnabled,
                        onSoundChange = viewModel::setSoundEnabled,
                        onVibrationChange = viewModel::setVibrationEnabled,
                        onThemeChange = viewModel::setThemeMode,
                        onWeekStartChange = viewModel::setWeekStart,
                        onSaveMyName = viewModel::saveMyEmployeeName,
                        onUpdateTemplateTiming = viewModel::updateTemplateTiming,
                        onTestNotification = viewModel::sendTestNotification,
                        onExportBackup = viewModel::exportBackupToUri,
                        onRestoreBackup = viewModel::restoreBackupFromUri,
                        onClearAllShifts = viewModel::clearAllShifts
                    )
                }
            }
        }

        editorDate?.let { targetDate ->
            ShiftEditorDialog(
                initialDate = targetDate,
                existingShift = shiftsByDate[targetDate],
                templates = templates,
                onDismiss = { editorDate = null },
                onSave = { date, code, name, start, end, category, customReminder, note ->
                    viewModel.saveShift(
                        date = date,
                        shiftCode = code,
                        shiftName = name,
                        startTime = start,
                        endTime = end,
                        category = category,
                        customReminderMinutes = customReminder,
                        note = note
                    )
                    viewModel.selectDate(date)
                    editorDate = null
                }
            )
        }
    }
}
