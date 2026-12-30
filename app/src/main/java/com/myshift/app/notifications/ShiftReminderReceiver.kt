package com.myshift.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.myshift.app.data.preferences.PreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ShiftReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val notificationId = intent.getIntExtra(ShiftAlarmScheduler.EXTRA_NOTIFICATION_ID, 1001)
        val shiftCode = intent.getStringExtra(ShiftAlarmScheduler.EXTRA_SHIFT_CODE) ?: "SHIFT"
        val shiftName = intent.getStringExtra(ShiftAlarmScheduler.EXTRA_SHIFT_NAME) ?: "Shift"
        val startTime = intent.getStringExtra(ShiftAlarmScheduler.EXTRA_START_TIME) ?: ""
        val endTime = intent.getStringExtra(ShiftAlarmScheduler.EXTRA_END_TIME) ?: ""
        val minutesBefore = intent.getIntExtra(ShiftAlarmScheduler.EXTRA_MINUTES_BEFORE, 60)
        val dateLabel = intent.getStringExtra(ShiftAlarmScheduler.EXTRA_DATE_LABEL) ?: "Today"

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = PreferencesManager(context).getCurrentSettings()
                if (settings.remindersEnabled) {
                    NotificationHelper.showShiftReminder(
                        context = context,
                        notificationId = notificationId,
                        shiftCode = shiftCode,
                        shiftName = shiftName,
                        startTime = startTime,
                        endTime = endTime,
                        minutesBefore = minutesBefore,
                        dateLabel = dateLabel,
                        settings = settings
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
