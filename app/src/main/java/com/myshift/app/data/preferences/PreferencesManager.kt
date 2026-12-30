package com.myshift.app.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.appDataStore by preferencesDataStore(name = "my_shift_preferences")

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class WeekStart(val label: String) {
    MONDAY("Monday"),
    SUNDAY("Sunday")
}

data class UserSettings(
    val reminderMinutesBefore: Int = 60, // Default: 1 hour prior
    val remindersEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val weekStart: WeekStart = WeekStart.MONDAY,
    val employeeNameFilter: String = ""
)

class PreferencesManager(private val context: Context) {

    private object Keys {
        val REMINDER_MINUTES = intPreferencesKey("reminder_minutes_before")
        val REMINDERS_ENABLED = booleanPreferencesKey("reminders_enabled")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val WEEK_START = stringPreferencesKey("week_start")
        val EMPLOYEE_FILTER = stringPreferencesKey("employee_name_filter")
    }

    val settingsFlow: Flow<UserSettings> = context.appDataStore.data.map { prefs ->
        UserSettings(
            reminderMinutesBefore = prefs[Keys.REMINDER_MINUTES] ?: 60,
            remindersEnabled = prefs[Keys.REMINDERS_ENABLED] ?: true,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
            }.getOrDefault(ThemeMode.SYSTEM),
            weekStart = runCatching {
                WeekStart.valueOf(prefs[Keys.WEEK_START] ?: WeekStart.MONDAY.name)
            }.getOrDefault(WeekStart.MONDAY),
            employeeNameFilter = prefs[Keys.EMPLOYEE_FILTER] ?: ""
        )
    }

    suspend fun getCurrentSettings(): UserSettings = settingsFlow.first()

    suspend fun setReminderMinutesBefore(minutes: Int) {
        context.appDataStore.edit { it[Keys.REMINDER_MINUTES] = minutes }
    }

    suspend fun setRemindersEnabled(enabled: Boolean) {
        context.appDataStore.edit { it[Keys.REMINDERS_ENABLED] = enabled }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.appDataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.appDataStore.edit { it[Keys.VIBRATION_ENABLED] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.appDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setWeekStart(start: WeekStart) {
        context.appDataStore.edit { it[Keys.WEEK_START] = start.name }
    }

    suspend fun setEmployeeNameFilter(name: String) {
        context.appDataStore.edit { it[Keys.EMPLOYEE_FILTER] = name }
    }
}
