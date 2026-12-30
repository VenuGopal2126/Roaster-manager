package com.myshift.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myshift.app.data.local.ShiftEntryEntity
import com.myshift.app.data.preferences.UserSettings
import com.myshift.app.notifications.ShiftAlarmScheduler
import com.myshift.app.util.DateTimeUtils
import com.myshift.app.util.ShiftCatalog
import com.myshift.app.util.ShiftCategory
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

private val HomeSmoothEase = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

@Composable
fun HomeScreen(
    shiftsByDate: Map<LocalDate, ShiftEntryEntity>,
    allShifts: List<ShiftEntryEntity>,
    settings: UserSettings,
    onUploadRosterClick: () -> Unit,
    onAddShiftClick: (LocalDate) -> Unit,
    onOpenDateInCalendar: (LocalDate) -> Unit,
    onTestNotification: () -> Unit
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var showNextSevenDays by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            now = LocalDateTime.now()
        }
    }

    val today = now.toLocalDate()
    val tomorrow = today.plusDays(1)
    val yesterday = today.minusDays(1)
    val yesterdayShift = shiftsByDate[yesterday]

    // Detect an active overnight shift (e.g. Night Shift N: 22:00 – 06:00 continuing past midnight)
    val activeOvernightShift = remember(yesterdayShift, now) {
        val s = yesterdayShift ?: return@remember null
        val start = s.startLocalTime ?: return@remember null
        val end = s.endLocalTime ?: return@remember null
        if (s.isWorkingShift && end.isBefore(start) && now.toLocalTime().isBefore(end)) s else null
    }

    val displayShift = activeOvernightShift ?: shiftsByDate[today]
    val todayShift = shiftsByDate[today]
    val tomorrowShift = shiftsByDate[tomorrow]

    val nextUpcoming = remember(allShifts, now) {
        allShifts
            .filter { it.isWorkingShift }
            .mapNotNull { shift ->
                val start = shift.startLocalTime ?: return@mapNotNull null
                val startDt = LocalDateTime.of(shift.localDate, start)
                if (startDt.isAfter(now)) shift to startDt else null
            }
            .minByOrNull { it.second }
    }

    val nextWeeklyOff = remember(allShifts, today) {
        allShifts.firstOrNull {
            !it.localDate.isBefore(today) && it.shiftCategory == ShiftCategory.WEEK_OFF
        }
    }

    val nextReminderPair = remember(allShifts, settings, now) {
        allShifts
            .filter { it.isWorkingShift }
            .mapNotNull { shift ->
                val dt = ShiftAlarmScheduler.reminderDateTimeFor(shift, settings) ?: return@mapNotNull null
                if (dt.isAfter(now)) shift to dt else null
            }
            .minByOrNull { it.second }
    }

    val baseHeroColor = displayShift?.let { Color(it.colorHex) } ?: Color(0xFF1565C0)
    val heroGradient = Brush.linearGradient(
        colors = listOf(baseHeroColor, lerp(baseHeroColor, Color.Black, 0.28f))
    )

    // Smooth GPU-only rotation: "+" turns cleanly into "×" when expanded
    val plusRotation by animateFloatAsState(
        targetValue = if (showNextSevenDays) 45f else 0f,
        animationSpec = tween(durationMillis = 200, easing = HomeSmoothEase),
        label = "plusRotation"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Minimal Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "My Shift",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = today.format(DateTimeUtils.fullDateFormatter),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .size(44.dp)
                    .clickable { onOpenDateInCalendar(today) }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = "Open Calendar",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Gradient Hero Card — Today's Shift
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(heroGradient)
                .clickable { onOpenDateInCalendar(today) }
                .padding(22.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (activeOvernightShift != null) "ACTIVE NIGHT SHIFT" else "TODAY'S SHIFT",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                        letterSpacing = 1.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (displayShift != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.22f))
                                .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = displayShift.shiftCode,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = displayShift?.shiftName ?: "No Roster Uploaded",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = when {
                        activeOvernightShift != null -> "Ends today at ${DateTimeUtils.formatTime12(activeOvernightShift.endTime)}"
                        displayShift == null -> "Tap Upload Roster to add your schedule."
                        displayShift.isWorkingShift -> DateTimeUtils.formatTimeRange(displayShift.startTime, displayShift.endTime)
                        else -> "No work reminder scheduled today"
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.92f)
                )

                if (nextUpcoming != null) {
                    val dur = Duration.between(now, nextUpcoming.second)
                    val hrs = dur.toHours()
                    val mins = dur.toMinutes() % 60
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.22f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Next (${nextUpcoming.first.shiftCode}) starts in ${hrs}h ${mins}m",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        val hasShiftsThisMonth = remember(shiftsByDate, today) {
            val ym = java.time.YearMonth.from(today)
            (1..ym.lengthOfMonth()).any { shiftsByDate.containsKey(ym.atDay(it)) }
        }

        if (!hasShiftsThisMonth) {
            // Minimal empty state: ONLY Today's Shift card + Upload Roster button
            Button(
                onClick = onUploadRosterClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Upload Roster", fontWeight = FontWeight.SemiBold)
            }
        } else {
            // Next Reminder Banner (date & time only)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (settings.remindersEnabled) "Next Reminder" else "Reminders Paused",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = if (nextReminderPair != null && settings.remindersEnabled) {
                                val (_, dt) = nextReminderPair
                                val dayText = when (dt.toLocalDate()) {
                                    today -> "Today"
                                    tomorrow -> "Tomorrow"
                                    else -> dt.toLocalDate().format(DateTimeUtils.shortDateFormatter)
                                }
                                "$dayText • ${dt.toLocalTime().format(DateTimeUtils.time12Formatter)}"
                            } else if (!settings.remindersEnabled) {
                                "Enable alerts in Settings"
                            } else {
                                "No upcoming alert"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                        )
                    }
                }
            }

            // Tomorrow & Next Week Off
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MiniInfoCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenDateInCalendar(tomorrow) },
                    label = "Tomorrow",
                    code = tomorrowShift?.shiftCode ?: "—",
                    title = tomorrowShift?.shiftName ?: "Not set",
                    subtitle = tomorrowShift?.let {
                        if (it.isWorkingShift) DateTimeUtils.formatTimeRange(it.startTime, it.endTime) else "Off / Leave"
                    } ?: tomorrow.format(DateTimeUtils.shortDateFormatter),
                    badgeColor = tomorrowShift?.let { Color(it.colorHex) } ?: Color(0xFF90A4AE)
                )
                MiniInfoCard(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { nextWeeklyOff?.let { onOpenDateInCalendar(it.localDate) } },
                    label = "Next Week Off",
                    code = nextWeeklyOff?.shiftCode ?: "W/O",
                    title = nextWeeklyOff?.localDate?.format(DateTimeUtils.shortDateFormatter) ?: "None set",
                    subtitle = nextWeeklyOff?.localDate?.format(DateTimeUtils.dayShortFormatter) ?: "Add in Calendar",
                    badgeColor = ShiftCatalog.colorFor("W/O")
                )
            }

            // Minimal Collapsible Next 7 Days (Hidden by default with "+" toggle)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { showNextSevenDays = !showNextSevenDays }
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Next 7 Days",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = if (showNextSevenDays) "Hide next 7 days" else "Show next 7 days",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = plusRotation }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showNextSevenDays,
                        enter = expandVertically(
                            animationSpec = tween(durationMillis = 220, easing = HomeSmoothEase)
                        ) + fadeIn(animationSpec = tween(durationMillis = 180)),
                        exit = shrinkVertically(
                            animationSpec = tween(durationMillis = 180, easing = HomeSmoothEase)
                        ) + fadeOut(animationSpec = tween(durationMillis = 120))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            (0L..6L).forEach { offset ->
                                val day = today.plusDays(offset)
                                val shift = shiftsByDate[day]
                                val color = shift?.let { Color(it.colorHex) } ?: MaterialTheme.colorScheme.surfaceVariant
                                val textColor = if (shift != null) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                val isToday = offset == 0L

                                Column(
                                    modifier = Modifier
                                        .width(66.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(color)
                                        .clickable { onOpenDateInCalendar(day) }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = if (isToday) "TODAY" else day.format(DateTimeUtils.dayShortFormatter).uppercase(),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = textColor.copy(alpha = 0.85f)
                                    )
                                    Text(
                                        text = day.dayOfMonth.toString(),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = textColor
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = shift?.shiftCode ?: "—",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = textColor,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniInfoCard(
    modifier: Modifier = Modifier,
    label: String,
    code: String,
    title: String,
    subtitle: String,
    badgeColor: Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(badgeColor)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = code,
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
