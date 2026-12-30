package com.myshift.app.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.myshift.app.data.local.ShiftEntryEntity
import com.myshift.app.data.preferences.UserSettings
import com.myshift.app.util.DateTimeUtils
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object ShiftAlarmScheduler {
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val EXTRA_SHIFT_CODE = "extra_shift_code"
    const val EXTRA_SHIFT_NAME = "extra_shift_name"
    const val EXTRA_START_TIME = "extra_start_time"
    const val EXTRA_END_TIME = "extra_end_time"
    const val EXTRA_MINUTES_BEFORE = "extra_minutes_before"
    const val EXTRA_DATE_LABEL = "extra_date_label"

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun reminderDateTimeFor(shift: ShiftEntryEntity, settings: UserSettings): LocalDateTime? {
        if (!shift.isWorkingShift) return null
        val start = shift.startLocalTime ?: return null
        val minutesBefore = shift.customReminderMinutes ?: settings.reminderMinutesBefore
        return LocalDateTime.of(shift.localDate, start).minusMinutes(minutesBefore.toLong())
    }

    fun rescheduleAll(
        context: Context,
        shifts: List<ShiftEntryEntity>,
        settings: UserSettings
    ): Int {
        NotificationHelper.ensureChannels(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()

        // First cancel alarms for every shift passed in (prevents duplicate alarms)
        shifts.forEach { cancelAlarm(context, alarmManager, it.notificationId) }

        if (!settings.remindersEnabled) return 0

        var scheduledCount = 0
        val cutoffDate = LocalDate.now().plusDays(120)

        for (shift in shifts) {
            if (shift.localDate.isAfter(cutoffDate)) continue
            val reminderTime = reminderDateTimeFor(shift, settings) ?: continue
            if (!reminderTime.isAfter(now)) continue

            val triggerMillis = reminderTime.atZone(zone).toInstant().toEpochMilli()
            val minutesBefore = shift.customReminderMinutes ?: settings.reminderMinutesBefore

            val intent = Intent(context, ShiftReminderReceiver::class.java).apply {
                putExtra(EXTRA_NOTIFICATION_ID, shift.notificationId)
                putExtra(EXTRA_SHIFT_CODE, shift.shiftCode)
                putExtra(EXTRA_SHIFT_NAME, shift.shiftName)
                putExtra(EXTRA_START_TIME, shift.startTime.orEmpty())
                putExtra(EXTRA_END_TIME, shift.endTime.orEmpty())
                putExtra(EXTRA_MINUTES_BEFORE, minutesBefore)
                putExtra(
                    EXTRA_DATE_LABEL,
                    shift.localDate.format(DateTimeUtils.fullDateFormatter)
                )
            }

            val pendingIntent = PendingIntent.getBroadcast(
                context,
                shift.notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            try {
                if (canScheduleExactAlarms(context)) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerMillis,
                        pendingIntent
                    )
                }
                scheduledCount++
            } catch (_: SecurityException) {
                // Fallback if exact alarm permission was revoked mid-session
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMillis,
                    pendingIntent
                )
                scheduledCount++
            }
        }
        return scheduledCount
    }

    fun cancelForShift(context: Context, shift: ShiftEntryEntity) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cancelAlarm(context, alarmManager, shift.notificationId)
    }

    private fun cancelAlarm(context: Context, alarmManager: AlarmManager, requestCode: Int) {
        val intent = Intent(context, ShiftReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }
}
