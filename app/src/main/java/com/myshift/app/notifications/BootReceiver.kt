package com.myshift.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.updateAll
import com.myshift.app.data.repository.ShiftRepository
import com.myshift.app.widget.MyShiftWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED
            )
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = ShiftRepository(context)
                val shifts = repo.getAllShiftsOnce()
                val settings = repo.preferences.getCurrentSettings()
                ShiftAlarmScheduler.rescheduleAll(context, shifts, settings)
                runCatching { MyShiftWidget().updateAll(context) }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
