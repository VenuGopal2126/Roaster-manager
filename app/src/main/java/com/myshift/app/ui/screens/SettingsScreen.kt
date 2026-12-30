package com.myshift.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.myshift.app.data.local.ShiftTemplateEntity
import com.myshift.app.data.preferences.ThemeMode
import com.myshift.app.data.preferences.UserSettings
import com.myshift.app.data.preferences.WeekStart
import com.myshift.app.notifications.ShiftAlarmScheduler
import com.myshift.app.util.DateTimeUtils
import java.time.LocalDate

private enum class SettingsSection {
    PROFILE,
    REMINDERS,
    PERMISSIONS,
    DISPLAY,
    TIMINGS,
    BACKUP
}

// Material 3 standard smooth deceleration curve (crisp, zero bounce, zero jank)
private val SmoothEase = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

@Composable
fun SettingsScreen(
    settings: UserSettings,
    templates: List<ShiftTemplateEntity>,
    onReminderMinutesChange: (Int) -> Unit,
    onRemindersEnabledChange: (Boolean) -> Unit,
    onSoundChange: (Boolean) -> Unit,
    onVibrationChange: (Boolean) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onWeekStartChange: (WeekStart) -> Unit,
    onSaveMyName: (String) -> Unit,
    onUpdateTemplateTiming: (String, String, String) -> Unit,
    onTestNotification: () -> Unit,
    onExportBackup: (Uri) -> Unit,
    onRestoreBackup: (Uri) -> Unit,
    onClearAllShifts: () -> Unit
) {
    val context = LocalContext.current
    var expandedSection by remember { mutableStateOf<SettingsSection?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<ShiftTemplateEntity?>(null) }
    var profileName by remember(settings.employeeNameFilter) { mutableStateOf(settings.employeeNameFilter) }

    val hasNotificationPermission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else true
    }
    var notifGranted by remember { mutableStateOf(hasNotificationPermission) }
    val exactAlarmsAllowed = remember { ShiftAlarmScheduler.canScheduleExactAlarms(context) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> notifGranted = granted }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(onExportBackup) }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onRestoreBackup) }

    val leadSummary = when (settings.reminderMinutesBefore) {
        0 -> "At start"
        60 -> "1 hr before"
        else -> "${settings.reminderMinutesBefore}m before"
    }
    val workingTemplates = remember(templates) { templates.filter { it.isWorkingShift } }

    fun toggle(section: SettingsSection) {
        expandedSection = if (expandedSection == section) null else section
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Minimal Header
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Offline preferences & reminder controls",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Group 1: Account
        SettingsGroup(title = "PERSONAL") {
            AccordionRow(
                icon = Icons.Rounded.Person,
                accent = Color(0xFF1565C0),
                title = "My Profile",
                trailingText = settings.employeeNameFilter.ifBlank { "Not set" },
                expanded = expandedSection == SettingsSection.PROFILE,
                onClick = { toggle(SettingsSection.PROFILE) }
            ) {
                Text(
                    text = "Only shifts matching your name will be extracted from uploaded rosters.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        placeholder = { Text("e.g. VenuGopal Naidu") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        onClick = { onSaveMyName(profileName) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Text("Save")
                    }
                }
            }
        }

        // Group 2: Alerts & Reliability
        SettingsGroup(title = "ALERTS & RELIABILITY") {
            AccordionRow(
                icon = Icons.Rounded.NotificationsActive,
                accent = Color(0xFFEF6C00),
                title = "Reminders",
                trailingText = if (settings.remindersEnabled) leadSummary else "Off",
                expanded = expandedSection == SettingsSection.REMINDERS,
                onClick = { toggle(SettingsSection.REMINDERS) }
            ) {
                CompactToggleRow(
                    title = "Shift Alerts",
                    subtitle = "Working days only",
                    checked = settings.remindersEnabled,
                    onCheckedChange = onRemindersEnabledChange
                )

                Text(
                    text = "Remind me",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SegmentedOptionRow(
                    options = listOf(0 to "Start", 15 to "15m", 30 to "30m", 60 to "1 hr"),
                    selectedValue = settings.reminderMinutesBefore,
                    onSelect = onReminderMinutesChange
                )

                CompactToggleRow(
                    title = "Sound",
                    subtitle = null,
                    checked = settings.soundEnabled,
                    onCheckedChange = onSoundChange
                )
                CompactToggleRow(
                    title = "Vibration",
                    subtitle = null,
                    checked = settings.vibrationEnabled,
                    onCheckedChange = onVibrationChange
                )

                OutlinedButton(
                    onClick = onTestNotification,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Send Test Alert")
                }
            }

            RowDivider()

            AccordionRow(
                icon = Icons.Rounded.VerifiedUser,
                accent = Color(0xFF2E7D32),
                title = "Permissions",
                trailingText = if (notifGranted && exactAlarmsAllowed) "Ready" else "Review",
                statusDotColor = if (notifGranted && exactAlarmsAllowed) Color(0xFF2E7D32) else Color(0xFFEF6C00),
                expanded = expandedSection == SettingsSection.PERMISSIONS,
                onClick = { toggle(SettingsSection.PERMISSIONS) }
            ) {
                StatusLine("Notifications", notifGranted)
                if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Button(
                        onClick = { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Allow Notifications")
                    }
                }

                StatusLine("Exact Alarms", exactAlarmsAllowed)
                if (!exactAlarmsAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Allow Exact Alarms")
                    }
                }

                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.BatteryAlert, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Battery Settings")
                }
                Text(
                    text = "Set My Shift to Unrestricted for punctual 1-hour alerts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Group 3: Preferences
        SettingsGroup(title = "PREFERENCES") {
            AccordionRow(
                icon = Icons.Rounded.Palette,
                accent = Color(0xFF6A1B9A),
                title = "Appearance",
                trailingText = "${settings.themeMode.label} • ${settings.weekStart.label.take(3)}",
                expanded = expandedSection == SettingsSection.DISPLAY,
                onClick = { toggle(SettingsSection.DISPLAY) }
            ) {
                Text(
                    text = "Theme",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SegmentedOptionRow(
                    options = ThemeMode.entries.map { it to it.label },
                    selectedValue = settings.themeMode,
                    onSelect = onThemeChange
                )

                Text(
                    text = "Start Week On",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SegmentedOptionRow(
                    options = WeekStart.entries.map { it to it.label },
                    selectedValue = settings.weekStart,
                    onSelect = onWeekStartChange
                )
            }

            RowDivider()

            AccordionRow(
                icon = Icons.Rounded.Schedule,
                accent = Color(0xFF00838F),
                title = "Shift Timings",
                trailingText = "${workingTemplates.size} shifts",
                expanded = expandedSection == SettingsSection.TIMINGS,
                onClick = { toggle(SettingsSection.TIMINGS) }
            ) {
                workingTemplates.forEach { tpl ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { editingTemplate = tpl }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .width(42.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(tpl.colorHex))
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(tpl.code, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(tpl.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    DateTimeUtils.formatTimeRange(tpl.startTime, tpl.endTime),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = "Edit timing",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Group 4: Data
        SettingsGroup(title = "DATA & BACKUP") {
            AccordionRow(
                icon = Icons.Rounded.Backup,
                accent = Color(0xFF546E7A),
                title = "Backup & Reset",
                trailingText = "Local JSON",
                expanded = expandedSection == SettingsSection.BACKUP,
                onClick = { toggle(SettingsSection.BACKUP) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { exportLauncher.launch("my_shift_backup_${LocalDate.now()}.json") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export")
                    }
                    OutlinedButton(
                        onClick = { restoreLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore")
                    }
                }

                OutlinedButton(
                    onClick = { showClearDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear All Shifts")
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "My Shift • 100% Offline",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear all shifts?") },
            text = { Text("Deletes every saved shift and cancels scheduled reminders on this phone.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearAllShifts()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }

    editingTemplate?.let { tpl ->
        var start by remember { mutableStateOf(tpl.startTime.orEmpty()) }
        var end by remember { mutableStateOf(tpl.endTime.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editingTemplate = null },
            title = { Text("${tpl.code} — ${tpl.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = start,
                        onValueChange = { start = it },
                        label = { Text("Start (HH:mm)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    OutlinedTextField(
                        value = end,
                        onValueChange = { end = it },
                        label = { Text("End (HH:mm)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (DateTimeUtils.parseLocalTime(start) != null && DateTimeUtils.parseLocalTime(end) != null) {
                        onUpdateTemplateTiming(tpl.code, start.trim(), end.trim())
                        editingTemplate = null
                    }
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTemplate = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp)
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 62.dp, end = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}

@Composable
private fun AccordionRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    trailingText: String,
    statusDotColor: Color? = null,
    expanded: Boolean,
    onClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    // GPU-only rotation (0 recomposition jank!)
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220, easing = SmoothEase),
        label = "arrow"
    )
    val rowBg by animateColorAsState(
        targetValue = if (expanded) accent.copy(alpha = 0.05f) else Color.Transparent,
        animationSpec = tween(durationMillis = 200),
        label = "rowBg"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (statusDotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = trailingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = arrowRotation }
            )
        }

        // Single clean animation (NO animateContentSize fighting AnimatedVisibility!)
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = tween(durationMillis = 220, easing = SmoothEase)
            ) + fadeIn(animationSpec = tween(durationMillis = 180)),
            exit = shrinkVertically(
                animationSpec = tween(durationMillis = 180, easing = SmoothEase)
            ) + fadeOut(animationSpec = tween(durationMillis = 120))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
private fun CompactToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun <T> SegmentedOptionRow(
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (value, label) ->
            val active = value == selectedValue
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (active) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .then(
                        if (active) {
                            Modifier.border(
                                0.5.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                RoundedCornerShape(9.dp)
                            )
                        } else Modifier
                    )
                    .clickable { onSelect(value) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, ok: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (ok) Color(0xFF2E7D32) else Color(0xFFEF6C00))
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (ok) "Allowed" else "Off",
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) Color(0xFF2E7D32) else Color(0xFFEF6C00),
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
