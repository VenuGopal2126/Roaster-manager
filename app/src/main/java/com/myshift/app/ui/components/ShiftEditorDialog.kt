package com.myshift.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.myshift.app.data.local.ShiftEntryEntity
import com.myshift.app.data.local.ShiftTemplateEntity
import com.myshift.app.util.DateTimeUtils
import com.myshift.app.util.ShiftCatalog
import com.myshift.app.util.ShiftCategory
import java.time.LocalDate

@Composable
fun ShiftEditorDialog(
    initialDate: LocalDate,
    existingShift: ShiftEntryEntity?,
    templates: List<ShiftTemplateEntity>,
    onDismiss: () -> Unit,
    onSave: (
        date: LocalDate,
        code: String,
        name: String,
        startTime: String?,
        endTime: String?,
        category: ShiftCategory,
        customReminderMinutes: Int?,
        note: String
    ) -> Unit
) {
    val defaultOptions = remember(templates) {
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

    var dateText by remember { mutableStateOf(initialDate.format(DateTimeUtils.isoDateFormatter)) }
    var selectedCode by remember { mutableStateOf(existingShift?.shiftCode ?: "M") }
    var shiftName by remember {
        mutableStateOf(
            existingShift?.shiftName
                ?: defaultOptions.firstOrNull { it.code == "M" }?.name
                ?: "Morning Shift"
        )
    }
    var startTime by remember {
        mutableStateOf(existingShift?.startTime ?: defaultOptions.firstOrNull { it.code == "M" }?.startTime ?: "06:00")
    }
    var endTime by remember {
        mutableStateOf(existingShift?.endTime ?: defaultOptions.firstOrNull { it.code == "M" }?.endTime ?: "14:00")
    }
    var category by remember {
        mutableStateOf(existingShift?.shiftCategory ?: ShiftCategory.WORKING)
    }
    var customReminderMinutes by remember {
        mutableStateOf<Int?>(existingShift?.customReminderMinutes)
    }
    var note by remember { mutableStateOf(existingShift?.note ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existingShift == null) "Add Shift" else "Edit Shift",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = dateText,
                    onValueChange = { dateText = it; errorMsg = null },
                    label = { Text("Date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Select Shift Label",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    defaultOptions.forEach { tpl ->
                        val isSelected = selectedCode.equals(tpl.code, ignoreCase = true)
                        val color = Color(tpl.colorHex)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) color else color.copy(alpha = 0.14f))
                                .border(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = color,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable {
                                    selectedCode = tpl.code
                                    shiftName = tpl.name
                                    category = runCatching { ShiftCategory.valueOf(tpl.category) }
                                        .getOrDefault(ShiftCategory.WORKING)
                                    startTime = tpl.startTime ?: ""
                                    endTime = tpl.endTime ?: ""
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tpl.code,
                                color = if (isSelected) Color.White else color,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = shiftName,
                    onValueChange = { shiftName = it },
                    label = { Text("Shift Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (category == ShiftCategory.WORKING) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = startTime,
                            onValueChange = { startTime = it; errorMsg = null },
                            label = { Text("Start (HH:mm)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endTime,
                            onValueChange = { endTime = it; errorMsg = null },
                            label = { Text("End (HH:mm)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(
                        text = "Reminder for this shift",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val options = listOf(
                            null to "Default (1 hr)",
                            0 to "At start",
                            15 to "15m",
                            30 to "30m",
                            60 to "1 hr"
                        )
                        options.forEach { (mins, label) ->
                            FilterChip(
                                selected = customReminderMinutes == mins,
                                onClick = { customReminderMinutes = mins },
                                label = { Text(label) }
                            )
                        }
                    }
                } else {
                    Text(
                        text = "No reminder will be scheduled for $selectedCode ($shiftName).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )

                if (errorMsg != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsedDate = DateTimeUtils.parseLocalDate(dateText.trim())
                    if (parsedDate == null) {
                        errorMsg = "Please enter date as YYYY-MM-DD"
                        return@Button
                    }
                    if (category == ShiftCategory.WORKING) {
                        if (DateTimeUtils.parseLocalTime(startTime) == null) {
                            errorMsg = "Start time must be HH:mm (e.g. 06:00 or 22:00)"
                            return@Button
                        }
                    }
                    onSave(
                        parsedDate,
                        selectedCode.trim().uppercase(),
                        shiftName.trim().ifBlank { selectedCode },
                        startTime.trim().ifBlank { null },
                        endTime.trim().ifBlank { null },
                        category,
                        customReminderMinutes,
                        note
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
