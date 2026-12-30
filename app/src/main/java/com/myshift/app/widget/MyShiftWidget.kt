package com.myshift.app.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.myshift.app.MainActivity
import com.myshift.app.data.repository.ShiftRepository
import com.myshift.app.notifications.ShiftAlarmScheduler
import com.myshift.app.util.DateTimeUtils
import java.time.LocalDate
import java.time.LocalDateTime

class MyShiftWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = ShiftRepository(context)
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val yesterdayShift = repo.getShiftByDate(today.minusDays(1))

        // Check active overnight shift (e.g. Night Shift N 22:00 – 06:00 continuing past midnight)
        val activeOvernight = yesterdayShift?.let { s ->
            val start = s.startLocalTime
            val end = s.endLocalTime
            if (s.isWorkingShift && start != null && end != null && end.isBefore(start) && now.toLocalTime().isBefore(end)) {
                s
            } else null
        }

        val displayShift = activeOvernight ?: repo.getShiftByDate(today)
        val settings = repo.preferences.getCurrentSettings()
        val upcoming = repo.getShiftsFromDate(today)

        val nextReminder = upcoming.firstNotNullOfOrNull { shift ->
            val r = ShiftAlarmScheduler.reminderDateTimeFor(shift, settings)
            if (r != null && r.isAfter(now)) shift to r else null
        }

        val bgColor = displayShift?.let { Color(it.colorHex) } ?: Color(0xFF1565C0)

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ColorProvider(bgColor))
                    .cornerRadius(20.dp)
                    .padding(14.dp)
                    .clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = GlanceModifier
                            .background(ColorProvider(Color(0x38FFFFFF)))
                            .cornerRadius(10.dp)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = displayShift?.shiftCode ?: "—",
                            style = TextStyle(
                                color = ColorProvider(Color.White),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Spacer(modifier = GlanceModifier.width(10.dp))
                    Column {
                        Text(
                            text = if (activeOvernight != null) "ACTIVE NIGHT SHIFT" else today.format(DateTimeUtils.shortDateFormatter).uppercase(),
                            style = TextStyle(
                                color = ColorProvider(Color(0xD9FFFFFF)),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        Text(
                            text = displayShift?.shiftName ?: "No Roster",
                            style = TextStyle(
                                color = ColorProvider(Color.White),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }

                Spacer(modifier = GlanceModifier.height(8.dp))

                Text(
                    text = when {
                        activeOvernight != null -> "Ends ${DateTimeUtils.formatTime12(activeOvernight.endTime)}"
                        displayShift == null -> "Tap to upload roster"
                        displayShift.isWorkingShift -> DateTimeUtils.formatTimeRange(displayShift.startTime, displayShift.endTime)
                        else -> "No alert today"
                    },
                    style = TextStyle(
                        color = ColorProvider(Color(0xF2FFFFFF)),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                )

                if (nextReminder != null && settings.remindersEnabled) {
                    val (_, dt) = nextReminder
                    val dayText = when (dt.toLocalDate()) {
                        today -> "Today"
                        today.plusDays(1) -> "Tomorrow"
                        else -> dt.toLocalDate().format(DateTimeUtils.shortDateFormatter)
                    }
                    Spacer(modifier = GlanceModifier.height(3.dp))
                    Text(
                        text = "Next: $dayText • ${dt.toLocalTime().format(DateTimeUtils.time12Formatter)}",
                        style = TextStyle(
                            color = ColorProvider(Color(0xCCFFFFFF)),
                            fontSize = 11.sp
                        )
                    )
                }
            }
        }
    }
}

class MyShiftWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MyShiftWidget()
}
