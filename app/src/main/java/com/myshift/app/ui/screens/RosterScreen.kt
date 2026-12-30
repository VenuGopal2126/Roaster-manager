package com.myshift.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myshift.app.data.local.ShiftTemplateEntity
import com.myshift.app.importer.ParsedShiftRow
import com.myshift.app.importer.RosterParseResult
import com.myshift.app.util.DateTimeUtils
import com.myshift.app.util.ShiftCatalog
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
fun RosterScreen(
    parseResult: RosterParseResult?,
    isImporting: Boolean,
    templates: List<ShiftTemplateEntity>,
    uploadTargetMonth: YearMonth,
    lockUploadToMonth: Boolean,
    rememberedEmployeeName: String,
    onChangeUploadMonth: (YearMonth) -> Unit,
    onToggleLockMonth: (Boolean) -> Unit,
    onSaveMyName: (String) -> Unit,
    onFilePicked: (Uri) -> Unit,
    onPasteRoster: (String) -> Unit,
    onLoadSampleRoster: () -> Unit,
    onSelectSheet: (Int) -> Unit,
    onSelectEmployee: (Int) -> Unit,
    onChangeTargetMonth: (Long) -> Unit,
    onUpdateRow: (ParsedShiftRow) -> Unit,
    onRemoveRow: (String) -> Unit,
    onRemoveDuplicates: () -> Unit,
    onRemoveUnrecognized: () -> Unit,
    onSavePreview: () -> Unit,
    onDiscardPreview: () -> Unit
) {
    var showPasteDialog by remember { mutableStateOf(false) }
    var employeeSearch by remember { mutableStateOf("") }
    var showSwitchPerson by remember { mutableStateOf(false) }
    var myNameDraft by remember(rememberedEmployeeName) { mutableStateOf(rememberedEmployeeName) }

    val anyFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(onFilePicked) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Roster",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.ExtraBold
        )

        if (isImporting) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text("Reading roster offline…", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "Month: ${uploadTargetMonth.format(DateTimeUtils.monthYearFormatter)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (parseResult == null) {
            // Upload Month Selector
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Upload Month",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onChangeUploadMonth(uploadTargetMonth.minusMonths(1)) }) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Previous month")
                            }
                            Text(
                                text = uploadTargetMonth.format(DateTimeUtils.monthYearFormatter),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            IconButton(onClick = { onChangeUploadMonth(uploadTargetMonth.plusMonths(1)) }) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "Next month")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (lockUploadToMonth) {
                                "Save into ${uploadTargetMonth.format(DateTimeUtils.monthYearFormatter)}"
                            } else {
                                "Auto-detect month from file"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                        Switch(checked = lockUploadToMonth, onCheckedChange = onToggleLockMonth)
                    }
                }
            }

            // Personal My Name Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "My Name (Extract Only My Shifts)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = myNameDraft,
                            onValueChange = { myNameDraft = it },
                            placeholder = { Text("e.g. VenuGopal Naidu") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { onSaveMyName(myNameDraft) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Save")
                        }
                    }
                }
            }

            // ONE Universal Upload Button (auto-detects Excel, CSV, PDF, Scanned PDF, PNG/JPG, TXT!)
            Button(
                onClick = { anyFileLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(26.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.Start) {
                    Text(
                        text = "Upload Roster File",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Auto-detects Excel, CSV, PDF, Scanned PDF & Images",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showPasteDialog = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Paste Text")
                }
                OutlinedButton(
                    onClick = onLoadSampleRoster,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sample")
                }
            }
        } else {
            // SINGLE CLEAN CONFIRMATION SCREEN (no duplicate row list, no extra edit clutter!)
            // After saving, opens Calendar directly where tapping any day opens the shift editor.
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Ready to Add to Calendar",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "${parseResult.fileName} • ${parseResult.validCount} shifts",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        IconButton(onClick = onDiscardPreview) {
                            Icon(Icons.Default.Close, contentDescription = "Discard")
                        }
                    }

                    // Target Month Adjuster
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Month:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onChangeTargetMonth(-1) }) {
                                Icon(Icons.Default.ChevronLeft, contentDescription = "Previous month")
                            }
                            Text(
                                text = parseResult.targetMonth.format(DateTimeUtils.monthYearFormatter),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold
                            )
                            IconButton(onClick = { onChangeTargetMonth(1) }) {
                                Icon(Icons.Default.ChevronRight, contentDescription = "Next month")
                            }
                        }
                    }

                    // Multi-sheet selector (only if file has multiple tabs)
                    if (parseResult.sheetOptions.size > 1) {
                        Text("Sheet:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            parseResult.sheetOptions.forEachIndexed { idx, sheet ->
                                FilterChip(
                                    selected = parseResult.selectedSheetIndex == idx,
                                    onClick = { onSelectSheet(idx) },
                                    label = { Text(sheet.sheetName) }
                                )
                            }
                        }
                    }

                    // Matched Person Banner (only YOUR shifts!)
                    if (parseResult.employeeCandidates.isNotEmpty()) {
                        val matchedLabel = parseResult.selectedEmployeeIndex
                            ?.let { parseResult.employeeCandidates.getOrNull(it)?.label }

                        if (parseResult.personalMatchFound && matchedLabel != null && !showSwitchPerson && rememberedEmployeeName.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF2E7D32).copy(alpha = 0.16f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Personal Match",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF1B5E20),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = matchedLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color(0xFF1B5E20),
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                if (parseResult.employeeCandidates.size > 1) {
                                    TextButton(onClick = { showSwitchPerson = true }) {
                                        Text("Switch")
                                    }
                                }
                            }
                        } else if (parseResult.employeeCandidates.size > 1 || !parseResult.personalMatchFound) {
                            Text(
                                text = "Select your name:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (parseResult.employeeCandidates.size > 5) {
                                OutlinedTextField(
                                    value = employeeSearch,
                                    onValueChange = { employeeSearch = it },
                                    label = { Text("Search your name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                parseResult.employeeCandidates.forEachIndexed { idx, candidate ->
                                    if (employeeSearch.isBlank() || candidate.label.contains(employeeSearch, ignoreCase = true)) {
                                        FilterChip(
                                            selected = parseResult.selectedEmployeeIndex == idx,
                                            onClick = {
                                                onSelectEmployee(idx)
                                                showSwitchPerson = false
                                            },
                                            label = { Text(candidate.label) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Shift Counts Summary
                    if (parseResult.shiftBreakdown.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            parseResult.shiftBreakdown.entries.sortedByDescending { it.value }.forEach { (code, count) ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ShiftCatalog.colorFor(code))
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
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
                }
            }

            // Single Clean Color Preview Grid
            val previewMap = remember(parseResult.rows) {
                parseResult.rows.filter { it.date != null && !it.isUncertain }
                    .associateBy { it.date!!.dayOfMonth }
            }
            if (previewMap.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val daysInMonth = parseResult.targetMonth.lengthOfMonth()
                        (1..daysInMonth).chunked(7).forEach { weekDays ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                weekDays.forEach { day ->
                                    val entry = previewMap[day]
                                    val c = entry?.let { ShiftCatalog.colorFor(it.shiftCode) }
                                        ?: MaterialTheme.colorScheme.surfaceVariant
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(c.copy(alpha = if (entry != null) 0.92f else 0.35f))
                                            .padding(vertical = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "$day",
                                            fontSize = 10.sp,
                                            color = if (entry != null) Color.White.copy(alpha = 0.85f)
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = entry?.shiftCode ?: "·",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (entry != null) Color.White
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1
                                        )
                                    }
                                }
                                repeat(7 - weekDays.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // Shift-change diff summary when re-uploading over an existing month
            if (parseResult.changedFromExisting.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F2FD))
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${parseResult.changedFromExisting.size} day(s) changed from saved roster",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFF0D47A1),
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            parseResult.changedFromExisting.forEach { diff ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White)
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "${diff.date.dayOfMonth} ${diff.date.month.name.take(3)}: ${diff.oldCode} → ${diff.newCode}",
                                        fontSize = 11.sp,
                                        color = Color(0xFF0D47A1),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (parseResult.errorMessage != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(
                        text = parseResult.errorMessage,
                        modifier = Modifier.padding(14.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            if (parseResult.duplicateCount > 0 || parseResult.uncertainCount > 0) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFE65100))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${parseResult.uncertainCount} unrecognized, ${parseResult.duplicateCount} duplicate skipped automatically.",
                                color = Color(0xFF4E2600),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (parseResult.duplicateCount > 0) {
                                TextButton(onClick = onRemoveDuplicates) { Text("Remove Duplicates") }
                            }
                            if (parseResult.uncertainCount > 0) {
                                TextButton(onClick = onRemoveUnrecognized) { Text("Remove Unrecognized") }
                            }
                        }
                    }
                }
            }

            Text(
                text = "Tap Save — you can tap any date inside Calendar later to change its shift.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            // Single Primary Save / Cancel Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDiscardPreview,
                    modifier = Modifier
                        .weight(0.35f)
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = onSavePreview,
                    enabled = parseResult.validCount > 0,
                    modifier = Modifier
                        .weight(0.65f)
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        "Save ${parseResult.validCount} to ${parseResult.targetMonth.format(DateTimeFormatter.ofPattern("MMM yyyy"))}",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showPasteDialog) {
        var pasted by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text("Paste Roster for ${uploadTargetMonth.format(DateTimeUtils.monthYearFormatter)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "One day per line:\n1 M\n2 A\n3 W/O\n4 G/S",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pasted,
                        onValueChange = { pasted = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        placeholder = { Text("Paste dates and shift codes here…") }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showPasteDialog = false
                    onPasteRoster(pasted)
                }) {
                    Text("Preview")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) { Text("Cancel") }
            }
        )
    }
}
