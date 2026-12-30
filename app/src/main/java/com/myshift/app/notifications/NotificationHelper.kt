package com.myshift.app.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import com.myshift.app.MainActivity
import com.myshift.app.data.preferences.UserSettings
import com.myshift.app.util.DateTimeUtils

object NotificationHelper {
    const val CHANNEL_SOUND_VIBRATE = "shift_reminders_high_sv"
    const val CHANNEL_SOUND_ONLY = "shift_reminders_high_s"
    const val CHANNEL_VIBRATE_ONLY = "shift_reminders_high_v"
    const val CHANNEL_SILENT = "shift_reminders_high_q"

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val configs = listOf(
            Triple(CHANNEL_SOUND_VIBRATE, "Shift Reminders (Sound & Vibrate)", true to true),
            Triple(CHANNEL_SOUND_ONLY, "Shift Reminders (Sound Only)", true to false),
            Triple(CHANNEL_VIBRATE_ONLY, "Shift Reminders (Vibrate Only)", false to true),
            Triple(CHANNEL_SILENT, "Shift Reminders (Silent Banner)", false to false)
        )

        configs.forEach { (id, name, flags) ->
            val (sound, vibrate) = flags
            if (manager.getNotificationChannel(id) == null) {
                val channel = NotificationChannel(
                    id,
                    name,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "High-visibility alerts sent before your shift starts"
                    enableLights(true)
                    lightColor = Color.BLUE
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    setBypassDnd(false)
                    enableVibration(vibrate)
                    if (vibrate) {
                        vibrationPattern = longArrayOf(0, 350, 180, 350)
                    }
                    if (sound) {
                        setSound(soundUri, audioAttrs)
                    } else {
                        setSound(null, null)
                    }
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun channelIdFor(settings: UserSettings): String {
        return when {
            settings.soundEnabled && settings.vibrationEnabled -> CHANNEL_SOUND_VIBRATE
            settings.soundEnabled && !settings.vibrationEnabled -> CHANNEL_SOUND_ONLY
            !settings.soundEnabled && settings.vibrationEnabled -> CHANNEL_VIBRATE_ONLY
            else -> CHANNEL_SILENT
        }
    }

    fun showShiftReminder(
        context: Context,
        notificationId: Int,
        shiftCode: String,
        shiftName: String,
        startTime: String,
        endTime: String,
        minutesBefore: Int,
        dateLabel: String,
        settings: UserSettings,
        isTest: Boolean = false
    ) {
        ensureChannels(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val leadText = when {
            minutesBefore == 0 -> "starts NOW"
            minutesBefore == 60 -> "starts in 1 hour"
            minutesBefore > 60 -> "starts in ${minutesBefore / 60} hr ${minutesBefore % 60} min"
            else -> "starts in $minutesBefore min"
        }

        val timeRange = DateTimeUtils.formatTimeRange(startTime, endTime)
        val prefix = if (isTest) "[TEST] " else ""
        val title = "$prefix$shiftCode • $shiftName $leadText"
        val body = "$dateLabel  |  $timeRange\nTap to view your calendar."

        val builder = NotificationCompat.Builder(context, channelIdFor(settings))
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText("$dateLabel • $timeRange")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOngoing(false)
            .setContentIntent(contentIntent)

        if (settings.vibrationEnabled) {
            builder.setVibrate(longArrayOf(0, 350, 180, 350))
        }
        if (settings.soundEnabled) {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
        }

        manager.notify(notificationId, builder.build())
    }
}
